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

    @Test fun promptRequiresProductDetails() {
        assertTrue(runCatching{MeeshoReelPromptBuilder.build(emptyList())}.isFailure)
        assertTrue(runCatching{MeeshoReelPromptBuilder.build(listOf(MeeshoProduct("Shirt","")))}.isFailure)
    }
}
