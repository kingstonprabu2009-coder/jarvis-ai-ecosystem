package com.kingston.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechSpeedTest {
    @Test fun defaultSpeedIsNaturalOneTimes() = assertEquals(1.0f, SpeechSpeed.clamp(SpeechSpeed.DEFAULT), 0.0001f)
    @Test fun speedIsClampedToSafeSlowAndFastLimits() {
        assertEquals(SpeechSpeed.MIN, SpeechSpeed.clamp(0.1f), 0.0001f)
        assertEquals(SpeechSpeed.MAX, SpeechSpeed.clamp(3.0f), 0.0001f)
    }
    @Test fun validUserSpeedIsPreserved() = assertEquals(1.15f, SpeechSpeed.clamp(1.15f), 0.0001f)
}
