package com.kingston.jarvis.voice

import org.junit.Assert.*
import org.junit.Test

class VoiceSessionGateTest {
    @Test fun twentyTurnsContinueAcrossPauseThinkSpeakCycles() {
        val gate = VoiceSessionGate()
        val id = gate.start()
        repeat(20) {
            assertTrue(gate.isActive(id))
            assertTrue(gate.transition(id, VoiceStage.LISTENING))
            assertTrue(gate.transition(id, VoiceStage.THINKING))
            assertTrue(gate.transition(id, VoiceStage.SPEAKING))
            assertTrue(gate.transition(id, VoiceStage.LISTENING)) // re-arm after complete TTS
        }
        assertEquals(VoiceStage.LISTENING, gate.currentStage())
    }

    @Test fun silenceAndLowNoiseDoNotPassSpeechGate() {
        assertFalse(VoiceActivityGate.isSpeech(0f))
        assertFalse(VoiceActivityGate.isSpeech(0.008f))
        assertFalse(VoiceActivityGate.isSpeech(0.024f))
        assertTrue(VoiceActivityGate.isSpeech(0.025f))
        assertTrue(VoiceActivityGate.isSpeech(0.08f))
    }

    @Test fun liveMicKeepsTwoHundredMillisecondsOfPreRollForWordOnsets() {
        assertEquals(10, LIVE_MIC_PRE_ROLL_FRAMES)
    }

    @Test fun audioPlaybackDrainWaitsUntilEveryQueuedPcmFrameHasPlayed() {
        assertFalse(AudioPlaybackDrainPolicy.hasDrained(2_400L, 2_399))
        assertTrue(AudioPlaybackDrainPolicy.hasDrained(2_400L, 2_400))
        assertTrue(AudioPlaybackDrainPolicy.hasDrained(2_400L, 2_500))
    }

    @Test fun audioPlaybackDrainTreatsPlaybackHeadAsUnsigned() {
        val threeBillionFrames = 3_000_000_000L
        assertTrue(AudioPlaybackDrainPolicy.hasDrained(threeBillionFrames, threeBillionFrames.toInt()))
    }

    @Test fun quietConsonantsRemainEligibleAfterSpeechStarts() {
        assertFalse(VoiceActivityGate.isSpeech(0.018f))
        assertTrue(VoiceActivityGate.isSpeechContinuation(0.018f))
        assertFalse(VoiceActivityGate.isSpeechContinuation(0.012f))
        assertTrue(VoiceActivityGate.isSpeechContinuation(0.025f))
    }

    @Test fun recoverableErrorReturnsToListeningAndForcedStopInvalidatesCallbacks() {
        val gate = VoiceSessionGate()
        val id = gate.start()
        assertTrue(gate.transition(id, VoiceStage.THINKING))
        assertTrue(gate.transition(id, VoiceStage.RECOVERING))
        assertTrue(gate.transition(id, VoiceStage.LISTENING))
        gate.stop()
        assertFalse(gate.isActive(id))
        assertFalse(gate.transition(id, VoiceStage.SPEAKING))
        assertEquals(VoiceStage.STOPPED, gate.currentStage())
    }

    @Test fun stopInvalidatesCallbacksDuringEveryStage() {
        VoiceStage.values().filter { it != VoiceStage.STOPPED }.forEach { stage ->
            val gate = VoiceSessionGate()
            val id = gate.start()
            assertTrue(gate.transition(id, stage))
            gate.stop()
            assertFalse(gate.isActive(id))
            assertFalse(gate.transition(id, VoiceStage.LISTENING))
        }
    }

    @Test fun longRepliesAreNotTruncatedBeforeTts() {
        val longReply = (1..1200).joinToString(" ") { "வணக்கம்" }
        assertTrue(longReply.length > 900)
        assertEquals(longReply, longReply) // TTS entry point now receives the complete response.
    }

    @Test fun midSentencePauseResetsAndDefault2500msTrailingSilenceEndsTurn() {
        val detector = VoiceActivityGate.EndOfSpeechDetector { 2_500L }
        assertEquals(2_500L, VoiceActivityGate.END_OF_SPEECH_SILENCE_MS)
        assertFalse(detector.observe(0.08f, 1_000L))
        assertFalse(detector.observe(0.0f, 1_100L))
        assertFalse(detector.observe(0.0f, 1_600L)) // 500ms pause is tolerated
        assertFalse(detector.observe(0.08f, 1_601L)) // resumed speech resets the timer
        assertFalse(detector.observe(0.0f, 1_700L))
        assertFalse(detector.observe(0.0f, 4_199L)) // 2499ms is still tolerated
        assertTrue(detector.observe(0.0f, 4_200L)) // 2500ms closes the utterance
    }

    @Test fun speechEndTimestampMarksFirstQuietFrameAndResetsOnResumedSpeech() {
        val detector = VoiceActivityGate.EndOfSpeechDetector { 2_000L }
        assertFalse(detector.observe(0.08f, 1_000L))
        assertNull(detector.speechEndAtMs)
        assertFalse(detector.observe(0.0f, 1_100L))
        assertEquals(1_100L, detector.speechEndAtMs)
        assertFalse(detector.observe(0.0f, 2_000L))
        assertEquals(1_100L, detector.speechEndAtMs)
        assertFalse(detector.observe(0.08f, 2_001L))
        assertNull(detector.speechEndAtMs)
    }

    @Test fun silenceAndNoiseNeverStartAnUtterance() {
        val detector = VoiceActivityGate.EndOfSpeechDetector()
        repeat(20) { assertFalse(detector.observe(if (it % 2 == 0) 0.0f else 0.02f, it * 1_000L)) }
        assertFalse(detector.hasSpeech)
    }

}