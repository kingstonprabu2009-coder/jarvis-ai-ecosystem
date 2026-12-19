package com.kingston.jarvis.media

import org.junit.Assert.*
import org.junit.Test

class VideoTimelineEditorTest {
    @Test fun splitAtPlayheadCreatesValidLeftAndRightSourceRanges() {
        val split = VideoTimelineEditor.splitPoint(200L, 1_800L, 900L)
        assertNotNull(split)
        assertEquals(900L, split!!.leftEndMs)
        assertEquals(900L, split.rightStartMs)
        assertEquals(700L, split.localOffsetMs)
    }

    @Test fun splitRejectsPlayheadAtOrOutsideClipBounds() {
        assertNull(VideoTimelineEditor.splitPoint(200L, 1_800L, 200L))
        assertNull(VideoTimelineEditor.splitPoint(200L, 1_800L, 1_800L))
        assertNull(VideoTimelineEditor.splitPoint(200L, 1_800L, 2_000L))
    }

    @Test fun reorderMovesClipAndPreservesOtherClipOrder() {
        assertEquals(listOf(1, 2, 0), VideoTimelineEditor.reorderIndices(3, 0, 2))
        assertEquals(listOf(2, 0, 1), VideoTimelineEditor.reorderIndices(3, 2, 0))
        assertNull(VideoTimelineEditor.reorderIndices(3, 3, 0))
    }


    @Test fun splitAtPlayheadSplitsMotionGraphicTimingWithoutDuplicatingTheWholeLayer() {
        val graphic = MotionGraphicsTemplateLibrary.create("feature_callout", "DETAIL", startMs = 400L, durationMs = 1_000L)
        val (leftLayers, rightLayers) = MotionGraphicTimelineSplit.split(listOf(graphic), 900L)
        val left = leftLayers.single()
        val right = rightLayers.single()
        assertEquals(400L, left.startMs)
        assertEquals(900L, left.endMs)
        assertEquals(0L, right.startMs)
        assertEquals(500L, right.endMs)
    }

    @Test fun projectUndoHistoryRestoresPreviousSnapshotAndKeepsRemainingHistory() {
        val original = VideoEditProject(title = "original")
        val changed = original.copy(title = "changed")
        val nextHistory = VideoEditUndoHistory.record(emptyList(), original, changed)
        assertEquals(listOf(original), nextHistory)
        val undo = VideoEditUndoHistory.undo(nextHistory)
        assertNotNull(undo)
        assertEquals(original, undo!!.project)
        assertTrue(undo.remainingHistory.isEmpty())
    }

    @Test fun projectUndoHistoryIsBoundedAndIgnoresNoOpChanges() {
        var history = emptyList<VideoEditProject>()
        var current = VideoEditProject()
        repeat(25) { index ->
            val next = current.copy(title = "v$index")
            history = VideoEditUndoHistory.record(history, current, next)
            current = next
        }
        assertEquals(20, history.size)
        assertEquals(history, VideoEditUndoHistory.record(history, current, current))
    }
}
