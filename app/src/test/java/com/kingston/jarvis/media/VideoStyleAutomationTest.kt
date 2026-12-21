package com.kingston.jarvis.media

import org.junit.Assert.*
import org.junit.Test
import android.net.Uri
import org.mockito.Mockito.mock

class VideoStyleAutomationTest {
    private fun signature(time: Long, bright: Boolean, motion: Float = 0.01f, box: NormalizedTextBox? = null): VideoFrameSignature {
        val histogram = FloatArray(16).also { it[if (bright) 15 else 0] = 1f }
        val spatial = FloatArray(12) { if (bright) 1f else 0f }
        return VideoFrameSignature(time, histogram, spatial, if (bright) 1f else 0f, motion, box, if (box == null) 0f else 0.4f)
    }

    @Test fun analyserFindsShotBoundaryAndBeatAlignmentFromSampledFrames() {
        val profile = VideoStyleAnalyzerLogic.buildProfile(
            1_000L, 100L,
            listOf(signature(0, false), signature(400, false), signature(500, true), signature(900, true)),
            VideoAudioBeatMap(120f, listOf(0L, 500L, 1_000L), 0.8f)
        )
        assertEquals(2, profile.shots.size)
        assertEquals(500L, profile.shots[0].endMs)
        assertEquals(500L, profile.shots[1].startMs)
        assertEquals(true, profile.shots[1].cutOnBeat)
        assertEquals("HARD_CUT", profile.transitions.single().type)
    }

    @Test fun analyserGroupsTextLikeCaptionWindowsWithoutInventingWords() {
        val box = NormalizedTextBox(0.12f, 0.62f, 0.86f, 0.76f)
        val profile = VideoStyleAnalyzerLogic.buildProfile(
            1_000L, 100L,
            listOf(signature(100, false, box = box), signature(200, false, box = box), signature(300, false, box = box))
        )
        assertEquals(1, profile.captions.size)
        assertTrue(profile.captions.single().endMs > profile.captions.single().startMs)
        assertTrue(profile.toJson().contains("\"text\":null"))
        assertTrue(profile.toJson().contains("\"position\""))
    }

    @Test fun analyserLabelsMotionChangeAsUnconfirmedSpeedRatherThanFakingRamp() {
        val frames = (0..10).map { index -> signature(index * 100L, false, if (index < 5) 0.01f else 0.12f) }
        val profile = VideoStyleAnalyzerLogic.buildProfile(1_100L, 100L, frames)
        assertTrue(profile.speedChanges.any { it.kind == "MOTION_CHANGE_NOT_CONFIRMED_SPEED" })
        assertEquals(0.25f, profile.speedChanges.first().confidence, 0f)
    }

    @Test fun styleApplierPlansReferenceShotDurationsAcrossUserClips() {
        val profile = VideoStyleAnalyzerLogic.buildProfile(
            1_000L, 100L,
            listOf(signature(0, false), signature(500, true), signature(900, true))
        )
        val (slices, warnings) = VideoStyleApplier.planSourceSlices(profile, listOf(600L, 400L))
        assertEquals(3, slices.size)
        assertEquals(VideoSourceSlice(0, 0, 0L, 500L, 0L), slices[0])
        assertEquals(VideoSourceSlice(0, 1, 500L, 600L, 0L), slices[1])
        assertEquals(VideoSourceSlice(1, 1, 0L, 400L, 100L), slices[2])
        assertTrue(warnings.isEmpty())
    }

    @Test fun styleApplierReportsInsufficientUserFootage() {
        val profile = NoReferenceReelRules.profile(30_000L)
        val (_, warnings) = VideoStyleApplier.planSourceSlices(profile, listOf(2_000L))
        assertTrue(warnings.isNotEmpty())
    }

    @Test fun styleApplierNeverInsertsUnverifiedCaptionPlaceholderText() {
        val box = NormalizedTextBox(0.1f, 0.6f, 0.9f, 0.8f)
        val profile = VideoStyleAnalyzerLogic.buildProfile(
            1_000L, 100L,
            listOf(signature(100L, false, box = box), signature(200L, false, box = box), signature(300L, false, box = box))
        )
        val source = VideoClipSource(mock(Uri::class.java), 1_000L)
        val plan = VideoStyleApplier.apply(profile, listOf(source), VideoEditProject())
        assertTrue(plan.project.segments.isNotEmpty())
        assertTrue(plan.project.segments.all { segment -> segment.timedCaptions.none { it.text == "Add caption" } })
        assertTrue(plan.needsPart2.any { it.contains("no placeholder captions") })
    }

    @Test fun noReferenceRulesCreateThirtySecondFastCutProfile() {
        val profile = NoReferenceReelRules.profile(30_000L)
        assertEquals(30_000L, profile.durationMs)
        assertTrue(profile.shots.size >= 20)
        assertEquals(120f, profile.audio.bpm!!, 0f)
        assertTrue(profile.captions.all { it.animationGuess == "POP" })
    }

    @Test fun editIntentParsesRequestedDuration() {
        assertTrue(VideoEditChatIntent.isRequest("Make a reel with fast cuts"))
        assertEquals(30_000L, VideoEditChatIntent.requestedDurationMs("fast cuts 30 second reel"))
        assertEquals(15_000L, VideoEditChatIntent.requestedDurationMs("15 sec reel"))
    }
}
