package com.kingston.jarvis.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BargeInDecisionPolicyTest {
    @Test fun ownTtsEchoIsIgnoredEvenAfterTheGuardAndVoicedThreshold() {
        val decision = BargeInDecisionPolicy.evaluate(2_200L, 1_000L, 500L, "Hello Jarvi", "Hello Jarvis! Unaku enna help pannalam?")
        assertFalse(decision.accepted)
        assertTrue(decision.matchesOwnTts)
        assertTrue(BargeInDecisionPolicy.matchesOwnTts("Hello Jarvi", "Hello Jarvis! Unaku enna help pannalam?"))
    }

    @Test fun firstSixHundredMillisecondsAreAlwaysIgnored() {
        val decision = BargeInDecisionPolicy.evaluate(1_599L, 1_000L, 900L, "Please stop now", "Hello there")
        assertFalse(decision.accepted)
        assertTrue(decision.reason == "initial_tts_guard")
    }

    @Test fun sustainedNonEchoUserSpeechIsAccepted() {
        val decision = BargeInDecisionPolicy.evaluate(2_100L, 1_000L, 450L, "Please open settings", "Hello there, how can I help?")
        assertTrue(decision.accepted)
        assertFalse(decision.matchesOwnTts)
    }

    @Test fun shortOrBriefSpeechDoesNotInterruptTts() {
        assertFalse(BargeInDecisionPolicy.evaluate(2_000L, 1_000L, 399L, "open", "Hello there").accepted)
        assertFalse(BargeInDecisionPolicy.evaluate(2_000L, 1_000L, 500L, "stop", "Hello there").accepted)
    }
}
