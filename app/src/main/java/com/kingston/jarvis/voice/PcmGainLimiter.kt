package com.kingston.jarvis.voice

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign

/** App-local TTS gain with a soft knee; never changes Android's system/media volume. */
object PcmGainLimiter {
    const val DEFAULT_GAIN = 1.9952623f // +6 dB amplitude gain
    fun apply(sample: Float, gain: Float = DEFAULT_GAIN): Float {
        val amplified = sample.coerceIn(-1f, 1f) * gain.coerceIn(0.5f, 2.5f)
        val magnitude = abs(amplified)
        val limited = if (magnitude <= 0.85f) magnitude else 0.85f + 0.15f * (1f - exp(-((magnitude - 0.85f) / 0.15f)))
        return (sign(amplified) * limited).coerceIn(-1f, 1f)
    }
}
