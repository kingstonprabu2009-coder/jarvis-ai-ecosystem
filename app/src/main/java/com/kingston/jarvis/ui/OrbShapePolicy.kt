package com.kingston.jarvis.ui

/** The JARVIS orb is sphere-only; legacy shape requests cannot morph it into a cube or polygon. */
object OrbShapePolicy {
    const val SPHERE_INDEX = 0
    const val SPHERE_PHASE = 0f
    fun normalizeIndex(requested: Int): Int = SPHERE_INDEX
}
