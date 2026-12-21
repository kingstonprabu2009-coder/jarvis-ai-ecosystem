package com.kingston.jarvis.media

import org.junit.Assert.*
import org.junit.Test

class EditorPreviewPolicyTest {
    @Test fun frameDurationUsesBoundedFrameRateAndThirtyFpsDefault() {
        assertEquals(33L, EditorPreviewPolicy.frameDurationMs())
        assertEquals(17L, EditorPreviewPolicy.frameDurationMs(60f))
        assertEquals(8L, EditorPreviewPolicy.frameDurationMs(120f))
        assertEquals(33L, EditorPreviewPolicy.frameDurationMs(Float.NaN))
        assertEquals(33L, EditorPreviewPolicy.frameDurationMs(0f))
    }

    @Test fun clampRejectsUnknownDurationAndBoundsPositions() {
        assertNull(EditorPreviewPolicy.clampPosition(100L, null))
        assertNull(EditorPreviewPolicy.clampPosition(100L, 0L))
        assertEquals(0L, EditorPreviewPolicy.clampPosition(-100L, 2_000L))
        assertEquals(2_000L, EditorPreviewPolicy.clampPosition(3_000L, 2_000L))
    }

    @Test fun frameStepMovesOneFrameAndNeverLeavesClip() {
        assertEquals(133L, EditorPreviewPolicy.stepPosition(100L, 1, 2_000L, 30f))
        assertEquals(67L, EditorPreviewPolicy.stepPosition(100L, -1, 2_000L, 30f))
        assertEquals(0L, EditorPreviewPolicy.stepPosition(10L, -1, 2_000L, 30f))
        assertEquals(2_000L, EditorPreviewPolicy.stepPosition(1_990L, 1, 2_000L, 30f))
        assertNull(EditorPreviewPolicy.stepPosition(100L, 2, 2_000L, 30f))
        assertNull(EditorPreviewPolicy.stepPosition(100L, 1, null, 30f))
    }

    @Test fun scrubFractionIsBoundedAndUnavailableWithoutDuration() {
        assertNull(EditorPreviewPolicy.fraction(100L, null))
        assertEquals(0f, EditorPreviewPolicy.fraction(-100L, 1_000L)!!, 0.001f)
        assertEquals(0.5f, EditorPreviewPolicy.fraction(500L, 1_000L)!!, 0.001f)
        assertEquals(1f, EditorPreviewPolicy.fraction(2_000L, 1_000L)!!, 0.001f)
    }
}
