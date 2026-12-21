package com.kingston.jarvis.control

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HologramOverlayVisibilityPolicyTest {
    @Test
    fun hudRequiresExplicitEnablement() {
        assertFalse(HologramOverlayVisibilityPolicy.shouldShow(false, true, false))
    }

    @Test
    fun hudRequiresOverlayPermission() {
        assertFalse(HologramOverlayVisibilityPolicy.shouldShow(true, false, false))
    }

    @Test
    fun hudHidesOnSensitiveScreens() {
        assertFalse(HologramOverlayVisibilityPolicy.shouldShow(true, true, true))
    }

    @Test
    fun hudShowsOnlyWhenAllGuardsAllowIt() {
        assertTrue(HologramOverlayVisibilityPolicy.shouldShow(true, true, false))
    }
}
