package com.kingston.jarvis.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HologramVoiceAnswerPolicyTest {
    @Test
    fun onlyRunningHudOnSafeScreenReceivesAnswer() {
        assertEquals("JARVIS ready", HologramVoiceAnswerPolicy.displayText("JARVIS ready", true, false))
        assertNull(HologramVoiceAnswerPolicy.displayText("JARVIS ready", false, false))
        assertNull(HologramVoiceAnswerPolicy.displayText("JARVIS ready", true, true))
    }

    @Test
    fun blankAnswersAreNotDisplayed() {
        assertNull(HologramVoiceAnswerPolicy.displayText("   ", true, false))
        assertNull(HologramVoiceAnswerPolicy.displayText("\n\t", true, false))
    }

    @Test
    fun answerTextIsNormalizedAndBounded() {
        assertEquals("hello world", HologramVoiceAnswerPolicy.displayText("  hello\n world  ", true, false))
        val long = "x".repeat(HologramVoiceAnswerPolicy.MAX_CHARS + 50)
        val result = HologramVoiceAnswerPolicy.displayText(long, true, false)
        assertEquals(HologramVoiceAnswerPolicy.MAX_CHARS, result?.length)
    }


    @Test
    fun privateContactAndCredentialContentIsNotShownInFloatingHud() {
        assertNull(HologramVoiceAnswerPolicy.displayText("Email user@example.com", true, false))
        assertNull(HologramVoiceAnswerPolicy.displayText("Your OTP is 123456", true, false))
        assertNull(HologramVoiceAnswerPolicy.displayText("Password: abc", true, false))
        val hiddenAfterLimit = "x".repeat(HologramVoiceAnswerPolicy.MAX_CHARS - 4) + " user@example.com"
        assertNull(HologramVoiceAnswerPolicy.displayText(hiddenAfterLimit, true, false))
    }

    @Test
    fun controlCharactersAreRemovedBeforeDisplay() {
        val result = HologramVoiceAnswerPolicy.displayText("safe\u0000 answer", true, false)
        assertTrue(result!!.contains("safe"))
        assertFalse(result.contains('\u0000'))
    }
}
