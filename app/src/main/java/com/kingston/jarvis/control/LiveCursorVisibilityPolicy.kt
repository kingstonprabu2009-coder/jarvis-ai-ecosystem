package com.kingston.jarvis.control

/** Pure guards for the persistent Live cursor and transient action-target feedback. */
internal object LiveCursorVisibilityPolicy {
    fun shouldKeepVisible(liveSessionActive: Boolean, cursorEnabled: Boolean, safeWindow: Boolean): Boolean =
        liveSessionActive && cursorEnabled && safeWindow

    fun canShowActionTarget(
        cursorEnabled: Boolean,
        safeWindow: Boolean,
        x: Int,
        y: Int,
        screenWidth: Int,
        screenHeight: Int
    ): Boolean = cursorEnabled && safeWindow && screenWidth > 0 && screenHeight > 0 &&
        x in 0..screenWidth && y in 0..screenHeight
}
