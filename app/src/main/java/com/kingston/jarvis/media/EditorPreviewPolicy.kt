package com.kingston.jarvis.media

import kotlin.math.roundToLong

/** Pure seek/frame-step bounds shared by the editor preview and JVM tests. */
object EditorPreviewPolicy {
    fun frameDurationMs(frameRate: Float = 30f): Long {
        val safeRate = frameRate.takeIf { it.isFinite() && it in 1f..120f } ?: 30f
        return (1_000f / safeRate).roundToLong().coerceIn(1L, 1_000L)
    }

    fun clampPosition(positionMs: Long, durationMs: Long?): Long? {
        val duration = durationMs?.takeIf { it > 0L } ?: return null
        return positionMs.coerceIn(0L, duration)
    }

    fun stepPosition(positionMs: Long, direction: Int, durationMs: Long?, frameRate: Float = 30f): Long? {
        val duration = durationMs?.takeIf { it > 0L } ?: return null
        val current = positionMs.coerceIn(0L, duration)
        if (direction == 0) return current
        if (direction !in -1..1) return null
        val step = frameDurationMs(frameRate)
        return if (direction < 0) {
            (current - step).coerceAtLeast(0L)
        } else {
            if (step >= duration - current) duration else current + step
        }
    }

    fun fraction(positionMs: Long, durationMs: Long?): Float? {
        val duration = durationMs?.takeIf { it > 0L } ?: return null
        return positionMs.coerceIn(0L, duration).toFloat() / duration.toFloat()
    }
}
