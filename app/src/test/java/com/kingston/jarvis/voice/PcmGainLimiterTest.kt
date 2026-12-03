package com.kingston.jarvis.voice

import org.junit.Assert.*
import org.junit.Test

class PcmGainLimiterTest {
    @Test fun defaultGainRaisesQuietSpeechByApproximatelySixDecibels() {
        val output = PcmGainLimiter.apply(0.1f)
        assertTrue(output > 0.19f && output < 0.21f)
    }

    @Test fun softLimiterNeverClipsEvenAtFullScale() {
        listOf(-2f, -1f, -0.9f, 0f, 0.9f, 1f, 2f).forEach { sample ->
            val output = PcmGainLimiter.apply(sample, 2.5f)
            assertTrue("output clipped: $output", output in -1f..1f)
        }
        assertTrue(PcmGainLimiter.apply(1f, 2.5f) < 1f)
        assertTrue(PcmGainLimiter.apply(-1f, 2.5f) > -1f)
    }
}
