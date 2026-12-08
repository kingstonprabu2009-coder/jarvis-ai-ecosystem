package com.kingston.jarvis.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.sqrt

/** Offline Tamil speech using the CC-BY-4.0 Piper Rasa male voice and sherpa-onnx. */
class PiperRasaTamilTts(context: Context) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val cancelled = AtomicBoolean(false)
    @Volatile private var engine: OfflineTts? = null
    @Volatile private var acknowledgementAudio: com.k2fsa.sherpa.onnx.GeneratedAudio? = null
    @Volatile private var audioTrack: AudioTrack? = null
    @Volatile private var speechSpeed: Float = SpeechSpeed.DEFAULT
    @Volatile private var speechGain: Float = PcmGainLimiter.DEFAULT_GAIN
    @Volatile var lastFirstAudioLatencyMs: Long? = null
        private set

    data class SampleMetrics(val synthesisMs: Long, val durationSeconds: Float, val sampleRate: Int, val sampleCount: Int)

    fun isReady(): Boolean = engine != null

    @Synchronized
    private fun ensureExecutor(): ExecutorService {
        if (executor.isShutdown || executor.isTerminated) executor = Executors.newSingleThreadExecutor()
        return executor
    }

    /** Serialize submission with release so a disposed executor is never reused. */
    private fun submit(task: () -> Unit): Boolean = synchronized(this) {
        try {
            ensureExecutor().execute(task)
            true
        } catch (rejected: RejectedExecutionException) {
            android.util.Log.w("JarvisTTS", "TTS executor rejected work; recreating it", rejected)
            executor = Executors.newSingleThreadExecutor()
            try {
                executor.execute(task)
                true
            } catch (retry: RejectedExecutionException) {
                android.util.Log.e("JarvisTTS", "TTS executor unavailable after recreation", retry)
                false
            }
        }
    }

    fun setSpeechSpeed(value: Float) { speechSpeed = SpeechSpeed.clamp(value) }
    fun setSpeechGain(value: Float) { speechGain = value.coerceIn(0.5f, 2.5f) }
    private fun toPcmShort(sample: Float): Short = (PcmGainLimiter.apply(sample, speechGain) * 32767f).toInt().coerceIn(-32767, 32767).toShort()

    /** Load the local voice engine in the background before the first live reply is needed. */
    fun prepare(callback: (Boolean, Long, String) -> Unit = { _, _, _ -> }) {
        if (engine != null) {
            main.post { callback(true, 0L, "already prepared") }
            return
        }
        val accepted = submit {
            val started = System.nanoTime()
            val result = runCatching { prewarmEngineAndAcknowledgement() }
            val elapsed = (System.nanoTime() - started) / 1_000_000L
            main.post { callback(result.isSuccess, elapsed, result.exceptionOrNull()?.message.orEmpty()) }
        }
        if (!accepted) main.post { callback(false, 0L, "TTS executor unavailable") }
    }

    fun speakTamil(text: String, onAmplitude: (Float) -> Unit = {}, onFirstAudio: (Long) -> Unit = {}, callback: (String) -> Unit) {
        cancelled.set(false)
        lastFirstAudioLatencyMs = null
        val accepted = submit {
            val message = runCatching { streamSpeech(text, onAmplitude, onFirstAudio) }
                .fold(onSuccess = { it }, onFailure = { "Piper Rasa TTS failed: ${it.message ?: it.javaClass.simpleName}" })
            main.post { onAmplitude(0f); callback(message) }
        }
        if (!accepted) {
            android.util.Log.w("JarvisTTS", "Ignoring speech request because the TTS executor is unavailable")
            main.post { onAmplitude(0f); callback("Piper Rasa TTS unavailable.") }
        }
    }

    /** Pre-generate the short acknowledgement so the first spoken response does not wait for synthesis. */
    @Synchronized
    private fun prewarmEngineAndAcknowledgement() {
        val tts = ensureEngine()
        if (acknowledgementAudio == null) {
            val codepoints = phonemize("ஓகே", tts.lang().ifBlank { "ta" })
            val config = GenerationConfig().apply {
                phonemeCodepoints = codepoints
                speed = speechSpeed
                silenceScale = 0.16f
            }
            acknowledgementAudio = tts.generateWithConfig("", config).also {
                check(it.samples.isNotEmpty()) { "Piper acknowledgement pre-generation returned no samples" }
            }
        }
    }

    /** Measures synthesis through the first successful AudioTrack write, matching the live path. */
    fun benchmarkFirstAudioMs(text: String): Long {
        require(text.isNotBlank()) { "No Tamil text to benchmark" }
        val firstSentence = speechChunks(text).first()
        val started = System.nanoTime()
        val generated = synthesize(firstSentence)
        val samples = generated.samples
        check(samples.isNotEmpty()) { "sherpa-onnx produced no first-sentence audio samples" }
        val sampleRate = generated.sampleRate
        val minBuffer = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(minBuffer > 0) { "Android audio output is unavailable ($minBuffer)" }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(max(minBuffer, 16384))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        try {
            track.play()
            val count = minOf(2048, samples.size)
            val pcm = ShortArray(count) { toPcmShort(samples[it]) }
            val written = track.write(pcm, 0, pcm.size, AudioTrack.WRITE_BLOCKING)
            check(written > 0) { "AudioTrack did not accept the first speech samples ($written)" }
            return (System.nanoTime() - started) / 1_000_000L
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }

    /** Used by CI instrumentation to produce a real WAV from the bundled model. */
    fun synthesizeWavBlocking(text: String, output: File): SampleMetrics {
        val started = System.nanoTime()
        val generated = synthesize(text)
        check(generated.save(output.absolutePath)) { "sherpa-onnx could not write the WAV sample" }
        val elapsed = (System.nanoTime() - started) / 1_000_000L
        return SampleMetrics(elapsed, generated.samples.size.toFloat() / generated.sampleRate, generated.sampleRate, generated.samples.size)
    }

    private fun streamSpeech(text: String, onAmplitude: (Float) -> Unit, onFirstAudio: (Long) -> Unit): String {
        require(text.isNotBlank()) { "No Tamil text to speak" }
        val sentences = speechChunks(text)
        var track: AudioTrack? = null
        var firstAudioStartedNs = 0L
        try {
            sentences.forEach { sentence ->
                if (cancelled.get()) return@forEach
                // Synthesize only the next sentence, then immediately enqueue it for playback.
                // This avoids waiting for an entire paragraph before the user hears anything.
                if (firstAudioStartedNs == 0L) firstAudioStartedNs = System.nanoTime()
                val generated = synthesize(sentence)
                val samples = generated.samples
                check(samples.isNotEmpty()) { "Piper Rasa generated no audio samples" }
                val sampleRate = generated.sampleRate
                val outputTrack = track ?: run {
                    val minBuffer = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    check(minBuffer > 0) { "Android audio output is unavailable ($minBuffer)" }
                    AudioTrack.Builder()
                        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(AudioFormat.Builder().setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                        .setBufferSizeInBytes(max(minBuffer, 16384))
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build()
                        .also { created ->
                            check(created.state == AudioTrack.STATE_INITIALIZED) { "AudioTrack initialization failed (state=${created.state}, sampleRate=$sampleRate, minBuffer=$minBuffer)" }
                            created.setVolume(AudioTrack.getMaxVolume())
                            track = created
                            audioTrack = created
                            created.play()
                            android.util.Log.i("JarvisTTS", "AudioTrack started state=${created.state} playState=${created.playState} sampleRate=$sampleRate buffer=${max(minBuffer, 16384)} volume=${AudioTrack.getMaxVolume()}")
                        }
                }
                var offset = 0
                val chunkSize = 2048
                while (offset < samples.size && !cancelled.get()) {
                    val count = minOf(chunkSize, samples.size - offset)
                    var energy = 0f
                    val pcm = ShortArray(count) { i ->
                        val sample = samples[offset + i]
                        energy += sample * sample
                        toPcmShort(sample)
                    }
                    val level = (sqrt(energy / count) * 3.2f).coerceIn(0f, 1f)
                    main.post { if (!cancelled.get()) onAmplitude(level) }
                    var writtenOffset = 0
                    while (writtenOffset < pcm.size && !cancelled.get()) {
                        val written = outputTrack.write(pcm, writtenOffset, pcm.size - writtenOffset, AudioTrack.WRITE_BLOCKING)
                        if (written < 0 && !cancelled.get()) {
                            android.util.Log.e("JarvisTTS", "AudioTrack write error=$written state=${outputTrack.state} playState=${outputTrack.playState} sampleRate=$sampleRate")
                            error("AudioTrack playback interrupted ($written)")
                        }
                        if (written == 0 && !cancelled.get()) {
                            android.util.Log.e("JarvisTTS", "AudioTrack write returned 0 state=${outputTrack.state} playState=${outputTrack.playState} sampleRate=$sampleRate")
                            error("AudioTrack stopped accepting speech audio")
                        }
                        if (cancelled.get()) break
                        if (lastFirstAudioLatencyMs == null) {
                            val latency = (System.nanoTime() - firstAudioStartedNs) / 1_000_000L
                            lastFirstAudioLatencyMs = latency
                            android.util.Log.i("JarvisTTS", "first AudioTrack write accepted samples=$written latency_ms=$latency state=${outputTrack.state} playState=${outputTrack.playState}")
                            main.post { onFirstAudio(latency) }
                        }
                        writtenOffset += written
                    }
                    if (writtenOffset != pcm.size) break
                    offset += count
                }
            }
        } catch (failure: Throwable) {
            android.util.Log.e("JarvisTTS", "Piper AudioTrack playback failed", failure)
            throw failure
        } finally {
            track?.let {
                runCatching { it.stop() }
                it.release()
                if (audioTrack === it) audioTrack = null
            }
        }
        return if (cancelled.get()) "Piper Rasa Male speech stopped." else "Speaking with Piper Rasa Male · offline Tamil · sherpa-onnx."
    }

    private fun speechChunks(text: String): List<String> {
        val sentences = text.trim().split(Regex("(?<=[.!?।])\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
        return sentences.flatMap { sentence ->
            if (sentence.length <= 260) listOf(sentence) else {
                val chunks = mutableListOf<String>()
                val current = StringBuilder()
                sentence.split(Regex("\\s+")).forEach { word ->
                    if (current.isNotEmpty() && current.length + word.length + 1 > 260) {
                        chunks += current.toString()
                        current.setLength(0)
                    }
                    if (current.isNotEmpty()) current.append(' ')
                    current.append(word)
                }
                if (current.isNotEmpty()) chunks += current.toString()
                chunks
            }
        }
    }

    @Synchronized
    private fun synthesize(text: String): com.k2fsa.sherpa.onnx.GeneratedAudio {
        require(text.isNotBlank()) { "No Tamil text to synthesize" }
        val tts = ensureEngine()
        if (text.trim().trimEnd('.', '!', '?') == "ஓகே") acknowledgementAudio?.let { return it }
        val codepoints = phonemize(text, tts.lang().ifBlank { "ta" })
        val config = GenerationConfig().apply {
            phonemeCodepoints = codepoints
            speed = speechSpeed
            silenceScale = 0.16f
        }
        return tts.generateWithConfig("", config)
    }

    private fun phonemize(text: String, voice: String): Array<IntArray> = PiperPhonemizerRuntime.phonemize(text, voice)

    @Synchronized
    private fun ensureEngine(): OfflineTts {
        engine?.let { return it }
        PiperPhonemizerRuntime.ensureInitialized(app)
        val vits = OfflineTtsVitsModelConfig().apply {
            model = "piper-rasa/ta_IN-rasa_male-medium.onnx"
            tokens = "piper-rasa/tokens.txt"
            noiseScale = 0.667f
            noiseScaleW = 0.8f
            lengthScale = 1.0f
        }
        val modelConfig = OfflineTtsModelConfig().apply {
            this.vits = vits
            numThreads = 2
            debug = false
            provider = "cpu"
        }
        val config = OfflineTtsConfig().apply {
            model = modelConfig
            silenceScale = 0.16f
        }
        return OfflineTts(app.assets, config).also { engine = it }
    }

    fun stopSpeaking() {
        cancelled.set(true)
        audioTrack?.let { track ->
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
        }
    }

    fun release() = synchronized(this) {
        stopSpeaking()
        executor.shutdownNow()
        engine?.release()
        engine = null
        acknowledgementAudio = null
    }

}
