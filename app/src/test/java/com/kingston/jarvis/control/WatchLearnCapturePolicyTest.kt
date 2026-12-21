package com.kingston.jarvis.control

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchLearnCapturePolicyTest {
    @Test fun captureRequiresLearnModeAndPrivateModeOff() {
        assertTrue(WatchLearnCapturePolicy.canCapture(true, false))
        assertFalse(WatchLearnCapturePolicy.canCapture(false, false))
        assertFalse(WatchLearnCapturePolicy.canCapture(true, true))
        assertFalse(WatchLearnCapturePolicy.canCapture(false, true))
    }
}
