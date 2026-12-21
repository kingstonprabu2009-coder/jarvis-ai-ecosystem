package com.kingston.jarvis.media

import kotlin.math.pow

/** Keeps project color controls finite and inside the ranges supported by Media3. */
object ColorGradePolicy {
    fun normalizedExposureEv(value: Float): Float =
        if (value.isFinite()) value.coerceIn(-2f, 2f) else 0f

    fun exposureScale(valueEv: Float): Float = 2f.pow(normalizedExposureEv(valueEv))

    fun normalizedBrightness(value: Float): Float = normalizeUnit(value)
    fun normalizedContrast(value: Float): Float = normalizeUnit(value)

    private fun normalizeUnit(value: Float): Float =
        if (value.isFinite()) value.coerceIn(-1f, 1f) else 0f
}
