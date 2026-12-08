package com.kingston.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceEngineTest {
    @Test fun fakeEmitsFirstAudioThenCompletionAndRecordsExactText() {
        val engine = FakeVoiceEngine()
        val events = mutableListOf<String>()

        engine.speak("Jarvis, வணக்கம்", { events += "audio:$it" }, { events += "complete" }, { events += "fallback:$it" })

        assertEquals(listOf("Jarvis, வணக்கம்"), engine.spokenTexts)
        assertEquals(listOf("audio:1", "complete"), events)
    }

    @Test fun fakeReportsConfiguredFailureWithoutClaimingAudio() {
        val engine = FakeVoiceEngine().apply { nextFailure = "gemini_unavailable" }
        val events = mutableListOf<String>()

        engine.speak("வணக்கம்", { events += "audio" }, { events += "complete" }, { events += it })

        assertEquals(listOf("gemini_unavailable"), events)
    }

    @Test fun fakeSupportsCancelStopAndCloseLifecycle() {
        val engine = FakeVoiceEngine()
        engine.cancelTurn()
        engine.stopSession()
        engine.close()

        assertEquals(1, engine.cancelledTurns)
        assertEquals(1, engine.stoppedSessions)
        assertTrue(engine.closed)
    }
}
