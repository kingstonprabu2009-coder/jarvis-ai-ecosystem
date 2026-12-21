package com.kingston.jarvis.media

import org.junit.Assert.*
import org.junit.Test

class FrameQualityAnalyzerTest {
    private fun frame(time:Long,sharpness:Float,hash:Long?=null,motion:Float=0.01f,average:Float=0.5f):VideoFrameSignature =
        VideoFrameSignature(time,FloatArray(16){1f/16f},FloatArray(12){0.5f},average,motion,sharpnessScore=sharpness,perceptualHash=hash)

    @Test fun laplacianVarianceRejectsInvalidDimensionsAndFlatFrames(){
        assertNull(FrameQualityAnalyzer.laplacianVariance(byteArrayOf(1,2),1,2))
        assertEquals(0f,FrameQualityAnalyzer.laplacianVariance(ByteArray(16*16){127},16,16)!!,0.00001f)
    }

    @Test fun laplacianVarianceScoresHighFrequencyEdgesAboveFlatFrames(){
        val checker=ByteArray(32*24){index->val x=index%32;val y=index/32;if((x+y)%2==0)0.toByte() else 255.toByte()}
        val flat=ByteArray(32*24){127}
        assertTrue(FrameQualityAnalyzer.laplacianVariance(checker,32,24)!!>FrameQualityAnalyzer.laplacianVariance(flat,32,24)!!)
    }

    @Test fun differenceHashIsStableAndHammingDistanceIsBounded(){
        val first=ByteArray(16*16){index->if(index%16<8)0.toByte() else 255.toByte()}
        val same=first.copyOf()
        val inverted=ByteArray(first.size){index->(255-(first[index].toInt() and 255)).toByte()}
        val a=FrameQualityAnalyzer.differenceHash(first,16,16)!!
        val b=FrameQualityAnalyzer.differenceHash(same,16,16)!!
        val c=FrameQualityAnalyzer.differenceHash(inverted,16,16)!!
        assertEquals(a,b)
        assertTrue(FrameQualityAnalyzer.hammingDistance(a,c) in 1..64)
    }

    @Test fun isolatedSoftFrameBecomesBlurRiskCandidate(){
        val flags=FrameQualityAnalyzer.analyze(listOf(frame(0L,0.10f),frame(100L,0.01f),frame(200L,0.11f)),300L,100L)
        assertEquals(1,flags.size)
        assertEquals("BLUR_RISK",flags.single().kind)
        assertEquals(100L,flags.single().startMs)
        assertTrue(flags.single().confidence in 0f..1f)
    }

    @Test fun repeatedAdjacentFramesAreGroupedAsReviewCandidateOnly(){
        val flags=FrameQualityAnalyzer.analyze(listOf(frame(0L,0.08f,7L,0f),frame(100L,0.08f,7L,0f),frame(200L,0.08f,7L,0f)),300L,100L)
        assertEquals(1,flags.size)
        assertEquals("REPEATED_FRAME_CANDIDATE",flags.single().kind)
        assertEquals(0L,flags.single().startMs)
        assertEquals(300L,flags.single().endMs)
    }

    @Test fun lowTextureUniformFramesDoNotBecomeBlurOrDuplicateClaims(){
        val flags=FrameQualityAnalyzer.analyze(listOf(frame(0L,0f),frame(100L,0f),frame(200L,0f)),300L,100L)
        assertTrue(flags.isEmpty())
    }

    @Test fun sourceProfileSerializesQualityFlags(){
        val profile=VideoStyleProfile(300L,100L,emptyList(),emptyList(),VideoAudioBeatMap(null,emptyList(),0f),emptyList(),emptyList(),emptyList(),100L,listOf(VideoQualityFlag("BLUR_RISK",100L,200L,0.1f,0.7f)))
        val json=profile.toJson()
        assertTrue(json.contains("\"version\": 3"))
        assertTrue(json.contains("REPEATED_FRAME_CANDIDATE") || json.contains("BLUR_RISK"))
    }
}
