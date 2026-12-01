package com.kingston.jarvis.voice

import org.junit.Assert.assertEquals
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

    @Test fun configuredPauseThresholdsCoverHalfOneOneAndTwoSeconds() {
        listOf(500L, 1_000L, 1_500L, 2_000L).forEach { pauseMs ->
            val detector=VoiceActivityGate.EndOfSpeechDetector { pauseMs }
            assertFalse(detector.observe(0.05f,100L))
            assertFalse(detector.observe(0f,200L))
            assertFalse(detector.observe(0f,199L+pauseMs))
            assertTrue(detector.observe(0f,200L+pauseMs))
        }
    }

    @Test fun incompletePhrasesWaitAtLeast2500msAndSimpleCommandsCanFinishAt500ms() {
        listOf("open panni", "apram", "and", "please open panni").forEach { phrase ->
            assertTrue(phrase, VoiceActivityGate.effectiveSilenceMs(phrase, 500L) >= 2_500L)
        }
        assertEquals(500L, VoiceActivityGate.effectiveSilenceMs("open settings", 1_500L))
        assertEquals(3_000L, VoiceActivityGate.effectiveSilenceMs("normal sentence", 3_000L))
    }

    @Test fun resumedSpeechCancelsReplyAndJoinsBothPartsIntoOneRequest() {
        val joiner = LiveUtteranceJoiner()
        val first = TranscriptCapture("open settings", 1.2, 120L, 1_500L, 5L)
        val second = TranscriptCapture("then change pause time", 2.4, 90L, 2_000L, 7L)
        joiner.beginReply(first)
        assertTrue(joiner.onSpeechResumed())
        val joined = joiner.joinNext(second)
        assertEquals("open settings then change pause time", joined.text)
        assertEquals(3.6, joined.audioSeconds, 0.0001)
        assertEquals(120L, joined.firstPartialMs)
        assertEquals(3_500L, joined.captureMs)
        assertEquals(12L, joined.finalizationMs)
        joiner.finishReply()
        assertFalse(joiner.onSpeechResumed())
    }

    @Test fun pauseSettingIsClampedToHalfThroughThreeSeconds() {
        assertEquals(500L, VoiceActivityGate.effectiveSilenceMs("normal sentence", 100L))
        assertEquals(3_000L, VoiceActivityGate.effectiveSilenceMs("normal sentence", 5_000L))
    }
}
