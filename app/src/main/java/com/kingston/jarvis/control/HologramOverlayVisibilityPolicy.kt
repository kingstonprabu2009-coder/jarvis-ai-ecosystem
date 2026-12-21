package com.kingston.jarvis.control

/** The HUD is visible only after explicit enablement, overlay permission, and a safe screen check. */
internal object HologramOverlayVisibilityPolicy {
    fun shouldShow(enabled: Boolean, overlayPermissionGranted: Boolean, sensitiveScreen: Boolean): Boolean =
        enabled && overlayPermissionGranted && !sensitiveScreen
}
