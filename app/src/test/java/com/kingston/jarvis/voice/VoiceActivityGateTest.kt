package com.kingston.jarvis.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceActivityGateTest {
    @Test fun silenceBeforeSpeechNeverEndsALiveTurn() {
        val detector=VoiceActivityGate.EndOfSpeechDetector()
        assertFalse(detector.observe(0f,0L))
        assertFalse(detector.observe(0.001f,700L))
        assertFalse(detector.hasSpeech)
    }

    @Test fun speechResetsPauseAndSevenHundredMsTrailingSilenceEndsTurn() {
        val detector=VoiceActivityGate.EndOfSpeechDetector()
        assertFalse(detector.observe(0.05f,100L))
        assertFalse(detector.observe(0f,200L))
        assertFalse(detector.observe(0f,800L))
        assertFalse(detector.observe(0.04f,850L))
        assertFalse(detector.observe(0f,900L))
        assertFalse(detector.observe(0f,1599L))
        assertTrue(detector.observe(0f,1600L))
    }
}
