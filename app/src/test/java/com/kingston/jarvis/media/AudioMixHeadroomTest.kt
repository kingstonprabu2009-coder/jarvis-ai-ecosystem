package com.kingston.jarvis.media

import org.junit.Assert.*
import org.junit.Test

class AudioMixHeadroomTest {
    @Test fun parallelTrackPeaksAreBoundedToUnity() {
        val gains = AudioTrackPlanner.safeMixGainsFromLevels(listOf(1f, 1f))
        assertEquals(1f, gains.sum(), .0001f)
        assertEquals(.5f, gains[0], .0001f)
    }
    @Test fun invalidGainIsClampedAndQuietMixIsUnchanged() {
        val gains = AudioTrackPlanner.safeMixGainsFromLevels(listOf(Float.NaN, .2f))
        assertEquals(1f, gains.sum(), .0001f)
        assertEquals(.8333333f, gains[0], .0001f)
    }
}
