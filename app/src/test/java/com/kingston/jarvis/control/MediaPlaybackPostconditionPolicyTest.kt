package com.kingston.jarvis.control

import org.junit.Assert.*
import org.junit.Test

class MediaPlaybackPostconditionPolicyTest {
    @Test fun playRequiresActiveAudio() {
        assertTrue(MediaPlaybackPostconditionPolicy.playVerified(true))
        assertFalse(MediaPlaybackPostconditionPolicy.playVerified(false))
    }
    @Test fun pauseRequiresObservedPlayingToPausedTransition() {
        assertTrue(MediaPlaybackPostconditionPolicy.pauseVerified(true, false))
        assertFalse(MediaPlaybackPostconditionPolicy.pauseVerified(false, false))
        assertFalse(MediaPlaybackPostconditionPolicy.pauseVerified(true, true))
    }
}
