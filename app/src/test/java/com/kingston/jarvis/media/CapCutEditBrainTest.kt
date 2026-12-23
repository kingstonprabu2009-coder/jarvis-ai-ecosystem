package com.kingston.jarvis.media

import org.junit.Assert.*
import org.junit.Test

class CapCutEditBrainTest {
    private fun profile(): VideoStyleProfile {
        val shot1 = VideoStyleShot(0L, 500L)
        val shot2 = VideoStyleShot(500L, 1_000L, true)
        return VideoStyleProfile(
            1_000L, 33L, listOf(shot1, shot2),
            listOf(VideoStyleSpeedChange(600L, 800L, "MOTION_CHANGE_NOT_CONFIRMED_SPEED", 0.25f)),
            VideoAudioBeatMap(120f, listOf(0L, 500L), 0.8f),
            listOf(VideoStyleCaption(200L, 400L, NormalizedTextBox(.1f,.6f,.9f,.8f), 1f, "UNKNOWN", .3f)),
            listOf(VideoStyleTransition(500L, "HARD_CUT", .8f, 0L)),
            listOf("sampled analysis only")
        )
    }

    @Test fun planContainsTimelineActionsAndNeverGuessesEffectsOrMasks() {
        val plan = CapCutEditPlanBuilder.from("ref-a", profile())
        assertTrue(plan.steps.any { it.kind == CapCutStepKind.SPLIT_CLIP && it.atMs == 500L })
        assertTrue(plan.steps.any { it.kind == CapCutStepKind.EFFECT && !it.supported })
        assertTrue(plan.steps.any { it.kind == CapCutStepKind.MASK && !it.supported })
        assertTrue(plan.steps.any { it.kind == CapCutStepKind.KEYFRAME && !it.supported })
        assertTrue(plan.steps.any { it.kind == CapCutStepKind.AUDIO_SFX && !it.supported })
    }

    @Test fun savedPlanRoundTripsWithoutLosingTimingOrUnknownFlags() {
        val original = CapCutEditPlanBuilder.from("ref-b", profile())
        val restored = CapCutEditPlan.fromJson(original.toJson())!!
        assertEquals(original.referenceKey, restored.referenceKey)
        assertEquals(original.steps.map { it.atMs }, restored.steps.map { it.atMs })
        assertEquals(original.steps.map { it.supported }, restored.steps.map { it.supported })
    }

    @Test fun accessibilityMappingRequiresOneExactVisibleLabel() {
        assertEquals("Split", CapCutScreenMapper.uniqueVisibleTarget(listOf("Split", "Divide"), listOf("Split", "Trim")))
        assertNull(CapCutScreenMapper.uniqueVisibleTarget(listOf("Split", "Divide"), listOf("Split", "Divide")))
        assertNull(CapCutScreenMapper.uniqueVisibleTarget(listOf("Speed"), listOf("Speed 2x")))
    }

    @Test fun capCutAutomationStopsOnProtectedOrPublishingScreens() {
        assertFalse(CapCutScreenMapper.safeToContinue(CapCutVisibleScreen(CapCutScreenMapper.CAPCUT_PACKAGE, listOf("Timeline", "Delete"), listOf("Split"), false)))
        assertFalse(CapCutScreenMapper.safeToContinue(CapCutVisibleScreen(CapCutScreenMapper.CAPCUT_PACKAGE, listOf("Publish"), listOf("Effects"), false)))
        assertFalse(CapCutScreenMapper.safeToContinue(CapCutVisibleScreen("com.example.other", listOf("Timeline"), listOf("Split"), false)))
        assertTrue(CapCutScreenMapper.safeToContinue(CapCutVisibleScreen(CapCutScreenMapper.CAPCUT_PACKAGE, listOf("Timeline", "Split"), listOf("Split"), false)))
        assertNotNull(CapCutScreenMapper.effectLibraryFailureHint(listOf("Failed to load effects")))
        assertNull(CapCutScreenMapper.effectLibraryFailureHint(listOf("Effects", "Trending")))
    }

    @Test fun exportStatusIsAllowedButExternalShareAndDestructiveActionsStayBlocked() {
        val localControls = CapCutVisibleScreen(
            CapCutScreenMapper.CAPCUT_PACKAGE,
            listOf("Export", "Done", "Save draft"),
            listOf("Export", "Done"),
            false
        )
        assertTrue(CapCutScreenMapper.safeToContinue(localControls))

        val exportComplete = CapCutVisibleScreen(
            CapCutScreenMapper.CAPCUT_PACKAGE,
            listOf("Ready to share", "The project has been saved to the device and Projects.", "Share to TikTok", "Instagram", "WhatsApp", "Other"),
            listOf("Share to TikTok", "Instagram", "WhatsApp", "Other", "Done"),
            false
        )
        assertFalse(CapCutScreenMapper.safeToContinue(exportComplete))
        assertTrue(CapCutScreenMapper.isExportComplete(exportComplete))
        for (label in listOf("Share", "Share to TikTok", "Publish", "Post to Instagram", "Delete", "Delete project", "Upload")) {
            assertFalse(label, CapCutScreenMapper.safeToContinue(exportComplete.copy(labels = listOf(label))))
        }
        assertFalse(CapCutScreenMapper.isExportComplete(exportComplete.copy(labels = listOf("Ready to share"))))
        assertFalse(CapCutScreenMapper.isExportComplete(exportComplete.copy(packageName = "com.example.other")))
    }

    @Test fun capCutRunnerNeverMarksSkippedStepsAsFullyComplete() {
        assertEquals("complete", CapCutRunCompletion.status(emptyList()))
        assertEquals("needs_attention", CapCutRunCompletion.status(listOf(2)))
        assertEquals("needs_attention", CapCutRunCompletion.status(listOf(0, 3)))
    }



    @Test fun extremeFastPresetBuildsExactlyTenHardCutBoundariesWithoutFakeBeatOrCaptionData() {
        val profile = FastReelPreset.profile(60_000L)
        assertEquals(11, profile.shots.size)
        assertEquals(10, profile.transitions.size)
        assertTrue(profile.transitions.all { it.type == "HARD_CUT" && it.durationMs == 0L })
        assertTrue(profile.shots.first().startMs == 0L)
        assertEquals(60_000L, profile.shots.last().endMs)
        assertNull(profile.audio.bpm)
        assertTrue(profile.audio.beatTimesMs.isEmpty())
        assertTrue(profile.captions.isEmpty())
    }

    @Test fun fastModeIntentIsExplicitAndDoesNotMatchUnrelatedRequests() {
        assertTrue(VideoEditChatIntent.requestsExtremeFastMode("make it super fast with 10 cuts"))
        assertTrue(VideoEditChatIntent.requestsExtremeFastMode("10 transitions"))
        assertFalse(VideoEditChatIntent.requestsExtremeFastMode("make a cinematic documentary"))
    }

    @Test fun explicitCapCutEditingRequestsRouteToTheCapCutBrainOnly() {
        assertTrue(CapCutVoiceWorkflow.isRequest("CapCut edit pannu"))
        assertTrue(CapCutVoiceWorkflow.isRequest("cap cut correction: use hard cuts"))
        assertTrue(CapCutVoiceWorkflow.isRequest("CapCut-la reel create pannu"))
        assertFalse(CapCutVoiceWorkflow.isRequest("Chrome open pannu"))
        assertFalse(CapCutVoiceWorkflow.isRequest("CapCut open pannu"))
    }

    @Test fun latestReferencePhrasesAreRecognizedForChatAndVoice() {
        assertTrue(VideoEditChatIntent.isRequest("last-aa potta video edit pannu"))
        assertTrue(VideoEditChatIntent.requestsLatestReference("last uploaded video"))
        assertTrue(VideoEditChatIntent.isRequest("indha reference style-la edit pannu"))
        assertTrue(VideoEditChatIntent.isRequest("CapCut correction: use hard cuts"))
        assertFalse(VideoEditChatIntent.requestsLatestReference("indha reference use pannu"))
        assertEquals("use hard cuts", CapCutVoiceWorkflow.correctionText("CapCut correction: use hard cuts"))
        assertEquals("use hard cuts", CapCutVoiceWorkflow.correctionText("cap cut correction - use hard cuts"))
    }
    @Test fun cachedEditPlanRejectsInvalidDurationAndReference() {
        val valid = CapCutEditPlanBuilder.from("ref-safe", profile())
        assertTrue(CapCutEditPlanPolicy.isValid(valid))
        assertFalse(CapCutEditPlanPolicy.isValid(valid.copy(referenceKey = " ")))
        assertFalse(CapCutEditPlanPolicy.isValid(valid.copy(durationMs = -1L)))
    }

    @Test fun cachedEditPlanRejectsOutOfRangeTimingAndNonFiniteConfidence() {
        val valid = CapCutEditPlanBuilder.from("ref-safe", profile())
        val badTiming = valid.copy(steps = valid.steps + CapCutPlanStep(CapCutStepKind.SPLIT_CLIP,
            valid.durationMs + 10L, null, "Split", listOf("Split"), 0.5f, false))
        val badConfidence = valid.copy(steps = valid.steps + CapCutPlanStep(CapCutStepKind.EFFECT,
            null, null, "Inspect effect", listOf("Effects"), Float.NaN, false))
        assertFalse(CapCutEditPlanPolicy.isValid(badTiming))
        assertFalse(CapCutEditPlanPolicy.isValid(badConfidence))
    }

    @Test fun cachedEditPlanRejectsUnboundedStepPayloads() {
        val valid = CapCutEditPlanBuilder.from("ref-safe", profile())
        val oversized = valid.copy(steps = listOf(CapCutPlanStep(CapCutStepKind.CAPTION,
            0L, 100L, "x".repeat(601), listOf("Text"), 0.5f, false)))
        assertFalse(CapCutEditPlanPolicy.isValid(oversized))
    }

}
