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
import com.k2fsa.sherpa.onnx.OfflineTtsCallback
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/** Offline Tamil speech using the CC-BY-4.0 Piper Rasa male voice and sherpa-onnx. */
class PiperRasaTamilTts(context: Context) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val cancelled = AtomicBoolean(false)
    @Volatile private var engine: OfflineTts? = null
    @Volatile private var audioTrack: AudioTrack? = null

    data class SampleMetrics(val synthesisMs: Long, val durationSeconds: Float, val sampleRate: Int, val sampleCount: Int)

    fun speakTamil(text: String, callback: (String) -> Unit) {
        cancelled.set(false)
        executor.execute {
            val message = runCatching { streamSpeech(text.take(900)) }
                .fold(onSuccess = { it }, onFailure = { "Piper Rasa TTS failed: ${it.message ?: it.javaClass.simpleName}" })
            main.post { callback(message) }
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

    private fun streamSpeech(text: String): String {
        require(text.isNotBlank()) { "No Tamil text to speak" }
        val tts = ensureEngine()
        val codepoints = phonemize(text, tts.getLang().ifBlank { "ta" })
        val config = GenerationConfig().apply {
            setPhonemeCodepoints(codepoints)
            setSpeed(1.0f)
            setSilenceScale(0.16f)
        }
        val sampleRate = tts.getSampleRate()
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
            tts.generateWithConfigAndCallback("", config, OfflineTtsCallback { samples ->
                if (cancelled.get()) return@OfflineTtsCallback 0
                val pcm = ShortArray(samples.size) { i -> (samples[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
                var offset = 0
                while (offset < pcm.size && !cancelled.get()) {
                    val written = track.write(pcm, offset, pcm.size - offset, AudioTrack.WRITE_BLOCKING)
                    if (written <= 0) return@OfflineTtsCallback 0
                    offset += written
                }
                if (offset == pcm.size && !cancelled.get()) 1 else 0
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
        val codepoints = phonemize(text, tts.getLang().ifBlank { "ta" })
        val config = GenerationConfig().apply {
            setPhonemeCodepoints(codepoints)
            setSpeed(1.0f)
            setSilenceScale(0.16f)
        }
        return tts.generateWithConfig("", config)
    }

    private fun phonemize(text: String, voice: String): Array<IntArray> {
        val result = piperPhonemizeText(text, voice) ?: error("Piper phonemizer could not process Tamil text")
        return try {
            Array(result.numSentences) { index -> result.getPhonemes(index) }
        } finally {
            result.close()
        }
    }

    @Synchronized
    private fun ensureEngine(): OfflineTts {
        engine?.let { return it }
        val dir = File(app.filesDir, "piper-rasa").apply { mkdirs() }
        val model = File(dir, "ta_IN-rasa_male-medium.onnx")
        val tokens = File(dir, "tokens.txt")
        if (!model.isFile || model.length() < 50_000_000L) {
            app.assets.open("piper-rasa/ta_IN-rasa_male-medium.onnx").use { input -> model.outputStream().use(input::copyTo) }
        }
        if (!tokens.isFile || tokens.length() < 100L) {
            app.assets.open("piper-rasa/tokens.txt").use { input -> tokens.outputStream().use(input::copyTo) }
        }
        check(model.isFile && model.length() >= 50_000_000L && tokens.isFile) { "Bundled Piper Rasa model assets are missing or incomplete" }
        synchronized(PHONEMIZER_LOCK) {
            if (!phonemizerReady) {
                piperPhonemizeInitialize(app)
                phonemizerReady = true
            }
        }
        val vits = OfflineTtsVitsModelConfig.builder()
            .setModel(model.absolutePath)
            .setTokens(tokens.absolutePath)
            .setNoiseScale(0.667f)
            .setNoiseScaleW(0.8f)
            .setLengthScale(1.0f)
            .build()
        val modelConfig = OfflineTtsModelConfig.builder()
            .setVits(vits)
            .setNumThreads(2)
            .setDebug(false)
            .setProvider("cpu")
            .build()
        val config = OfflineTtsConfig.builder().setModel(modelConfig).setSilenceScale(0.16f).build()
        return OfflineTts(config).also { engine = it }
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
