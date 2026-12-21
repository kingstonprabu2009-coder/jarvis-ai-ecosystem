package com.kingston.jarvis.media

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

@OptIn(UnstableApi::class)
class AudioLevelMeterProcessorTest {
    @Test fun pcm16PassThroughIsUnchangedAndMetricsAreMeasured(){
        val meter=AudioLevelMeterProcessor()
        val format=AudioProcessor.AudioFormat(48_000,2,C.ENCODING_PCM_16BIT)
        assertEquals(format,meter.configure(format))
        val input=ByteBuffer.allocateDirect(8).order(ByteOrder.LITTLE_ENDIAN)
        input.putShort(0);input.putShort(16_384);input.putShort((-16_384).toShort());input.putShort(32_767);input.flip()
        val expected=input.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
        meter.queueInput(input)
        assertFalse(input.hasRemaining())
        val output=meter.getOutput().order(ByteOrder.LITTLE_ENDIAN)
        while(expected.hasRemaining())assertEquals(expected.short.toInt(),output.short.toInt())
        val metrics=meter.snapshot()
        assertEquals(4L,metrics.sampleCount)
        assertEquals(32_767f/32_768f,metrics.peak,0.0001f)
        assertEquals(sqrt((0.25+0.25+(32_767.0/32_768.0)*(32_767.0/32_768.0))/4.0).toFloat(),metrics.rms,0.0001f)
    }

    @Test fun floatPcmPassThroughAndResetKeepFinalMetricsAvailable(){
        val meter=AudioLevelMeterProcessor()
        meter.configure(AudioProcessor.AudioFormat(10,1,C.ENCODING_PCM_FLOAT))
        val input=ByteBuffer.allocateDirect(12).order(ByteOrder.LITTLE_ENDIAN)
        input.putFloat(0.25f);input.putFloat(-0.5f);input.putFloat(0.75f);input.flip()
        val expected=input.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
        meter.queueInput(input)
        val output=meter.getOutput().order(ByteOrder.LITTLE_ENDIAN)
        while(expected.hasRemaining())assertEquals(expected.float,output.float,0f)
        meter.reset()
        val metrics=meter.snapshot()
        assertEquals(3L,metrics.sampleCount)
        assertEquals(0.75f,metrics.peak,0.0001f)
        assertEquals(sqrt((0.25*0.25+0.5*0.5+0.75*0.75)/3.0).toFloat(),metrics.rms,0.0001f)
    }

    @Test fun rejectsUnsupportedFormatsAndMisalignedSamples(){
        val meter=AudioLevelMeterProcessor()
        assertThrows(IllegalArgumentException::class.java){meter.configure(AudioProcessor.AudioFormat(10,1,C.ENCODING_INVALID))}
        assertThrows(IllegalArgumentException::class.java){meter.configure(AudioProcessor.AudioFormat(10,9,C.ENCODING_PCM_16BIT))}
        meter.configure(AudioProcessor.AudioFormat(10,1,C.ENCODING_PCM_16BIT))
        assertThrows(IllegalArgumentException::class.java){meter.queueInput(ByteBuffer.allocateDirect(3))}
    }

    @Test fun endOfStreamWaitsUntilMeterOutputIsDrained(){
        val meter=AudioLevelMeterProcessor()
        meter.configure(AudioProcessor.AudioFormat(10,1,C.ENCODING_PCM_16BIT))
        val input=ByteBuffer.allocateDirect(2).order(ByteOrder.LITTLE_ENDIAN)
        input.putShort(1);input.flip()
        meter.queueInput(input)
        meter.queueEndOfStream()
        assertFalse(meter.isEnded())
        meter.getOutput()
        assertTrue(meter.isEnded())
    }

    @Test fun pendingOutputIsNotOverwrittenByTheNextChunk(){
        val meter=AudioLevelMeterProcessor()
        meter.configure(AudioProcessor.AudioFormat(10,1,C.ENCODING_PCM_16BIT))
        val first=ByteBuffer.allocateDirect(2).order(ByteOrder.LITTLE_ENDIAN);first.putShort(1111);first.flip()
        meter.queueInput(first)
        val firstOutput=meter.getOutput().order(ByteOrder.LITTLE_ENDIAN)
        val second=ByteBuffer.allocateDirect(2).order(ByteOrder.LITTLE_ENDIAN);second.putShort(2222);second.flip()
        meter.queueInput(second)
        val secondOutput=meter.getOutput().order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(1111,firstOutput.short.toInt())
        assertEquals(2222,secondOutput.short.toInt())
    }
}

class AudioLevelMathTest {
    @Test fun aggregateUsesMaximumPeakAndSampleWeightedRms(){
        val result=AudioLevelMath.aggregate(listOf(AudioLevelMetrics(2,0.5f,0.5f),AudioLevelMetrics(2,1f,1f)))!!
        assertEquals(4L,result.sampleCount)
        assertEquals(1f,result.peak,0f)
        assertEquals(sqrt(0.625).toFloat(),result.rms,0.0001f)
    }

    @Test fun silenceHasFiniteDbfsAndEmptyMetricsStayUnavailable(){
        assertEquals(AudioLevelMath.SILENCE_FLOOR_DBFS,AudioLevelMath.dbfs(0f),0f)
        assertEquals(AudioLevelMath.SILENCE_FLOOR_DBFS,AudioLevelMath.dbfs(Float.NaN),0f)
        assertNull(AudioLevelMath.aggregate(emptyList()))
        assertNull(AudioLevelMath.aggregate(listOf(AudioLevelMetrics(0,0f,0f))))
    }

    @Test fun reportLabelsSamplePeakAndWarnsNearClipping(){
        val report=AudioLevelReport.summary(listOf("Music" to AudioLevelMetrics(100,0.995f,0.2f)))!!
        assertFalse(report.contains("LUFS"))
        assertFalse(report.contains("true peak"))
        assertTrue(report.contains("peak"))
        assertTrue(report.contains("RMS"))
        assertTrue(report.contains("dBFS"))
        assertTrue(report.contains("near clipping"))
    }
}
