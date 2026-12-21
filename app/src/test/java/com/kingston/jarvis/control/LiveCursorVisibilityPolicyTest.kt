package com.kingston.jarvis.control

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveCursorVisibilityPolicyTest {
    @Test
    fun persistentCursorRequiresLiveSessionCursorSettingAndSafeWindow() {
        assertTrue(LiveCursorVisibilityPolicy.shouldKeepVisible(true, true, true))
        assertFalse(LiveCursorVisibilityPolicy.shouldKeepVisible(false, true, true))
        assertFalse(LiveCursorVisibilityPolicy.shouldKeepVisible(true, false, true))
        assertFalse(LiveCursorVisibilityPolicy.shouldKeepVisible(true, true, false))
    }

    @Test
    fun actionTargetRequiresEnabledCursorAndSafeWindow() {
        assertTrue(LiveCursorVisibilityPolicy.canShowActionTarget(true, true, 200, 300, 1080, 2400))
        assertFalse(LiveCursorVisibilityPolicy.canShowActionTarget(false, true, 200, 300, 1080, 2400))
        assertFalse(LiveCursorVisibilityPolicy.canShowActionTarget(true, false, 200, 300, 1080, 2400))
    }

    @Test
    fun actionTargetMustBeWithinUsableScreenBounds() {
        assertFalse(LiveCursorVisibilityPolicy.canShowActionTarget(true, true, -1, 300, 1080, 2400))
        assertFalse(LiveCursorVisibilityPolicy.canShowActionTarget(true, true, 200, -1, 1080, 2400))
        assertFalse(LiveCursorVisibilityPolicy.canShowActionTarget(true, true, 1081, 300, 1080, 2400))
        assertFalse(LiveCursorVisibilityPolicy.canShowActionTarget(true, true, 200, 2401, 1080, 2400))
        assertFalse(LiveCursorVisibilityPolicy.canShowActionTarget(true, true, 0, 0, 0, 2400))
    }
}
