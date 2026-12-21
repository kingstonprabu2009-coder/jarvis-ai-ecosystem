package com.kingston.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceActivityGateTest {
    @Test fun defaultPauseIsEightHundredMillisecondsButExplicitShortCommandsRemainFast() {
        assertEquals(800L, VoiceActivityGate.DEFAULT_END_OF_SPEECH_SILENCE_MS)
        assertEquals(800L, VoiceActivityGate.END_OF_SPEECH_SILENCE_MS)
        val detector = VoiceActivityGate.EndOfSpeechDetector()
        assertFalse(detector.observe(0.05f, 100L))
        assertFalse(detector.observe(0f, 200L))
        assertFalse(detector.observe(0f, 999L))
        assertTrue(detector.observe(0f, 1_000L))
        assertEquals(500L, VoiceActivityGate.effectiveSilenceMs("stop scrolling", 2_000L))
        assertEquals(500L, VoiceActivityGate.effectiveSilenceMs("scroll", 2_000L))
        assertEquals(500L, VoiceActivityGate.effectiveSilenceMs("YouTube song play", 2_000L))
        assertEquals(500L, VoiceActivityGate.effectiveSilenceMs("open meesho", 2_000L))
        assertEquals(500L, VoiceActivityGate.effectiveSilenceMs("type hello Kingston", 2_000L))
        assertEquals(500L, VoiceActivityGate.effectiveSilenceMs("play Nenjukkul Peidhidum song", 2_000L))
    }

    @Test fun lowerEnergySpeechContinuesAnActiveUtteranceWithoutStartingNoise() {
        assertFalse(VoiceActivityGate.isSpeech(0.02f))
        assertFalse(VoiceActivityGate.isSpeechContinuation(0.011f))
        assertTrue(VoiceActivityGate.isSpeechContinuation(0.02f))
        val detector = VoiceActivityGate.EndOfSpeechDetector { 2_500L }
        assertFalse(detector.observe(0.03f, 100L))
        assertFalse(detector.observe(0.02f, 200L))
        assertFalse(detector.observe(0f, 300L))
        assertFalse(detector.observe(0.02f, 1_799L))
    }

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

    @Test fun incompletePhrasesKeepTheirLongExtensionAndSimpleCommandsCanFinishAt500ms() {
        listOf("open panni", "apram", "and", "please open panni").forEach { phrase ->
            assertTrue(phrase, VoiceActivityGate.effectiveSilenceMs(phrase, 500L) >= 2_500L)
        }
        assertEquals(500L, VoiceActivityGate.effectiveSilenceMs("open settings", 1_500L))
        assertEquals(3_000L, VoiceActivityGate.effectiveSilenceMs("normal sentence", 3_000L))
    }

    @Test fun everyResumedUtteranceRemainsAnIndependentTranscriptLine() {
        val joiner = LiveUtteranceJoiner()
        val first = TranscriptCapture("open settings", 1.2, 120L, 1_500L, 5L)
        val second = TranscriptCapture("கேக்குதா?", 2.4, 90L, 2_000L, 7L)
        joiner.beginReply(first)
        assertTrue(joiner.onSpeechResumed())
        val next = joiner.joinNext(second)
        assertEquals("கேக்குதா?", next.text)
        assertEquals(2.4, next.audioSeconds, 0.0001)
        assertEquals(90L, next.firstPartialMs)
        assertEquals(2_000L, next.captureMs)
        assertEquals(7L, next.finalizationMs)
    }

    @Test fun pauseSettingIsClampedToHalfThroughThreeSeconds() {
        assertEquals(500L, VoiceActivityGate.effectiveSilenceMs("normal sentence", 100L))
        assertEquals(3_000L, VoiceActivityGate.effectiveSilenceMs("normal sentence", 5_000L))
    }
    @Test fun pauseSliderUsesQuarterSecondStepsAndMigratesOldDefaultsToEightHundredMillisecondsOnce() {
        assertEquals(0.5f, VoiceActivityGate.quantizePauseSeconds(0.51f), 0.0001f)
        assertEquals(0.75f, VoiceActivityGate.quantizePauseSeconds(0.74f), 0.0001f)
        assertEquals(1.5f, VoiceActivityGate.quantizePauseSeconds(1.62f), 0.0001f)
        assertEquals(3.0f, VoiceActivityGate.quantizePauseSeconds(3.2f), 0.0001f)
        assertEquals(0.8f, VoiceActivityGate.migratePauseSeconds(2.5f, false), 0.0001f)
        assertEquals(0.5f, VoiceActivityGate.migratePauseSeconds(0.5f, false), 0.0001f)
        assertEquals(0.5f, VoiceActivityGate.migratePauseSeconds(0.5f, true), 0.0001f)
        assertEquals(0.8f, VoiceActivityGate.migratePauseSeconds(null, false), 0.0001f)
        assertEquals(2.0f, VoiceActivityGate.migratePauseSeconds(2.0f, false), 0.0001f)
    }

    @Test fun finalizationWatchdogExpiresAtThreeSecondsAndUsesPartialText() {
        val started = 10_000L
        assertFalse(com.kingston.jarvis.voice.SherpaDecodePolicy.watchdogExpired(started, 12_999L))
        assertTrue(com.kingston.jarvis.voice.SherpaDecodePolicy.watchdogExpired(started, 13_000L))
        assertEquals("recognized partial", com.kingston.jarvis.voice.SherpaDecodePolicy.selectTranscript("", " recognized partial "))
        assertEquals("complete final", com.kingston.jarvis.voice.SherpaDecodePolicy.selectTranscript(" complete final ", "partial"))
    }

    @Test fun duplicateFinalCallbackForOneCaptureIsDroppedButARealRepeatedPhraseIsAccepted() {
        val gate = LiveTurnDedupeGate()
        assertTrue(gate.accept("open YouTube", 1_000L))
        assertFalse(gate.accept("open   youtube", 1_000L))
        assertTrue(gate.accept("open YouTube", 2_500L))
        assertTrue(gate.accept("different transcript", 1_000L))
    }

    @Test fun threeTurnFinalizationKeepsGoingAfterOneFailedTurn() {
        val outcomes = listOf(
            SherpaDecodePolicy.finalizeTurn { "first turn" },
            SherpaDecodePolicy.finalizeTurn { throw IllegalStateException("synthetic finalization error") },
            SherpaDecodePolicy.finalizeTurn { "third turn" }
        )
        assertEquals("first turn", outcomes[0].getOrThrow())
        assertTrue(outcomes[1].isFailure)
        assertEquals("third turn", outcomes[2].getOrThrow())
    }

    @Test fun micTranscriptContextMergesIncrementalTextAndCapsReplayToTwelveTurns() {
        var transcript = LiveTranscriptContext.merge("", "open YouTube")
        transcript = LiveTranscriptContext.merge(transcript, "open YouTube Music")
        transcript = LiveTranscriptContext.merge(transcript, "Music")
        assertEquals("open YouTube Music", transcript)
        val replay = LiveTranscriptContext.recentTurns((1..15).map {
            LiveContextTurn("turn $it", if (it % 2 == 0) "user" else "model")
        })
        assertEquals(12, replay.size)
        assertEquals("turn 4", replay.first().text)
        assertEquals("turn 15", replay.last().text)
        assertEquals("user", replay.first().role)
    }

    @Test fun bargeInDiscardFailsafeIsBoundedToOnePointFiveSeconds() {
        assertEquals(1_500L, LIVE_BARGE_IN_DISCARD_FAILSAFE_MS)
    }

    @Test fun firstReplyAndFiveMinuteIdleUseTwentySecondsOtherwiseEight() {
        assertEquals(20_000L, VoiceActivityGate.firstDeltaDeadlineMs(10_000L, 0L))
        assertEquals(20_000L, VoiceActivityGate.firstDeltaDeadlineMs(400_001L, 100_000L))
        assertEquals(8_000L, VoiceActivityGate.firstDeltaDeadlineMs(300_000L, 100_000L))
    }

    @Test fun sherpaDecodeDrainStopsAtThePerChunkIterationLimit() {
        var decodeCalls = 0
        val result = com.kingston.jarvis.voice.SherpaDecodePolicy.drainReady(
            isReady = { true },
            decode = { decodeCalls++ },
            maxIterations = 2,
        )
        assertEquals(2, decodeCalls)
        assertEquals(2, result.iterations)
        assertTrue(result.limitReached)
    }

}
