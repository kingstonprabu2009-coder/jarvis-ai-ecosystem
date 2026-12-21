package com.kingston.jarvis.media

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioTrackMixPlannerTest {
    @Test fun gainIsClampedToSupportedRange() {
        assertEquals(0f, AudioTrackPlanner.normalizedGain(-0.5f), 0f)
        assertEquals(1f, AudioTrackPlanner.normalizedGain(1f), 0f)
        assertEquals(1f, AudioTrackPlanner.normalizedGain(3f), 0f)
    }

    @Test fun invalidGainFallsBackToUnity() {
        assertEquals(1f, AudioTrackPlanner.normalizedGain(Float.NaN), 0f)
        assertEquals(1f, AudioTrackPlanner.normalizedGain(Float.POSITIVE_INFINITY), 0f)
    }

    @Test fun legacyTrackDefaultsToUnityGain() {
        val track = AudioTrack("Legacy", emptyList())
        assertEquals(1f, AudioTrackPlanner.normalizedGain(track.gain), 0f)
    }
}
