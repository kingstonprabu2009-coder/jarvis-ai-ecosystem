package com.kingston.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechStatusPolicyTest {
    @Test fun providerDetailsNeverReachTheUserFacingStatus() {
        assertEquals(SpeechStatusPolicy.COMPLETE, SpeechStatusPolicy.userFacing("Gemini Live turn complete · audio stream ended"))
        assertEquals(SpeechStatusPolicy.CANCELLED, SpeechStatusPolicy.userFacing("Gemini Live speech stopped by user"))
        assertEquals(SpeechStatusPolicy.UNAVAILABLE, SpeechStatusPolicy.userFacing("Gemini Live failed: upstream unavailable"))
    }
}
