package com.kingston.jarvis.voice

import android.content.Context
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Sequentially routes Tamil/Tanglish and English runs to their licensed offline voices. */
class MultilingualSpeechTts(private val tamil: PiperRasaTamilTts, private val english: KittenEnglishTts) {
    fun setSpeechSpeed(value: Float) {
        val speed = SpeechSpeed.clamp(value)
        tamil.setSpeechSpeed(speed)
        english.setSpeechSpeed(speed)
    }

    private val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
    fun prepare(callback: (Boolean, String) -> Unit) {
        var remaining = 2
        var ready = true
        val errors = mutableListOf<String>()
        fun finish(ok: Boolean, error: String) {
            synchronized(this) {
                ready = ready && ok
                if (!ok && error.isNotBlank()) errors += error
                remaining--
                if (remaining == 0) callback(ready, errors.joinToString("; "))
            }
        }
        tamil.prepare { ok, _, error -> finish(ok, error) }
        english.prepare { ok, _, error -> finish(ok, error) }
    }

    fun speak(text: String, onAmplitude: (Float) -> Unit = {}, onFirstAudio: (Long) -> Unit = {}, callback: (String) -> Unit) {
        cancelled.set(false)
        val segments = SpeechLanguageRouter.split(text)
        if (segments.isEmpty()) { callback("No readable speech text."); return }
        var index = 0
        var firstAudio = false
        fun next() {
            if (cancelled.get()) { callback("Speech stopped."); return }
            if (index >= segments.size) { callback("Speaking with offline Tamil Rasa + English Kitten male voices."); return }
            val segment = segments[index++]
            val done: (String) -> Unit = { status ->
                if (cancelled.get()) callback("Speech stopped.")
                else if (status.contains("failed", true)) callback(status)
                else next()
            }
            if (segment.tamil) tamil.speakTamil(segment.text, onAmplitude, { latency -> if (!firstAudio) { firstAudio = true; onFirstAudio(latency) } }, done)
            else english.speakEnglish(segment.text, onAmplitude, { latency -> if (!firstAudio) { firstAudio = true; onFirstAudio(latency) } }, done)
        }
        next()
    }

    fun stopSpeaking() { cancelled.set(true); tamil.stopSpeaking(); english.stopSpeaking() }

    fun release() { stopSpeaking(); tamil.release(); english.release() }

    /** Produces one mixed WAV at 24 kHz by joining each voice's generated PCM in sentence order. */
    fun synthesizeWavBlocking(text: String, output: File): SampleMetrics {
        val started = System.nanoTime()
        val segments = SpeechLanguageRouter.split(text)
        require(segments.isNotEmpty()) { "No speech segments" }
        val pcmParts = mutableListOf<ShortArray>()
        segments.forEachIndexed { index, segment ->
            val part = File(output.parentFile, output.nameWithoutExtension + "-part-$index.wav")
            try {
                if (segment.tamil) tamil.synthesizeWavBlocking(segment.text, part) else english.synthesizeWavBlocking(segment.text, part)
                val bytes = part.readBytes()
                require(bytes.size > 44) { "Voice segment WAV was truncated" }
                val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                val rate = header.getInt(24)
                val dataBytes = header.getInt(40).coerceAtMost(bytes.size - 44)
                val source = ByteBuffer.wrap(bytes, 44, dataBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                val samples = ShortArray(source.remaining()) { source.get() }
                pcmParts += if (rate == 24000) samples else resample(samples, rate, 24000)
                if (index < segments.lastIndex) pcmParts += ShortArray(2400) // 100 ms transition silence
            } finally { part.delete() }
        }
        val total = pcmParts.sumOf { it.size }
        val pcm = ShortArray(total)
        var offset = 0
        pcmParts.forEach { it.copyInto(pcm, offset); offset += it.size }
        writeWav(output, pcm, 24000)
        return SampleMetrics((System.nanoTime() - started) / 1_000_000L, pcm.size / 24000f, 24000, pcm.size)
    }

    private fun resample(input: ShortArray, fromRate: Int, toRate: Int): ShortArray {
        if (input.isEmpty()) return input
        val size = (input.size * toRate.toDouble() / fromRate).toInt().coerceAtLeast(1)
        return ShortArray(size) { i ->
            val position = i * fromRate.toDouble() / toRate
            val left = position.toInt().coerceIn(0, input.lastIndex)
            val right = (left + 1).coerceAtMost(input.lastIndex)
            val fraction = (position - left).toFloat()
            (input[left] * (1f - fraction) + input[right] * fraction).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun writeWav(file: File, samples: ShortArray, rate: Int) {
        val dataSize = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray()); header.putInt(36 + dataSize); header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray()); header.putInt(16); header.putShort(1); header.putShort(1)
        header.putInt(rate); header.putInt(rate * 2); header.putShort(2); header.putShort(16)
        header.put("data".toByteArray()); header.putInt(dataSize)
        file.outputStream().use { out -> out.write(header.array()); val buffer = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN); samples.forEach { if (buffer.remaining() < 2) { out.write(buffer.array(), 0, buffer.position()); buffer.clear() }; buffer.putShort(it) }; if (buffer.position() > 0) out.write(buffer.array(), 0, buffer.position()) }
    }

    data class SampleMetrics(val synthesisMs: Long, val durationSeconds: Float, val sampleRate: Int, val sampleCount: Int)
}
