package com.kingston.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveTurnTimingTest {
    @Test fun computesEndToSendSendToDeltaDeltaToAudioAndTotal() {
        val timing = LiveTurnTiming()
        timing.markSpeechEnd(1_000L)
        timing.markSend(1_250L)
        timing.markFirstDelta(1_900L)
        timing.markTranscript(1_400L)
        timing.markFirstAudio(2_650L)

        val result = timing.snapshot()
        assertEquals(250L, result.endSpeechToSendMs)
        assertEquals(650L, result.sendToFirstDeltaMs)
        assertEquals(750L, result.firstDeltaToFirstAudioMs)
        assertEquals(1_650L, result.endSpeechToFirstAudioMs)
        assertEquals(400L, result.micEndToTranscriptMs)
        assertEquals(1_250L, result.transcriptToFirstAudioMs)
    }

    @Test fun firstMilestoneTimestampIsRetainedAndNegativeDurationsAreNotReported() {
        val timing = LiveTurnTiming()
        timing.markSpeechEnd(2_000L)
        timing.markSpeechEnd(2_500L)
        timing.markSend(1_900L)
        timing.markSend(2_100L)
        timing.markFirstDelta(2_200L)
        timing.markFirstDelta(2_300L)
        timing.markFirstAudio(2_400L)

        val result = timing.snapshot()
        assertNull(result.endSpeechToSendMs)
        assertEquals(300L, result.sendToFirstDeltaMs)
        assertEquals(200L, result.firstDeltaToFirstAudioMs)
        assertEquals(400L, result.endSpeechToFirstAudioMs)
    }

    @Test fun incompleteTurnLeavesUnavailableStagesNull() {
        val timing = LiveTurnTiming()
        timing.markSpeechEnd(10L)
        timing.markSend(20L)
        assertEquals(10L, timing.snapshot().endSpeechToSendMs)
        assertNull(timing.snapshot().sendToFirstDeltaMs)
        assertNull(timing.snapshot().firstDeltaToFirstAudioMs)
        assertNull(timing.snapshot().endSpeechToFirstAudioMs)
    }
}
