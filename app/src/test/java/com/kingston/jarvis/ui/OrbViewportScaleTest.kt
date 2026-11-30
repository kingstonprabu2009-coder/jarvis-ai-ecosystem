package com.kingston.jarvis.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class OrbViewportScaleTest {
    @Test fun portraitViewportKeepsOrbRoundAndInsideBounds() {
        val scale = orbViewportScale(393, 851)
        assertEquals(1f, scale.x, 0.0001f)
        assertEquals(393f / 851f, scale.y, 0.0001f)
    }
    @Test fun landscapeViewportKeepsOrbRoundAndInsideBounds() {
        val scale = orbViewportScale(851, 393)
        assertEquals(393f / 851f, scale.x, 0.0001f)
        assertEquals(1f, scale.y, 0.0001f)
    }
    @Test fun squareViewportNeedsNoAspectCorrection() {
        val scale = orbViewportScale(400, 400)
        assertEquals(1f, scale.x, 0.0001f)
        assertEquals(1f, scale.y, 0.0001f)
    }
}
