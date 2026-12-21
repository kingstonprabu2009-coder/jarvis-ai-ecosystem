package com.kingston.jarvis.media

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

data class AudioLevelMetrics(val sampleCount:Long,val peak:Float,val rms:Float)

class AudioLevelAccumulator {
    private var peak=0f
    private var sumSquares=0.0
    private var sampleCount=0L

    @Synchronized fun add(chunkPeak:Float,chunkSumSquares:Double,chunkSampleCount:Long){
        if(chunkSampleCount<=0L)return
        if(chunkPeak.isFinite()&&chunkPeak>peak)peak=chunkPeak
        if(chunkSumSquares.isFinite()&&chunkSumSquares>=0.0)sumSquares+=chunkSumSquares
        sampleCount+=chunkSampleCount
    }

    @Synchronized fun snapshot():AudioLevelMetrics=AudioLevelMetrics(sampleCount,peak,if(sampleCount>0L)sqrt(sumSquares/sampleCount.toDouble()).toFloat()else 0f)
    @Synchronized fun reset(){peak=0f;sumSquares=0.0;sampleCount=0L}
}

object AudioLevelMath {
    const val SILENCE_FLOOR_DBFS=-120f
    const val NEAR_CLIP_THRESHOLD=0.99f

    fun dbfs(value:Float):Float{
        if(!value.isFinite()||value<=0f)return SILENCE_FLOOR_DBFS
        return (20.0*log10(value.toDouble())).toFloat().coerceAtLeast(SILENCE_FLOOR_DBFS)
    }

    fun aggregate(values:List<AudioLevelMetrics>):AudioLevelMetrics?{
        val usable=values.filter{it.sampleCount>0L&&it.peak.isFinite()&&it.rms.isFinite()}
        if(usable.isEmpty())return null
        val count=usable.sumOf{it.sampleCount}
        val peak=usable.maxOf{it.peak.coerceAtLeast(0f)}
        val squareSum=usable.sumOf{metric->val rms=metric.rms.coerceAtLeast(0f).toDouble();rms*rms*metric.sampleCount}
        return AudioLevelMetrics(count,peak,sqrt(squareSum/count.toDouble()).toFloat())
    }
}

object AudioLevelReport {
    fun summary(entries:List<Pair<String,AudioLevelMetrics>>):String?{
        val grouped=entries.groupBy({it.first},{it.second})
        val rendered=grouped.entries.mapNotNull{(name,values)->
            val metrics=AudioLevelMath.aggregate(values)?:return@mapNotNull null
            val peakDb=AudioLevelMath.dbfs(metrics.peak)
            val rmsDb=AudioLevelMath.dbfs(metrics.rms)
            val warning=if(metrics.peak>=AudioLevelMath.NEAR_CLIP_THRESHOLD)" · near clipping" else ""
            "$name peak ${"%.1f".format(Locale.US,peakDb)} dBFS / RMS ${"%.1f".format(Locale.US,rmsDb)} dBFS$warning"
        }
        if(rendered.isEmpty())return null
        val shown=rendered.take(4)
        return (shown+if(rendered.size>4)listOf("+${rendered.size-4} more track(s)")else emptyList()).joinToString("; ")
    }
}

/** PCM pass-through that copies samples unchanged while measuring after preceding gain/fade processors. */
@OptIn(UnstableApi::class)
class AudioLevelMeterProcessor(private val accumulator:AudioLevelAccumulator=AudioLevelAccumulator()):AudioProcessor{
    private var format:AudioProcessor.AudioFormat=AudioProcessor.AudioFormat.NOT_SET
    private var outputBuffer:ByteBuffer=AudioProcessor.EMPTY_BUFFER
    private var reusableOutput:ByteBuffer?=null
    private var inputEnded=false

    @Synchronized override fun configure(inputAudioFormat:AudioProcessor.AudioFormat):AudioProcessor.AudioFormat{
        require(inputAudioFormat.encoding==C.ENCODING_PCM_16BIT||inputAudioFormat.encoding==C.ENCODING_PCM_FLOAT){"Audio level meter supports PCM 16-bit and float only."}
        require(inputAudioFormat.sampleRate>0&&inputAudioFormat.channelCount in 1..8){"Invalid PCM format for audio level meter."}
        format=inputAudioFormat
        outputBuffer=AudioProcessor.EMPTY_BUFFER
        reusableOutput=null
        inputEnded=false
        return inputAudioFormat
    }

    override fun isActive():Boolean=true

    @Synchronized override fun queueInput(inputBuffer:ByteBuffer){
        if(!inputBuffer.hasRemaining())return
        check(format!=AudioProcessor.AudioFormat.NOT_SET){"Audio meter must be configured before input."}
        check(!outputBuffer.hasRemaining()){ "Previous meter output must be drained before queuing more PCM." }
        val bytesPerSample=if(format.encoding==C.ENCODING_PCM_FLOAT)4 else 2
        val bytesPerFrame=bytesPerSample*format.channelCount
        require(inputBuffer.remaining()%bytesPerFrame==0){"PCM input is not aligned to complete audio frames."}
        val byteCount=inputBuffer.remaining()
        val output=reusableOutput?.takeIf{it.capacity()>=byteCount&&!it.hasRemaining()}?.also{it.clear();it.limit(byteCount);it.order(inputBuffer.order())}?:ByteBuffer.allocateDirect(byteCount).order(inputBuffer.order())
        reusableOutput=null
        val reader=inputBuffer.asReadOnlyBuffer().order(inputBuffer.order())
        var chunkPeak=0f;var chunkSumSquares=0.0;var chunkSampleCount=0L
        while(reader.hasRemaining()){
            val sample=if(format.encoding==C.ENCODING_PCM_16BIT)reader.getShort().toFloat()/32768f else reader.getFloat()
            if(sample.isFinite()){
                val magnitude=abs(sample)
                if(magnitude>chunkPeak)chunkPeak=magnitude
                chunkSumSquares+=sample.toDouble()*sample.toDouble()
                chunkSampleCount++
            }
        }
        accumulator.add(chunkPeak,chunkSumSquares,chunkSampleCount)
        output.put(inputBuffer)
        output.flip()
        outputBuffer=output
    }

    fun snapshot():AudioLevelMetrics=accumulator.snapshot()
    @Synchronized override fun queueEndOfStream(){inputEnded=true}
    @Synchronized override fun getOutput():ByteBuffer{val result=outputBuffer;outputBuffer=AudioProcessor.EMPTY_BUFFER;if(result.hasRemaining())reusableOutput=result;return result}
    @Synchronized override fun isEnded():Boolean=inputEnded&&!outputBuffer.hasRemaining()
    @Synchronized override fun flush(){outputBuffer=AudioProcessor.EMPTY_BUFFER;reusableOutput=null;inputEnded=false}
    @Synchronized override fun reset(){flush();format=AudioProcessor.AudioFormat.NOT_SET}
}
