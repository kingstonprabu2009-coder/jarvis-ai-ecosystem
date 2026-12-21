package com.kingston.jarvis.media

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Pure gain envelope for a single audio clip. */
object AudioEnvelopePlanner {
    const val MAX_FADE_MS = 5_000L

    fun boundedFadeMs(value: Long): Long = value.coerceIn(0L, MAX_FADE_MS)

    fun gainAt(timeMs: Long, durationMs: Long, fadeInMs: Long, fadeOutMs: Long): Float {
        val time = timeMs.coerceAtLeast(0L)
        val fadeIn = boundedFadeMs(fadeInMs).let { if (durationMs > 0L) minOf(it, durationMs) else it }
        val fadeOut = if (durationMs > 0L) minOf(boundedFadeMs(fadeOutMs), durationMs) else 0L
        val fadeInGain = if (fadeIn > 0L) (time.toFloat() / fadeIn.toFloat()).coerceIn(0f, 1f) else 1f
        val fadeOutGain = if (fadeOut > 0L) ((durationMs - time).toFloat() / fadeOut.toFloat()).coerceIn(0f, 1f) else 1f
        return minOf(fadeInGain, fadeOutGain)
    }
}

/** Applies the fade envelope to decoded PCM samples before AAC encoding. */
@OptIn(UnstableApi::class)
class FadeAudioProcessor(
    fadeInMs: Long,
    fadeOutMs: Long,
    private val durationMs: Long,
) : AudioProcessor {
    private val fadeIn = AudioEnvelopePlanner.boundedFadeMs(fadeInMs)
    private val fadeOut = if (durationMs > 0L) AudioEnvelopePlanner.boundedFadeMs(fadeOutMs) else 0L
    private var format: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var outputBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var inputEnded = false
    private var framesProcessed = 0L

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        format = inputAudioFormat
        framesProcessed = 0L
        inputEnded = false
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        if (!isActive()) return inputAudioFormat
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            throw IllegalArgumentException("Fade processor supports PCM 16-bit and float only; got encoding ${inputAudioFormat.encoding}.")
        }
        require(inputAudioFormat.sampleRate > 0 && inputAudioFormat.channelCount in 1..8) { "Invalid PCM audio format for fade processing." }
        format = inputAudioFormat
        return inputAudioFormat
    }

    override fun isActive(): Boolean = fadeIn > 0L || fadeOut > 0L

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val bytesPerSample = if (format.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val bytesPerFrame = bytesPerSample * format.channelCount
        check(!outputBuffer.hasRemaining()) { "Previous fade output must be drained before queuing more PCM." }
        val remaining = inputBuffer.remaining()
        require(remaining % bytesPerFrame == 0) { "PCM input is not aligned to complete audio frames." }
        val frameCount = remaining / bytesPerFrame
        val output = ByteBuffer.allocateDirect(remaining).order(inputBuffer.order())
        repeat(frameCount) { frameOffset ->
            val timeMs = ((framesProcessed + frameOffset) * 1_000L) / format.sampleRate.toLong()
            val gain = AudioEnvelopePlanner.gainAt(timeMs, durationMs, fadeIn, fadeOut)
            repeat(format.channelCount) {
                if (format.encoding == C.ENCODING_PCM_16BIT) {
                    val sample = inputBuffer.getShort().toInt()
                    output.putShort((sample * gain).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
                } else {
                    output.putFloat(inputBuffer.getFloat() * gain)
                }
            }
        }
        framesProcessed += frameCount
        output.flip()
        outputBuffer = output
    }

    override fun queueEndOfStream() { inputEnded = true }

    override fun getOutput(): ByteBuffer {
        val result = outputBuffer
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        return result
    }

    override fun isEnded(): Boolean = inputEnded && !outputBuffer.hasRemaining()

    override fun flush() {
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        framesProcessed = 0L
    }

    override fun reset() {
        flush()
        format = AudioProcessor.AudioFormat.NOT_SET
    }
}
