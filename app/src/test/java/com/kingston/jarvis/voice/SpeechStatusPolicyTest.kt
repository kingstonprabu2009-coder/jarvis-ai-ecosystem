package com.kingston.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechStatusPolicyTest {
    @Test fun engineNamesAndInternalStopMessagesNeverReachUi() {
        assertEquals(SpeechStatusPolicy.COMPLETE, SpeechStatusPolicy.userFacing("Speaking with Piper Rasa Male · offline Tamil · sherpa-onnx."))
        assertEquals(SpeechStatusPolicy.CANCELLED, SpeechStatusPolicy.userFacing("Piper Rasa Male speech stopped."))
        assertEquals(SpeechStatusPolicy.UNAVAILABLE, SpeechStatusPolicy.userFacing("Piper Rasa TTS failed: AudioTrack unavailable"))
    }
}
