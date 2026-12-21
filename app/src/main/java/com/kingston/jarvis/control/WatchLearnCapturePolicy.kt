package com.kingston.jarvis.control

/** Prevents background learning capture while Private Mode is active. */
object WatchLearnCapturePolicy {
    fun canCapture(learnModeActive: Boolean, privateMode: Boolean): Boolean = learnModeActive && !privateMode
}
