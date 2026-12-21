package com.kingston.jarvis.ui

/** Pure readiness rules shared by the hologram dashboard and its regression tests. */
internal object HologramDashboardUiPolicy {
    fun canStart(overlayGranted: Boolean, accessibilityReady: Boolean, hudRunning: Boolean): Boolean =
        overlayGranted && accessibilityReady && !hudRunning

    fun canStop(hudRunning: Boolean): Boolean = hudRunning

    fun readinessDescription(overlayGranted: Boolean, accessibilityReady: Boolean, hudRunning: Boolean): String = when {
        !overlayGranted -> "Overlay permission required."
        !accessibilityReady -> "Enable the JARVIS accessibility safety monitor before starting the HUD."
        hudRunning -> "Hologram HUD running."
        else -> "Ready to start the hologram HUD."
    }
}
