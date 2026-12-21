package com.kingston.jarvis.control

/** AudioManager state is a coarse OS-level postcondition, not proof of which app owns a session. */
object MediaPlaybackPostconditionPolicy {
    fun playVerified(isMusicActive: Boolean): Boolean = isMusicActive
    fun pauseVerified(wasMusicActive: Boolean, isMusicActive: Boolean): Boolean = wasMusicActive && !isMusicActive
}
