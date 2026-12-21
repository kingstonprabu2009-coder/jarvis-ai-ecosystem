package com.kingston.jarvis.voice

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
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

internal const val LIVE_MIC_PRE_ROLL_FRAMES = 10 // 200 ms at 20 ms per PCM frame

data class TranscriptCapture(
    val text: String,
    val audioSeconds: Double,
    val firstPartialMs: Long,
    val captureMs: Long,
    val finalizationMs: Long,
    val speechEndAtMs: Long = 0L,
)

class MicrophoneCapture {
    private val executor = Executors.newSingleThreadExecutor()
    private val generation = AtomicLong(0)
    @Volatile private var activeRecorder: AudioRecord? = null
    @Volatile var isLiveSessionRunning: Boolean = false
        private set
    @Volatile private var liveSessionQueued: Boolean = false
    @Volatile private var liveMuted: Boolean = false

    fun setLiveMuted(muted: Boolean) {
        liveMuted = muted
        LiveDiagnosticsLog.record("live_mic_mute", if (muted) "muted" else "unmuted")
    }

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

    /** Direct 16 kHz mono PCM streaming to Gemini Live; no local ASR or WAV staging. */
    fun startPcmLiveSession(
        configuredSilenceMs: () -> Long = { VoiceActivityGate.DEFAULT_END_OF_SPEECH_SILENCE_MS },
        onSpeechStarted: () -> Unit = {},
        onPcm: (ByteArray) -> Unit,
        onAudioEnd: (Long) -> Unit,
        onAmplitude: (Float) -> Unit = {},
        onFailure: (Throwable) -> Unit = {},
    ) {
        synchronized(this) {
            if (liveSessionQueued || isLiveSessionRunning) return
            liveSessionQueued = true
        }
        val requestId = generation.incrementAndGet()
        executor.execute {
            var recorder: AudioRecord? = null
            var echoCanceler: AcousticEchoCanceler? = null
            var noiseSuppressor: NoiseSuppressor? = null
            var detector = VoiceActivityGate.EndOfSpeechDetector(configuredSilenceMs)
            var streaming = false
            var pcmChunkCount = 0L
            fun emitPcm(packet: ByteArray) {
                if (liveMuted) return
                onPcm(packet)
                pcmChunkCount++
                if (pcmChunkCount == 1L || pcmChunkCount % 50L == 0L) {
                    android.util.Log.i("JarvisLiveMic", "mic_pcm_chunk count=${pcmChunkCount} bytes=${packet.size} sample_rate=16000")
                }
            }
            try {
                val rate = 16000
                val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                check(min > 0) { "AudioRecord unsupported: $min" }
                // Some OEM audio HALs reject VOICE_COMMUNICATION at 16 kHz while
                // supporting the same PCM format through MIC. Try the preferred
                // communication source first, then fall back without changing format.
                var selectedSource: Int? = null
                var initializationFailure: Exception? = null
                for (source in intArrayOf(MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.MIC)) {
                    val candidate = try {
                        AudioRecord(source, rate, AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, rate * 2))
                    } catch (security: SecurityException) {
                        throw security
                    } catch (error: Exception) {
                        initializationFailure = error
                        null
                    }
                    if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                        recorder = candidate
                        selectedSource = source
                        break
                    }
                    runCatching { candidate?.release() }
                }
                val initializedRecorder = checkNotNull(recorder) {
                    "Microphone initialization failed for VOICE_COMMUNICATION and MIC at 16 kHz; last_error=${initializationFailure?.javaClass?.simpleName ?: "AudioRecord.STATE_UNINITIALIZED"}"
                }
                recorder = initializedRecorder
                activeRecorder = initializedRecorder
                android.util.Log.i("JarvisLiveMic", "AudioRecord initialized · source=$selectedSource · sample_rate=$rate · channel=mono · pcm_s16le")
                echoCanceler = runCatching { if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(initializedRecorder.audioSessionId)?.also { it.enabled = true } else null }.getOrNull()
                noiseSuppressor = runCatching { if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(initializedRecorder.audioSessionId)?.also { it.enabled = true } else null }.getOrNull()
                val frame = ShortArray(320) // 20 ms @ 16 kHz
                val preRoll = ArrayDeque<ByteArray>()
                initializedRecorder.startRecording()
                check(initializedRecorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone did not enter recording state" }
                var recorderPausedForMute = false
                isLiveSessionRunning = true
                android.util.Log.i("JarvisLiveMic", "Direct Gemini PCM input active · 16 kHz mono · no local ASR")
                while (requestId == generation.get()) {
                    if (liveMuted) {
                        if (!recorderPausedForMute) {
                            if (streaming) onAudioEnd(detector.speechEndAtMs ?: SystemClock.elapsedRealtime())
                            streaming = false
                            detector = VoiceActivityGate.EndOfSpeechDetector(configuredSilenceMs)
                            preRoll.clear()
                            initializedRecorder.stop()
                            recorderPausedForMute = true
                            onAmplitude(0f)
                            LiveDiagnosticsLog.record("live_mic_capture", "AudioRecord paused by mute")
                        }
                        Thread.sleep(30L)
                        continue
                    }
                    if (recorderPausedForMute) {
                        initializedRecorder.startRecording()
                        check(initializedRecorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                            "Microphone did not resume after unmute"
                        }
                        recorderPausedForMute = false
                        detector = VoiceActivityGate.EndOfSpeechDetector(configuredSilenceMs)
                        preRoll.clear()
                        LiveDiagnosticsLog.record("live_mic_capture", "AudioRecord resumed after unmute")
                    }
                    val count = initializedRecorder.read(frame, 0, frame.size)
                    if (requestId != generation.get()) break
                    if (count < 0) error("Microphone read failed: $count")
                    if (count == 0) continue
                    var energy = 0.0
                    val bytes = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until count) { val v = frame[i]; energy += (v.toDouble() / 32768.0).let { it * it }; bytes.putShort(v) }
                    val level = (sqrt(energy / count) * 3.2).toFloat().coerceIn(0f, 1f)
                    onAmplitude(level)
                    val now = SystemClock.elapsedRealtime()
                    val wasSpeech = detector.hasSpeech
                    val packet = bytes.array()
                    if (!wasSpeech) { preRoll.addLast(packet); while (preRoll.size > LIVE_MIC_PRE_ROLL_FRAMES) preRoll.removeFirst() }
                    val ended = detector.observe(level, now)
                    if (!wasSpeech && detector.hasSpeech) {
                        streaming = true
                        onSpeechStarted()
                        while (preRoll.isNotEmpty()) emitPcm(preRoll.removeFirst())
                    } else if (streaming && wasSpeech) emitPcm(packet) // send quiet frames too: dropping them glued words together and cut sentences
                    if (ended && streaming) {
                        val speechEndAt = detector.speechEndAtMs ?: now
                        LiveDiagnosticsLog.record("vad_end", "silence_wait_ms=${(now-speechEndAt).coerceAtLeast(0L)} configured_pause_ms=${configuredSilenceMs().coerceIn(500L,3000L)}")
                        onAudioEnd(speechEndAt)
                        streaming = false
                        detector = VoiceActivityGate.EndOfSpeechDetector(configuredSilenceMs)
                        preRoll.clear()
                    }
                }
            } catch (error: Exception) {
                if (requestId == generation.get()) onFailure(error)
            } finally {
                if (streaming) onAudioEnd(detector.speechEndAtMs ?: SystemClock.elapsedRealtime())
                onAmplitude(0f)
                try { recorder?.stop() } catch (_: Exception) {}
                try { recorder?.release() } catch (_: Exception) {}
                try { echoCanceler?.release() } catch (_: Exception) {}
                try { noiseSuppressor?.release() } catch (_: Exception) {}
                if (activeRecorder === recorder) activeRecorder = null
                isLiveSessionRunning = false
                synchronized(this@MicrophoneCapture) { liveSessionQueued = false }
            }
        }
    }

    fun cancel() = stopLiveSession()

    fun stopLiveSession() {
        liveMuted = false
        generation.incrementAndGet()
        val recorder = activeRecorder
        try { recorder?.stop() } catch (_: Exception) {}
        if (recorder == null) synchronized(this) {
            if (!liveSessionQueued) isLiveSessionRunning = false
        }
    }

    fun shutdown() {
        stopLiveSession()
        executor.shutdownNow()
        try { executor.awaitTermination(1, TimeUnit.SECONDS) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        synchronized(this) {
            liveSessionQueued = false
            isLiveSessionRunning = false
        }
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
