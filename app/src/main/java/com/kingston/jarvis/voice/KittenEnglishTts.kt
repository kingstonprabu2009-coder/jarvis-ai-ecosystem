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
import com.k2fsa.sherpa.onnx.OfflineTtsKittenModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/** On-device English male voice: KittenTTS Nano 0.8 int8, Apache-2.0 model/voice pack. */
class KittenEnglishTts(context: Context) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val cancelled = AtomicBoolean(false)
    private val synthesisLock = Any()
    @Volatile private var engine: OfflineTts? = null
    @Volatile private var audioTrack: AudioTrack? = null
    @Volatile private var speechSpeed: Float = SpeechSpeed.DEFAULT

    data class SampleMetrics(val synthesisMs: Long, val durationSeconds: Float, val sampleRate: Int, val sampleCount: Int)

    fun isReady(): Boolean = engine != null

    fun setSpeechSpeed(value: Float) { speechSpeed = SpeechSpeed.clamp(value) }

    fun prepare(callback: (Boolean, Long, String) -> Unit = { _, _, _ -> }) {
        if (engine != null) { main.post { callback(true, 0L, "already prepared") }; return }
        executor.execute {
            val started = System.nanoTime()
            val result = runCatching { ensureEngine() }
            val elapsed = (System.nanoTime() - started) / 1_000_000L
            main.post { callback(result.isSuccess, elapsed, result.exceptionOrNull()?.message.orEmpty()) }
        }
    }

    fun speakEnglish(text: String, onAmplitude: (Float) -> Unit = {}, onFirstAudio: (Long) -> Unit = {}, callback: (String) -> Unit) {
        cancelled.set(false)
        executor.execute {
            val status = runCatching { streamSpeech(text, onAmplitude, onFirstAudio) }
                .fold({ it }, { "Kitten English TTS failed: ${it.message ?: it.javaClass.simpleName}" })
            main.post { onAmplitude(0f); callback(status) }
        }
    }

    fun synthesizeWavBlocking(text: String, output: File, sid: Int = 0): SampleMetrics {
        require(text.isNotBlank()) { "No English text to synthesize" }
        val started = System.nanoTime()
        val audio = synthesize(text, sid)
        check(audio.samples.isNotEmpty()) { "KittenTTS produced no audio samples" }
        check(audio.save(output.absolutePath)) { "KittenTTS could not write the WAV sample" }
        return SampleMetrics((System.nanoTime() - started) / 1_000_000L, audio.samples.size.toFloat() / audio.sampleRate, audio.sampleRate, audio.samples.size)
    }

    private fun streamSpeech(text: String, onAmplitude: (Float) -> Unit, onFirstAudio: (Long) -> Unit): String {
        require(text.isNotBlank()) { "No English text to synthesize" }
        val started = System.nanoTime()
        val chunks = text.trim().split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }
        var track: AudioTrack? = null
        try {
            chunks.forEach { chunk ->
                if (cancelled.get()) return@forEach
                val audio = synthesize(chunk, 0)
                val samples = audio.samples
                check(samples.isNotEmpty()) { "KittenTTS generated no English audio" }
                val rate = audio.sampleRate
                val output = track ?: run {
                    val minBuffer = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    check(minBuffer > 0) { "Android audio output is unavailable ($minBuffer)" }
                    AudioTrack.Builder()
                        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                        .setBufferSizeInBytes(max(minBuffer, 16384)).setTransferMode(AudioTrack.MODE_STREAM).build()
                        .also { track = it; audioTrack = it; it.play() }
                }
                var offset = 0
                while (offset < samples.size && !cancelled.get()) {
                    val count = minOf(2048, samples.size - offset)
                    val pcm = ShortArray(count) { (samples[offset + it].coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
                    val written = output.write(pcm, 0, pcm.size, AudioTrack.WRITE_BLOCKING)
                    check(written > 0 || cancelled.get()) { "AudioTrack stopped accepting English audio ($written)" }
                    if (cancelled.get()) break
                    if (offset == 0) main.post { onFirstAudio((System.nanoTime() - started) / 1_000_000L) }
                    main.post { if (!cancelled.get()) onAmplitude(pcm.fold(0.0) { acc, v -> acc + v.toDouble() * v } .let { (kotlin.math.sqrt(it / pcm.size) / 32768.0 * 3.2).toFloat().coerceIn(0f, 1f) }) }
                    offset += written
                }
            }
        } finally {
            track?.let { runCatching { it.stop() }; it.release(); if (audioTrack === it) audioTrack = null }
        }
        return if (cancelled.get()) "Kitten English speech stopped." else "Speaking with Kitten English Male · offline · sherpa-onnx."
    }

    private fun synthesize(text: String, sid: Int): com.k2fsa.sherpa.onnx.GeneratedAudio = synchronized(synthesisLock) {
        val tts = ensureEngine()
        // sherpa-onnx 2.0+ ignores Kitten dataDir; the text must be phonemized
        // and passed as codepoints, otherwise Kitten returns an empty waveform.
        val language = tts.lang().takeIf { it.isNotBlank() } ?: "en-us"
        val phonemeCodepoints = PiperPhonemizerRuntime.phonemize(text, language)
        val config = GenerationConfig().apply { this.sid = sid; speed = speechSpeed; silenceScale = 0.2f; this.phonemeCodepoints = phonemeCodepoints }
        tts.generateWithConfig("", config)
    }

    @Synchronized private fun ensureEngine(): OfflineTts {
        engine?.let { return it }
        PiperPhonemizerRuntime.ensureInitialized(app)
        val kitten = OfflineTtsKittenModelConfig().apply {
            model = "kitten-en/model.int8.onnx"
            voices = "kitten-en/voices.bin"
            tokens = "kitten-en/tokens.txt"
            // Speaker 0 is expr-voice-2-m (male). Phonemes are supplied per request.
        }
        val model = OfflineTtsModelConfig().apply { this.kitten = kitten; numThreads = 1; provider = "cpu"; debug = false }
        val config = OfflineTtsConfig().apply { this.model = model; silenceScale = 0.2f }
        return OfflineTts(app.assets, config).also { engine = it }
    }

    fun stopSpeaking() {
        cancelled.set(true)
        audioTrack?.let { runCatching { it.pause() }; runCatching { it.flush() }; runCatching { it.stop() } }
    }

    fun release() {
        stopSpeaking(); executor.shutdownNow()
        synchronized(synthesisLock) { synchronized(this) { engine?.release(); engine = null } }
    }

}
