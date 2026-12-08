package com.kingston.jarvis.media

import org.junit.Assert.*
import org.junit.Test

class VideoStylePart2Test {
    private fun frame(time:Long, bright:Boolean, motion:Float=0.01f):VideoFrameSignature {
        val histogram=FloatArray(16).also{it[if(bright)15 else 0]=1f}
        val spatial=FloatArray(12){if(bright)1f else 0f}
        return VideoFrameSignature(time,histogram,spatial,if(bright)0.9f else 0.1f,motion)
    }

    @Test fun coarseCandidatesAreRefinedAtSourceFrameIntervals(){
        val coarse=listOf(frame(0,false),frame(200,false),frame(400,true),frame(600,true))
        val times=FrameRefinementPlanner.candidateTimes(coarse,1_000L,200L,33L)
        assertTrue(times.contains(200L))
        assertTrue(times.contains(233L))
        assertTrue(times.contains(266L))
        assertTrue(times.contains(299L))
        assertTrue(times.zipWithNext().all{(a,b)->b-a<=200L})
    }

    @Test fun frameSampledCutBoundaryIsRecordedAtTheDetectedFrame(){
        val frames=listOf(frame(0,false),frame(33,false),frame(66,false),frame(99,true),frame(132,true),frame(165,true))
        val profile=VideoStyleAnalyzerLogic.buildProfile(200L,33L,frames)
        assertEquals(99L,profile.shots[1].startMs)
        assertTrue(profile.limitations.any{it.contains("±1 frame")||it.contains("nearest decoded source frame")})
    }

    @Test fun speedChangeIsNotAppliedWithoutMatchingPitchEvidence(){
        val frames=(0..9).map{frame(it*100L,false,if(it<5)0.01f else 0.12f)}
        val profile=VideoStyleAnalyzerLogic.buildProfile(1_000L,33L,frames,VideoAudioBeatMap(120f,emptyList(),0.5f))
        assertTrue(profile.speedChanges.isNotEmpty())
        assertTrue(profile.speedChanges.all{it.kind=="MOTION_CHANGE_NOT_CONFIRMED_SPEED"})
    }

    @Test fun speedChangeRequiresMotionAndPitchToMoveInTheSameDirection(){
        val frames=(0..9).map{frame(it*100L,false,if(it<5)0.01f else 0.12f)}
        val audio=VideoAudioBeatMap(120f,emptyList(),0.5f,listOf(250L to 100f,500L to 155f),0.8f)
        val profile=VideoStyleAnalyzerLogic.buildProfile(1_000L,33L,frames,audio)
        assertTrue(profile.speedChanges.any{it.kind=="CONFIRMED_SPEED_RAMP_PITCH_AND_MOTION"})
        assertTrue(profile.speedChanges.first{it.kind=="CONFIRMED_SPEED_RAMP_PITCH_AND_MOTION"}.speedFactor>1f)
    }

    @Test fun pitchChangeInOppositeDirectionDoesNotConfirmSpeedRamp(){
        val frames=(0..9).map{frame(it*100L,false,if(it<5)0.01f else 0.12f)}
        val audio=VideoAudioBeatMap(120f,emptyList(),0.5f,listOf(250L to 180f,500L to 90f),0.8f)
        val profile=VideoStyleAnalyzerLogic.buildProfile(1_000L,33L,frames,audio)
        assertTrue(profile.speedChanges.all{it.kind=="MOTION_CHANGE_NOT_CONFIRMED_SPEED"})
    }

    @Test fun transitionTimelineOverlapsAdjacentClipsBySharedDuration(){
        val layout=ClipTransitionPlanner.timeline(listOf(1_000L,900L,800L),listOf(0L,400L,300L),listOf(400L,300L,0L),listOf("NONE","CROSSFADE","ZOOM_IN"),listOf("CROSSFADE","ZOOM_IN","NONE"))
        assertEquals(0L,layout[0].startMs)
        assertEquals(600L,layout[1].startMs)
        assertEquals(1_200L,layout[2].startMs)
        assertEquals(400L,layout[1].overlapBeforeMs)
        assertEquals(300L,layout[2].overlapBeforeMs)
    }

    @Test fun everyRequestedTransitionHasAVisibleMotionOrAlphaState(){
        val types=listOf("CROSSFADE","ZOOM_IN","ZOOM_OUT","SWIPE_LEFT","SLIDE_UP","WHIP","FLASH","GLITCH")
        types.forEach{type->
            val state=ClipTransitionPlanner.visual(type,100L,1_000L,360L,360L)
            assertTrue("$type alpha",state.alpha in 0f..1f)
            assertTrue("$type state",state.scale!=1f||state.anchorX!=0f||state.anchorY!=0f||state.rotationDegrees!=0f||state.flashAlpha>0f||state.alpha<1f)
        }
    }

    @Test fun captionPresetsSupportBounceAndSlideMotion(){
        val caption=TimedCaption("வணக்கம்",0L,1_000L,"POP_BOUNCE",fontScale=1.8f,wordByWord=true)
        val state=TimedCaptionPlanner.state(caption,100L)
        assertTrue(state.scale>0.7f)
        assertEquals("POP_BOUNCE_OUTLINE_SHADOW",caption.stylePreset)
        assertTrue(caption.wordByWord)
        val slide=TimedCaptionPlanner.state(caption.copy(animation="SLIDE_UP"),50L)
        assertTrue(slide.anchorY<caption.positionY)
    }
    @Test fun unknownTransitionIsNotGuessedAndAsksForApproval(){
        val mapping=VideoStyleMapping.transition("UNKNOWN")
        assertEquals("NONE",mapping.type)
        assertEquals(0L,mapping.durationMs)
        assertTrue(mapping.note!!.contains("Transition is unidentified. Do not substitute a guessed effect; ask Kingston to approve an alternative."))
    }

    @Test fun detectedTransitionTypesMapToClosestImplementedPresets(){
        assertEquals("ZOOM_IN",VideoStyleMapping.transition("ZOOM").type)
        assertEquals("SWIPE_LEFT",VideoStyleMapping.transition("SWIPE").type)
        assertEquals("WHIP",VideoStyleMapping.transition("WHIP").type)
        assertEquals("FLASH",VideoStyleMapping.transition("FLASH").type)
        assertEquals("GLITCH",VideoStyleMapping.transition("GLITCH").type)
        assertEquals("NONE",VideoStyleMapping.transition("HARD_CUT").type)
    }

    @Test fun captionMappingUsesEstimatedPositionSizeAndColour(){
        val detected=VideoStyleCaption(100L,900L,NormalizedTextBox(0.1f,0.6f,0.9f,0.8f),1.4f,"POSSIBLE_POP",0.4f,0xFFFF0000.toInt())
        val mapped=VideoStyleMapping.caption(detected,0L,800L)
        assertEquals("POP_BOUNCE",mapped.animation)
        assertEquals(0xFFFF0000.toInt(),mapped.textColorArgb)
        assertEquals(1.4f,mapped.fontScale,0.001f)
        assertFalse(mapped.wordByWord)
        assertEquals("POP_BOUNCE_OUTLINE_SHADOW",mapped.stylePreset)
    }

    @Test fun fadeFromBlackDoesNotCreateAnOverlappingClipTransition(){
        val layout=ClipTransitionPlanner.timeline(listOf(1_000L,1_000L),listOf(0L,500L),listOf(500L,0L),listOf("FADE_BLACK","FADE_BLACK"),listOf("FADE_BLACK","FADE_BLACK"))
        assertEquals(0L,layout[1].overlapBeforeMs)
        assertEquals(1_000L,layout[1].startMs)
    }

    @Test fun onlyConfirmedSpeedChangesProduceExportKeyframes(){
        val confirmed=VideoStyleSpeedChange(500L,1_000L,"CONFIRMED_SPEED_RAMP_PITCH_AND_MOTION",0.8f,1.6f)
        val uncertain=VideoStyleSpeedChange(500L,1_000L,"MOTION_CHANGE_NOT_CONFIRMED_SPEED",0.25f)
        assertEquals(1.6f,VideoStyleMapping.speedKeyframes(confirmed,200L,1_000L)!![1].speed,0.001f)
        assertNull(VideoStyleMapping.speedKeyframes(uncertain,200L,1_000L))
        assertNull(VideoStyleMapping.speedKeyframes(confirmed,900L,1_000L))
    }

    @Test fun lowConfidencePitchProxyCannotConfirmSpeedRamp(){
        val frames=(0..9).map{frame(it*100L,false,if(it<5)0.01f else 0.12f)}
        val audio=VideoAudioBeatMap(120f,emptyList(),0.5f,listOf(250L to 100f,500L to 155f),0.1f)
        val profile=VideoStyleAnalyzerLogic.buildProfile(1_000L,33L,frames,audio)
        assertTrue(profile.speedChanges.all{it.kind=="MOTION_CHANGE_NOT_CONFIRMED_SPEED"})
    }

    @Test fun missingTransitionEvidenceDoesNotInventATransition(){
        val mapping=VideoStyleMapping.transition(null)
        assertEquals("NONE",mapping.type)
        assertEquals(0L,mapping.durationMs)
        assertNull(mapping.note)
    }

}
