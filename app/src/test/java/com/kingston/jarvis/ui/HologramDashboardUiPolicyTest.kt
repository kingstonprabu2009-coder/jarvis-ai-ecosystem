package com.kingston.jarvis.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HologramDashboardUiPolicyTest {
    @Test fun startRequiresOverlayAndAccessibilityAndStoppedHud() {
        assertTrue(HologramDashboardUiPolicy.canStart(true, true, false))
        assertFalse(HologramDashboardUiPolicy.canStart(false, true, false))
        assertFalse(HologramDashboardUiPolicy.canStart(true, false, false))
        assertFalse(HologramDashboardUiPolicy.canStart(true, true, true))
    }

    @Test fun stopIsEnabledOnlyWhenHudIsRunning() {
        assertTrue(HologramDashboardUiPolicy.canStop(true))
        assertFalse(HologramDashboardUiPolicy.canStop(false))
    }

    @Test fun overlayPermissionHasHighestReadinessPriority() {
        assertEquals("Overlay permission required.", HologramDashboardUiPolicy.readinessDescription(false, false, false))
    }

    @Test fun accessibilitySafetyMonitorIsRequiredBeforeStart() {
        assertEquals("Enable the JARVIS accessibility safety monitor before starting the HUD.", HologramDashboardUiPolicy.readinessDescription(true, false, false))
    }

    @Test fun runningHudHasExplicitStatus() {
        assertEquals("Hologram HUD running.", HologramDashboardUiPolicy.readinessDescription(true, true, true))
    }

    @Test fun readyStateDoesNotClaimHudIsAlreadyRunning() {
        assertEquals("Ready to start the hologram HUD.", HologramDashboardUiPolicy.readinessDescription(true, true, false))
    }
}
