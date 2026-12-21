package com.kingston.jarvis.media

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioEnvelopePlannerTest {
    @Test
    fun fadeInAndFadeOutHaveLinearGainEnvelopes() {
        assertEquals(0f, AudioEnvelopePlanner.gainAt(0L, 1_000L, 200L, 200L), 0.001f)
        assertEquals(0.5f, AudioEnvelopePlanner.gainAt(100L, 1_000L, 200L, 200L), 0.001f)
        assertEquals(1f, AudioEnvelopePlanner.gainAt(200L, 1_000L, 200L, 200L), 0.001f)
        assertEquals(1f, AudioEnvelopePlanner.gainAt(500L, 1_000L, 200L, 200L), 0.001f)
        assertEquals(0.5f, AudioEnvelopePlanner.gainAt(900L, 1_000L, 200L, 200L), 0.001f)
        assertEquals(0f, AudioEnvelopePlanner.gainAt(1_000L, 1_000L, 200L, 200L), 0.001f)
    }

    @Test
    fun fadeValuesAreBoundedAndUnknownDurationSkipsFadeOut() {
        assertEquals(0L, AudioEnvelopePlanner.boundedFadeMs(-20L))
        assertEquals(5_000L, AudioEnvelopePlanner.boundedFadeMs(10_000L))
        assertEquals(1f, AudioEnvelopePlanner.gainAt(500L, 0L, 0L, 2_000L), 0.001f)
    }

    @Test
    fun overlappingFadesUseTheLowerEnvelope() {
        assertEquals(0.625f, AudioEnvelopePlanner.gainAt(500L, 1_000L, 800L, 800L), 0.001f)
    }
}

@OptIn(UnstableApi::class)
class FadeAudioProcessorTest {
    @Test
    fun appliesFrameAccurateFadeToStereoPcm16() {
        val processor = FadeAudioProcessor(fadeInMs = 100L, fadeOutMs = 0L, durationMs = 1_000L)
        val format = AudioProcessor.AudioFormat(20, 2, C.ENCODING_PCM_16BIT)
        assertEquals(format, processor.configure(format))
        val input = ByteBuffer.allocateDirect(12).order(ByteOrder.LITTLE_ENDIAN)
        repeat(2) { input.putShort(10_000) }
        repeat(2) { input.putShort(10_000) }
        repeat(2) { input.putShort(10_000) }
        input.flip()
        processor.queueInput(input)
        val output = processor.output.order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0, output.short.toInt())
        assertEquals(0, output.short.toInt())
        assertEquals(5_000, output.short.toInt())
        assertEquals(5_000, output.short.toInt())
        assertEquals(10_000, output.short.toInt())
        assertEquals(10_000, output.short.toInt())
    }

    @Test
    fun supportsFloatPcmAndFlushRestartsTheFadeClock() {
        val processor = FadeAudioProcessor(fadeInMs = 200L, fadeOutMs = 0L, durationMs = 1_000L)
        val format = AudioProcessor.AudioFormat(10, 1, C.ENCODING_PCM_FLOAT)
        processor.configure(format)
        fun queueThreeFrames(): List<Float> {
            val input = ByteBuffer.allocateDirect(12).order(ByteOrder.LITTLE_ENDIAN)
            repeat(3) { input.putFloat(1f) }
            input.flip()
            processor.queueInput(input)
            val output = processor.output.order(ByteOrder.LITTLE_ENDIAN)
            return listOf(output.float, output.float, output.float)
        }
        val first = queueThreeFrames()
        assertEquals(0f, first[0], 0.0001f)
        assertEquals(0.5f, first[1], 0.0001f)
        assertEquals(1f, first[2], 0.0001f)
        processor.flush()
        val afterFlush = queueThreeFrames()
        assertEquals(0f, afterFlush[0], 0.0001f)
    }

    @Test
    fun rejectsUnsupportedPcmAndMisalignedFrames() {
        val unsupported = FadeAudioProcessor(100L, 0L, 1_000L)
        assertThrows(IllegalArgumentException::class.java) {
            unsupported.configure(AudioProcessor.AudioFormat(10, 1, C.ENCODING_INVALID))
        }
        val processor = FadeAudioProcessor(100L, 0L, 1_000L)
        processor.configure(AudioProcessor.AudioFormat(10, 1, C.ENCODING_PCM_16BIT))
        assertThrows(IllegalArgumentException::class.java) {
            processor.queueInput(ByteBuffer.allocateDirect(3))
        }
    }
}
