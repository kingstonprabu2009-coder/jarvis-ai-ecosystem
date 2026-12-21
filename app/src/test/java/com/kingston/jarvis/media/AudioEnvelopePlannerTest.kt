package com.kingston.jarvis.media

import org.junit.Assert.assertEquals
import org.junit.Test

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
