package com.kingston.jarvis.voice

/** Shared safe range for the user-facing on-device Tamil and English speech-rate control. */
object SpeechSpeed {
    const val MIN = 0.75f
    const val MAX = 1.25f
    const val DEFAULT = 1.0f

    fun clamp(value: Float): Float = value.coerceIn(MIN, MAX)
}
