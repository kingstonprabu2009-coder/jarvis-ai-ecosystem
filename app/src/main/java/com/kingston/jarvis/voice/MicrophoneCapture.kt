package com.kingston.jarvis.voice

import android.media.AudioFormat
import android.media.AudioRecord
import android.os.SystemClock
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicLong

data class TranscriptCapture(
    val text: String,
    val audioSeconds: Double,
    val firstPartialMs: Long,
    val captureMs: Long,
    val finalizationMs: Long,
)

class MicrophoneCapture {
    private val executor = Executors.newSingleThreadExecutor()
    private val generation = AtomicLong(0)
    @Volatile private var activeRecorder: AudioRecord? = null

    fun captureWav(onAmplitude: (Float) -> Unit = {}, callback: (Result<ByteArray>) -> Unit) {
        val requestId = generation.incrementAndGet()
        executor.execute {
            try {
                if (requestId != generation.get()) throw CancellationException("Microphone capture stopped")
                val sampleRate = 16000
                val channel = AudioFormat.CHANNEL_IN_MONO
                val encoding = AudioFormat.ENCODING_PCM_16BIT
                val min = AudioRecord.getMinBufferSize(sampleRate, channel, encoding)
                check(min > 0) { "AudioRecord unsupported: getMinBufferSize=$min" }
                val recorder = AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, channel, encoding, maxOf(min, sampleRate * 2))
                activeRecorder = recorder
                check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone capture unavailable: AudioRecord initialization failed" }
                val pcm = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                try {
                    recorder.startRecording()
                    check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone capture did not enter RECORDING state" }
                    val detector = VoiceActivityGate.EndOfSpeechDetector()
                    val preRoll = ArrayDeque<ByteArray>()
                    while (requestId == generation.get()) {
                        val count = recorder.read(buffer, 0, buffer.size)
                        if (requestId != generation.get()) throw CancellationException("Microphone capture stopped")
                        if (count < 0) error("Microphone read failed: AudioRecord error $count")
                        if (count > 0) {
                            var energy = 0.0
                            var samples = 0
                            var i = 0
                            while (i + 1 < count) {
                                val value = (((buffer[i + 1].toInt() shl 8) or (buffer[i].toInt() and 0xff)).toShort()).toInt() / 32768.0
                                energy += value * value
                                samples++
                                i += 2
                            }
                            val level = if (samples == 0) 0f else (sqrt(energy / samples) * 3.2).toFloat().coerceIn(0f, 1f)
                            onAmplitude(level)
                            val wasSpeech = detector.hasSpeech
                            val frame = buffer.copyOf(count)
                            if (!wasSpeech) {
                                preRoll.addLast(frame)
                                while (preRoll.size > 2) preRoll.removeFirst()
                            }
                            val ended = detector.observe(level, SystemClock.elapsedRealtime())
                            if (!wasSpeech && detector.hasSpeech) {
                                // Keep only a short pre-roll; noise before the first real speech is discarded.
                                while (preRoll.isNotEmpty()) pcm.write(preRoll.removeFirst())
                            } else if (wasSpeech && VoiceActivityGate.isSpeech(level)) {
                                pcm.write(frame)
                            }
                            if (ended) break
                        }
                    }
                } finally {
                    try { recorder.stop() } catch (_: Exception) {}
                    recorder.release()
                    if (activeRecorder === recorder) activeRecorder = null
                }
                onAmplitude(0f)
                if (requestId != generation.get()) throw CancellationException("Microphone capture stopped")
                val data = pcm.toByteArray()
                if (requestId == generation.get()) {
                    if (data.size <= 1024) callback(Result.failure(IllegalStateException("No speech detected; continue listening")))
                    else callback(Result.success(wav(data, sampleRate)))
                }
            } catch (e: Exception) {
                onAmplitude(0f)
                if (requestId == generation.get()) callback(Result.failure(e))
            }
        }
    }

    fun captureTranscript(
        asr: SherpaTamilAsr,
        onPartialTranscript: (String) -> Unit = {},
        onAmplitude: (Float) -> Unit = {},
        callback: (Result<TranscriptCapture>) -> Unit,
    ) {
        val requestId = generation.incrementAndGet()
        executor.execute {
            var recorder: AudioRecord? = null
            var stream: com.k2fsa.sherpa.onnx.OnlineStream? = null
            var captureStartedMs = 0L
            var firstPartialMs = -1L
            try {
                check(asr.isReady) { "Local Tamil ASR is still loading" }
                val sampleRate = 16000
                val min = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                check(min > 0) { "AudioRecord unsupported: getMinBufferSize=$min" }
                recorder = AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, sampleRate * 2))
                activeRecorder = recorder
                check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone initialization failed" }
                stream = asr.newStream()
                val shortBuffer = ShortArray(320)
                var sampleCount = 0L
                val detector = VoiceActivityGate.EndOfSpeechDetector()
                var lastPartial = ""
                val preRoll = ArrayDeque<FloatArray>()
                recorder.startRecording()
                check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone did not enter recording state" }
                captureStartedMs = SystemClock.elapsedRealtime()
                while (requestId == generation.get()) {
                    val count = recorder.read(shortBuffer, 0, shortBuffer.size)
                    if (requestId != generation.get()) throw CancellationException("Microphone capture stopped")
                    if (count < 0) error("Microphone read failed: AudioRecord error $count")
                    if (count > 0) {
                        val floats = FloatArray(count)
                        var energy = 0.0
                        for (i in 0 until count) {
                            val value = shortBuffer[i].toInt() / 32768f
                            floats[i] = value
                            energy += value * value
                        }
                        val level = (sqrt(energy / count) * 3.2).toFloat().coerceIn(0f, 1f)
                        onAmplitude(level)
                        // Keep only speech plus a short leading buffer. Silence/noise remains local.
                        val wasSpeech = detector.hasSpeech
                        if (!wasSpeech) {
                            preRoll.addLast(floats)
                            while (preRoll.size > 4) preRoll.removeFirst()
                        }
                        val ended = detector.observe(level, SystemClock.elapsedRealtime())
                        if (!wasSpeech && detector.hasSpeech) {
                            // Feed the preceding 80 ms too, avoiding clipped first syllables.
                            while (preRoll.isNotEmpty()) {
                                val frame = preRoll.removeFirst()
                                sampleCount += frame.size
                                asr.accept(stream, frame, sampleRate)
                                asr.decodeReady(stream)
                            }
                        } else if (wasSpeech && VoiceActivityGate.isSpeech(level)) {
                            sampleCount += count
                            asr.accept(stream, floats, sampleRate)
                            asr.decodeReady(stream)
                        }
                        val partial = asr.text(stream).trim()
                        if (partial.isNotBlank() && partial != lastPartial) {
                            lastPartial = partial
                            if (firstPartialMs < 0L) firstPartialMs = SystemClock.elapsedRealtime() - captureStartedMs
                            onPartialTranscript(partial)
                        }
                        // A short pause ends the utterance; any resumed speech resets the timer.
                        // Partial words stay visible while the local recognizer continues decoding.
                        if (ended && partial.isNotBlank()) break
                    }
                }
                if (requestId != generation.get()) throw CancellationException("Microphone capture stopped")
                if (!detector.hasSpeech) {
                    // Silence/noise-only input is ignored; keep the same session waiting.
                    callback(Result.failure(IllegalStateException("No speech detected; continue listening")))
                } else {
                    val captureMs = SystemClock.elapsedRealtime() - captureStartedMs
                    val finalizeStartedNs = SystemClock.elapsedRealtimeNanos()
                    asr.finish(stream)
                    val finalizationMs = (SystemClock.elapsedRealtimeNanos() - finalizeStartedNs) / 1_000_000L
                    val finalText = asr.text(stream).trim().ifBlank { lastPartial }
                    check(finalText.isNotBlank()) { "Local Tamil ASR returned an empty transcript" }
                    val audioSeconds = sampleCount.toDouble() / sampleRate
                    callback(Result.success(TranscriptCapture(finalText, audioSeconds, firstPartialMs, captureMs, finalizationMs)))
                }
            } catch (error: Exception) {
                if (requestId == generation.get()) callback(Result.failure(error))
            } finally {
                onAmplitude(0f)
                try { recorder?.stop() } catch (_: Exception) {}
                try { recorder?.release() } catch (_: Exception) {}
                if (activeRecorder === recorder) activeRecorder = null
                try { stream?.release() } catch (_: Exception) {}
            }
        }
    }

    fun cancel() {
        generation.incrementAndGet()
        try { activeRecorder?.stop() } catch (_: Exception) {}
    }

    fun shutdown() {
        cancel()
        executor.shutdownNow()
        try { executor.awaitTermination(1, TimeUnit.SECONDS) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
    }

    private fun wav(pcm: ByteArray, sampleRate: Int): ByteArray {
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII)); header.putInt(36 + pcm.size)
        header.put("WAVE".toByteArray(Charsets.US_ASCII)); header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16); header.putShort(1); header.putShort(1); header.putInt(sampleRate)
        header.putInt(sampleRate * 2); header.putShort(2); header.putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII)); header.putInt(pcm.size)
        return header.array() + pcm
    }
}
