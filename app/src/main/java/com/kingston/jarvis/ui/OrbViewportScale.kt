package com.kingston.jarvis.ui

/** Normalized clip-space scale that keeps a sphere circular in any viewport orientation. */
internal data class OrbViewportScale(val x: Float, val y: Float)

internal fun orbViewportScale(width: Int, height: Int): OrbViewportScale {
    val aspect = width.coerceAtLeast(1).toFloat() / height.coerceAtLeast(1).toFloat()
    return if (aspect >= 1f) OrbViewportScale(1f / aspect, 1f) else OrbViewportScale(1f, aspect)
}
