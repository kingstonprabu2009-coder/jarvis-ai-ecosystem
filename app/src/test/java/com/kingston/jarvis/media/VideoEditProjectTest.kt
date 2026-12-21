package com.kingston.jarvis.media

import org.junit.Assert.*
import org.junit.Test

class VideoEditProjectTest {
    @Test fun meeshoPromptKeepsExactConfigurationAndCaption() {
        val prompt=MeeshoReelPromptBuilder.build(listOf(MeeshoProduct("Cotton shirt","₹299","Blue, round neck"),MeeshoProduct("Printed shirt","₹349","Black print")))
        assertTrue(prompt.startsWith("VIDEO CONFIGURATION"))
        assertTrue(prompt.contains("SCENE 1"))
        assertTrue(prompt.contains("SCENE 2"))
        assertTrue(prompt.contains("T-SHIRTS"))
        assertFalse(prompt.contains("TEES"))
        assertTrue(prompt.contains("NO music and NO voiceover"))
        assertTrue(prompt.contains("SFX"))
        assertTrue(prompt.contains(MeeshoReelPromptBuilder.REQUIRED_CAPTION))
        assertTrue(prompt.contains("₹299"))
        assertTrue(prompt.contains("₹349"))
        assertFalse(prompt.contains("free delivery"))
        val sanitized=MeeshoReelPromptBuilder.build(listOf(MeeshoProduct("Graphic tees","₹199","Tee design")))
        assertFalse(sanitized.contains("TEES"))
        assertTrue(sanitized.contains("Graphic T-SHIRTS"))
    }

    @Test fun speedRampUsesOrderedKeyframesAndReturnsBaseSpeedOutsideChanges() {
        val speed=SpeedRampProvider(listOf(SpeedKeyframe(0,1f),SpeedKeyframe(1000,1.5f),SpeedKeyframe(2200,0.65f),SpeedKeyframe(3600,1f)))
        assertEquals(1f,speed.getSpeed(0),0.001f)
        assertEquals(1.5f,speed.getSpeed(1_000_000),0.001f)
        assertEquals(0.65f,speed.getSpeed(2_200_000),0.001f)
        assertEquals(1f,speed.getSpeed(4_000_000),0.001f)
        assertEquals(1_000_000L,speed.getNextSpeedChangeTimeUs(0))
    }

    @Test fun clipMotionPresetsProduceBoundedDeterministicKeyframes() {
        val start=ClipMotionPlanner.frame("SLOW_ZOOM_IN",0L,4_000L)
        val end=ClipMotionPlanner.frame("SLOW_ZOOM_IN",4_000_000L,4_000L)
        assertEquals(1f,start.scale,0.001f)
        assertEquals(1.12f,end.scale,0.001f)
        val left=ClipMotionPlanner.frame("PAN_LEFT",2_000_000L,4_000L)
        assertEquals(1.12f,left.scale,0.001f)
        assertEquals(0f,left.translateX,0.001f)
        assertEquals(1f,ClipMotionPlanner.frame("UNKNOWN",2_000_000L,4_000L).scale,0.001f)
    }

    @Test fun explicitMotionKeyframesInterpolateAndStayBounded() {
        val frames=listOf(MotionKeyframe(0,1f,0f,0f),MotionKeyframe(1000,1.5f,0.2f,-0.1f))
        val middle=MotionKeyframePlanner.frame(frames,500_000L)
        assertEquals(1.25f,middle.scale,0.001f)
        assertEquals(0.1f,middle.translateX,0.001f)
        assertEquals(-0.05f,middle.translateY,0.001f)
        val bounded=MotionKeyframePlanner.frame(listOf(MotionKeyframe(0,9f,4f,-4f)),0)
        assertEquals(2f,bounded.scale,0.001f)
        assertEquals(0.5f,bounded.translateX,0.001f)
        assertEquals(-0.5f,bounded.translateY,0.001f)
    }

    @Test fun manualBeatGridSnapsTrimPointsToNearestBeat() {
        assertEquals(500L,BeatCutPlanner.snapToBeat(620L,120f))
        assertEquals(1000L,BeatCutPlanner.snapToBeat(880L,120f))
        assertEquals(0L,BeatCutPlanner.snapToBeat(-50L,120f))
    }

    @Test fun multipleSfxTracksRemainSeparateParallelTracks() {
        assertEquals(2,AudioTrackPlanner.parallelTrackCount(listOf(2,1),0))
        assertEquals(1,AudioTrackPlanner.parallelTrackCount(emptyList(),3))
        assertEquals(0,AudioTrackPlanner.parallelTrackCount(emptyList(),0))
    }


    @Test fun motionGraphicsTemplatesCreateValidatedEditableLayers() {
        val ids = MotionGraphicsTemplateLibrary.templateIds
        assertEquals(7, ids.size)
        ids.forEach { id ->
            val graphic = MotionGraphicsTemplateLibrary.create(id, "JARVIS", "Motion design")
            assertTrue(MotionGraphicsPlanner.validate(graphic).isEmpty())
        }
    }

    @Test fun motionGraphicsPackBuildsOpeningCalloutsAndEndCardInTimelineOrder() {
        val pack = MotionGraphicsTemplateLibrary.buildPack("JARVIS", listOf("FAST", "CINEMATIC", "PRECISE"), 12_000L)
        assertEquals("cinematic_open", pack.first().id)
        assertEquals("end_card", pack.last().id)
        assertTrue(pack.zipWithNext().all { (a, b) -> a.startMs <= b.startMs })
        assertTrue(pack.all { it.endMs <= 12_000L })
    }

    @Test fun motionGraphicsPackIgnoresBlankCalloutsAndDistributesOnlyTheSixSupportedLayers() {
        val pack = MotionGraphicsTemplateLibrary.buildPack(
            "JARVIS",
            listOf("", "  ", "ONE", "TWO", "THREE", "FOUR", "FIVE", "SIX", "SEVEN", "EIGHT"),
            20_000L
        )
        val callouts = pack.filter { it.type == "CALLOUT" }
        assertEquals(6, callouts.size)
        assertEquals(listOf("ONE", "TWO", "THREE", "FOUR", "FIVE", "SIX"), callouts.map { it.text })
        assertTrue(callouts.zipWithNext().all { (left, right) -> left.startMs < right.startMs })
        assertTrue(pack.all { it.endMs <= 20_000L })
    }

    @Test fun motionGraphicAnimationIsBoundedAndInvisibleOutsideItsTimeRange() {
        val graphic = MotionGraphicsTemplateLibrary.create("kinetic_title", "JARVIS", startMs = 1_000L, durationMs = 2_000L)
        assertEquals(0f, MotionGraphicsPlanner.state(graphic, 999L).alpha, 0.001f)
        val entering = MotionGraphicsPlanner.state(graphic, 1_100L)
        val settled = MotionGraphicsPlanner.state(graphic, 1_800L)
        assertTrue(entering.alpha in 0f..1f)
        assertTrue(settled.scale in 0.5f..1.35f)
        assertEquals(0f, MotionGraphicsPlanner.state(graphic, 3_000L).alpha, 0.001f)
    }

    @Test fun motionGraphicRejectsInvalidTypeAndTiming() {
        val invalid = MotionGraphic("bad", "NOT_REAL", "Title", startMs = -1L, endMs = 0L)
        assertTrue(MotionGraphicsPlanner.validate(invalid).size >= 2)
    }

    @Test fun promptRequiresProductDetails() {
        assertTrue(runCatching{MeeshoReelPromptBuilder.build(emptyList())}.isFailure)
        assertTrue(runCatching{MeeshoReelPromptBuilder.build(listOf(MeeshoProduct("Shirt","")))}.isFailure)
    }
}
