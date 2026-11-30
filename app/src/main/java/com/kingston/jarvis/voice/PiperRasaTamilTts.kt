package com.kingston.jarvis.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.Executors
import kotlin.jvm.functions.Function1
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.sqrt

/** Offline Tamil speech using the CC-BY-4.0 Piper Rasa male voice and sherpa-onnx. */
/** A named Kotlin Function1 is required by sherpa-onnx JNI, which resolves invoke(FloatArray): Integer by JNI signature.
 * Avoid passing a compiler-generated lambda class directly across this native boundary.
 */
private class SherpaAudioChunkCallback(
    private val handler: (FloatArray) -> Int
) : Function1<FloatArray, Int> {
    override fun invoke(samples: FloatArray): Int = handler(samples)
}

class PiperRasaTamilTts(context: Context) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val cancelled = AtomicBoolean(false)
    @Volatile private var engine: OfflineTts? = null
    @Volatile private var audioTrack: AudioTrack? = null

    data class SampleMetrics(val synthesisMs: Long, val durationSeconds: Float, val sampleRate: Int, val sampleCount: Int)

    fun speakTamil(text: String, onAmplitude: (Float) -> Unit = {}, callback: (String) -> Unit) {
        cancelled.set(false)
        executor.execute {
            val message = runCatching { streamSpeech(text.take(900), onAmplitude) }
                .fold(onSuccess = { it }, onFailure = { "Piper Rasa TTS failed: ${it.message ?: it.javaClass.simpleName}" })
            main.post { onAmplitude(0f); callback(message) }
        }
    }

    /** Measures time until sherpa-onnx produces its first audio chunk, without playing audio. */
    fun benchmarkFirstAudioMs(text: String): Long {
        require(text.isNotBlank()) { "No Tamil text to benchmark" }
        val started = System.nanoTime()
        val tts = ensureEngine()
        val codepoints = phonemize(text, tts.lang().ifBlank { "ta" })
        val config = GenerationConfig().apply {
            phonemeCodepoints = codepoints
            speed = 1.0f
            silenceScale = 0.16f
        }
        var firstAudioMs = -1L
        tts.generateWithConfigAndCallback("", config, SherpaAudioChunkCallback { _ ->
            if (firstAudioMs < 0L) firstAudioMs = (System.nanoTime() - started) / 1_000_000L
            0 // Stop after the first generated chunk; this is a latency probe, not playback.
        })
        check(firstAudioMs >= 0L) { "sherpa-onnx did not emit a first audio chunk" }
        return firstAudioMs
    }

    /** Used by CI instrumentation to produce a real WAV from the bundled model. */
    fun synthesizeWavBlocking(text: String, output: File): SampleMetrics {
        val started = System.nanoTime()
        val generated = synthesize(text)
        check(generated.save(output.absolutePath)) { "sherpa-onnx could not write the WAV sample" }
        val elapsed = (System.nanoTime() - started) / 1_000_000L
        return SampleMetrics(elapsed, generated.samples.size.toFloat() / generated.sampleRate, generated.sampleRate, generated.samples.size)
    }

    private fun streamSpeech(text: String, onAmplitude: (Float) -> Unit): String {
        require(text.isNotBlank()) { "No Tamil text to speak" }
        val tts = ensureEngine()
        val codepoints = phonemize(text, tts.lang().ifBlank { "ta" })
        val config = GenerationConfig().apply {
            phonemeCodepoints = codepoints
            speed = 1.0f
            silenceScale = 0.16f
        }
        val sampleRate = tts.sampleRate()
        val minBuffer = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(minBuffer > 0) { "Android audio output is unavailable ($minBuffer)" }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(max(minBuffer, 8192))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        audioTrack = track
        track.play()
        try {
            tts.generateWithConfigAndCallback("", config, SherpaAudioChunkCallback { samples ->
                if (cancelled.get()) 0 else {
                    var energy = 0f
                    for (sample in samples) energy += sample * sample
                    val level = if (samples.isEmpty()) 0f else (sqrt(energy / samples.size) * 3.2f).coerceIn(0f, 1f)
                    main.post { if (!cancelled.get()) onAmplitude(level) }
                    val pcm = ShortArray(samples.size) { i -> (samples[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
                    var offset = 0
                    while (offset < pcm.size && !cancelled.get()) {
                        val written = track.write(pcm, offset, pcm.size - offset, AudioTrack.WRITE_BLOCKING)
                        if (written <= 0) break
                        offset += written
                    }
                    if (offset == pcm.size && !cancelled.get()) 1 else 0
                }
            })
        } finally {
            runCatching { track.stop() }
            track.release()
            if (audioTrack === track) audioTrack = null
        }
        return if (cancelled.get()) "Piper Rasa Male speech stopped." else "Speaking with Piper Rasa Male · offline Tamil · sherpa-onnx."
    }

    private fun synthesize(text: String): com.k2fsa.sherpa.onnx.GeneratedAudio {
        require(text.isNotBlank()) { "No Tamil text to synthesize" }
        val tts = ensureEngine()
        val codepoints = phonemize(text, tts.lang().ifBlank { "ta" })
        val config = GenerationConfig().apply {
            phonemeCodepoints = codepoints
            speed = 1.0f
            silenceScale = 0.16f
        }
        return tts.generateWithConfig("", config)
    }

    private fun phonemize(text: String, voice: String): Array<IntArray> {
        val result = piperPhonemizeText(text, voice) ?: error("Piper phonemizer could not process Tamil text")
        return try {
            Array(result.numSentences) { index -> result.getPhonemes(index) }
                .filter { it.isNotEmpty() }
                .toTypedArray()
                .also { check(it.isNotEmpty()) { "Piper phonemizer returned no Tamil phonemes" } }
        } finally {
            result.close()
        }
    }

    @Synchronized
    private fun ensureEngine(): OfflineTts {
        engine?.let { return it }
        synchronized(PHONEMIZER_LOCK) {
            if (!phonemizerReady) {
                val initialized = piperPhonemizeInitialize(app)
                check(initialized >= 0) { "Piper phonemizer initialization failed ($initialized)" }
                phonemizerReady = true
            }
        }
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

    fun release() {
        stopSpeaking()
        executor.shutdownNow()
        synchronized(this) {
            engine?.release()
            engine = null
        }
    }

    private companion object {
        val PHONEMIZER_LOCK = Any()
        @Volatile var phonemizerReady = false
    }
}
