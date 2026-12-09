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
    @Volatile private var liveSessionStream: com.k2fsa.sherpa.onnx.OnlineStream? = null
    @Volatile var isLiveSessionRunning: Boolean = false
        private set
    @Volatile private var liveSessionQueued: Boolean = false
    @Volatile private var releaseStreamOnExit: Boolean = false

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

    /**
     * One microphone recorder and one sherpa OnlineStream stay alive for the whole Live session.
     * Each completed utterance resets decoder state in-place; it does not allocate/release a stream.
     */
    fun startLiveSession(
        asr: SherpaTamilAsr,
        configuredSilenceMs: () -> Long = { VoiceActivityGate.DEFAULT_END_OF_SPEECH_SILENCE_MS },
        onSpeechStarted: () -> Unit = {},
        ttsCaptureSnapshot: () -> TtsCaptureSnapshot = { TtsCaptureSnapshot() },
        onBargeInDecision: (BargeInDecision) -> Unit = {},
        onPartialTranscript: (String) -> Unit = {},
        onAmplitude: (Float) -> Unit = {},
        onUtterance: (Result<TranscriptCapture>) -> Unit,
    ) {
        synchronized(this) {
            if (liveSessionQueued || isLiveSessionRunning) return
            liveSessionQueued = true
            releaseStreamOnExit = false
        }
        val requestId = generation.incrementAndGet()
        executor.execute {
            var recorder: AudioRecord? = null
            var echoCanceler: AcousticEchoCanceler? = null
            var noiseSuppressor: NoiseSuppressor? = null
            var utteranceStartedMs = 0L
            var ttsCandidateStartedAtMs = 0L
            var candidateVoicedMs = 0L
            var candidateDuringTts = false
            var candidateTtsText = ""
            var speechStartNotified = false
            var firstPartialMs = -1L
            var sampleCount = 0L
            var lastPartial = ""
            var detector = VoiceActivityGate.EndOfSpeechDetector(configuredSilenceMs)
            val preRoll = ArrayDeque<FloatArray>()
            try {
                if (requestId != generation.get()) return@execute
                check(asr.isReady) { "Local Tamil ASR is still loading" }
                val sampleRate = 16000
                val min = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                check(min > 0) { "AudioRecord unsupported: getMinBufferSize=$min" }
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION, sampleRate, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(min, sampleRate * 2)
                )
                activeRecorder = recorder
                check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone initialization failed" }
                echoCanceler = runCatching {
                    if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(recorder.audioSessionId)?.also { it.enabled = true } else null
                }.getOrNull()
                noiseSuppressor = runCatching {
                    if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(recorder.audioSessionId)?.also { it.enabled = true } else null
                }.getOrNull()
                android.util.Log.i("JarvisLiveMic", "VOICE_COMMUNICATION source; AEC=${echoCanceler?.enabled == true}; NS=${noiseSuppressor?.enabled == true}")
                val stream = synchronized(this@MicrophoneCapture) {
                    liveSessionStream ?: asr.newStream().also { liveSessionStream = it }
                }
                val shortBuffer = ShortArray(320)
                recorder.startRecording()
                check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone did not enter recording state" }
                isLiveSessionRunning = true
                android.util.Log.i("JarvisLiveMic", "Live microphone active; persistent sherpa stream retained for session; start_threshold=0.025 continuation_threshold=0.0125 end_silence_ms=${configuredSilenceMs()}")
                while (requestId == generation.get()) {
                    val count = recorder.read(shortBuffer, 0, shortBuffer.size)
                    if (requestId != generation.get()) break
                    if (count < 0) error("Microphone read failed: AudioRecord error $count")
                    if (count == 0) continue
                    val floats = FloatArray(count)
                    var energy = 0.0
                    for (i in 0 until count) {
                        val value = shortBuffer[i].toInt() / 32768f
                        floats[i] = value
                        energy += value * value
                    }
                    val level = (sqrt(energy / count) * 3.2).toFloat().coerceIn(0f, 1f)
                    onAmplitude(level)
                    val wasSpeech = detector.hasSpeech
                    if (!wasSpeech) {
                        preRoll.addLast(floats)
                        while (preRoll.size > 4) preRoll.removeFirst()
                    }
                    val now = SystemClock.elapsedRealtime()
                    val currentText = if (lastPartial.isNotBlank()) lastPartial else runCatching { asr.text(stream) }.getOrDefault("")
                    val ended = detector.observe(level, now, currentText)
                    if (!wasSpeech && detector.hasSpeech) {
                        utteranceStartedMs = now
                        firstPartialMs = -1L
                        sampleCount = 0L
                        lastPartial = ""
                        val tts = ttsCaptureSnapshot()
                        candidateDuringTts = tts.active && tts.startedAtMs > 0L
                        ttsCandidateStartedAtMs = if (tts.active) tts.startedAtMs else 0L
                        candidateTtsText = tts.spokenText
                        candidateVoicedMs = if (VoiceActivityGate.isSpeech(level)) (count * 1000L / sampleRate) else 0L
                        speechStartNotified = !candidateDuringTts
                        if (speechStartNotified) onSpeechStarted()
                        // 80 ms pre-roll preserves the initial consonant/syllable at turn start.
                        while (preRoll.isNotEmpty()) {
                            val frame = preRoll.removeFirst()
                            sampleCount += frame.size
                            asr.accept(stream, frame, sampleRate)
                            asr.decodeReady(stream)
                        }
                    } else if (wasSpeech) {
                        if (VoiceActivityGate.isSpeechContinuation(level)) {
                            candidateVoicedMs += count * 1000L / sampleRate
                            sampleCount += count
                            asr.accept(stream, floats, sampleRate)
                            asr.decodeReady(stream)
                        }
                    }
                    val partial = asr.text(stream).trim()
                    if (partial.isNotBlank() && partial != lastPartial) {
                        lastPartial = partial
                        if (firstPartialMs < 0L) firstPartialMs = (SystemClock.elapsedRealtime() - utteranceStartedMs).coerceAtLeast(0L)
                        onPartialTranscript(partial)
                    }
                    if (candidateDuringTts && !speechStartNotified) {
                        val tts = ttsCaptureSnapshot()
                        if (tts.active && tts.spokenText.isNotBlank()) candidateTtsText = tts.spokenText
                        val decision = BargeInDecisionPolicy.evaluate(now, ttsCandidateStartedAtMs, candidateVoicedMs, partial, candidateTtsText)
                        if (decision.accepted) {
                            speechStartNotified = true
                            onBargeInDecision(decision)
                            onSpeechStarted()
                        } else if (ended) {
                            onBargeInDecision(decision)
                        }
                    }
                    if (ended) {
                        val captureMs = (now - utteranceStartedMs).coerceAtLeast(0L)
                        val finalizeStarted = SystemClock.elapsedRealtimeNanos()
                        // A single blank/failed finalization must not escape the turn loop:
                        // finishAndReset resets the decoder in its finally block, so the same
                        // microphone recorder and OnlineStream can safely accept the next turn.
                        val finalized = SherpaDecodePolicy.finalizeTurn { asr.finishAndReset(stream, lastPartial) }
                        val finalizationMs = (SystemClock.elapsedRealtimeNanos() - finalizeStarted) / 1_000_000L
                        val audioSeconds = sampleCount.toDouble() / sampleRate
                        if (!candidateDuringTts || speechStartNotified) {
                            val speechEndAtMs=detector.speechEndAtMs ?: now
                            finalized.fold(
                                onSuccess = { finalText ->
                                    android.util.Log.i("JarvisLiveMic", "Utterance finalized; persistent stream reset; chars=${finalText.length} audio_s=${"%.2f".format(audioSeconds)}")
                                    onUtterance(Result.success(TranscriptCapture(finalText, audioSeconds, firstPartialMs, captureMs, finalizationMs, speechEndAtMs)))
                                },
                                onFailure = { error ->
                                    android.util.Log.w("JarvisLiveMic", "Turn finalization failed; persistent microphone loop will continue", error)
                                    onUtterance(Result.failure(error))
                                }
                            )
                        } else {
                            android.util.Log.i("JarvisLiveMic", "Ignored TTS echo candidate; voiced_ms=$candidateVoicedMs chars=${lastPartial.length}")
                        }
                        detector = VoiceActivityGate.EndOfSpeechDetector(configuredSilenceMs)
                        firstPartialMs = -1L
                        sampleCount = 0L
                        lastPartial = ""
                        preRoll.clear()
                        candidateDuringTts = false
                        ttsCandidateStartedAtMs = 0L
                        candidateVoicedMs = 0L
                        candidateTtsText = ""
                        speechStartNotified = false
                    }
                }
            } catch (error: Exception) {
                if (requestId == generation.get()) onUtterance(Result.failure(error))
            } finally {
                onAmplitude(0f)
                try { recorder?.stop() } catch (_: Exception) {}
                try { recorder?.release() } catch (_: Exception) {}
                try { echoCanceler?.release() } catch (_: Exception) {}
                try { noiseSuppressor?.release() } catch (_: Exception) {}
                if (activeRecorder === recorder) activeRecorder = null
                isLiveSessionRunning = false
                synchronized(this@MicrophoneCapture) {
                    liveSessionQueued = false
                    if (releaseStreamOnExit) {
                        try { liveSessionStream?.release() } catch (_: Exception) {}
                        liveSessionStream = null
                        releaseStreamOnExit = false
                    }
                }
            }
        }
    }

    fun cancel() = stopLiveSession()

    fun stopLiveSession() {
        generation.incrementAndGet()
        synchronized(this) { releaseStreamOnExit = true }
        val recorder = activeRecorder
        try { recorder?.stop() } catch (_: Exception) {}
        if (recorder == null) synchronized(this) {
            if (!liveSessionQueued) {
                try { liveSessionStream?.release() } catch (_: Exception) {}
                liveSessionStream = null
                releaseStreamOnExit = false
                isLiveSessionRunning = false
            }
        }
    }

    fun shutdown() {
        stopLiveSession()
        executor.shutdownNow()
        try { executor.awaitTermination(1, TimeUnit.SECONDS) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        synchronized(this) {
            try { liveSessionStream?.release() } catch (_: Exception) {}
            liveSessionStream = null
            releaseStreamOnExit = false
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
