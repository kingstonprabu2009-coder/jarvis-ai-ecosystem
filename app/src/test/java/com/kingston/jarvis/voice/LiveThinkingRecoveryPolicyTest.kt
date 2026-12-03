package com.kingston.jarvis.voice

import org.junit.Assert.*
import org.junit.Test

class LiveThinkingRecoveryPolicyTest {
    @Test fun onlyThinkingTurnsRecoverAfterTwentySeconds() {
        assertFalse(LiveThinkingRecoveryPolicy.shouldRecover(19_999L, VoiceStage.THINKING, true))
        assertTrue(LiveThinkingRecoveryPolicy.shouldRecover(20_000L, VoiceStage.THINKING, true))
        assertFalse(LiveThinkingRecoveryPolicy.shouldRecover(25_000L, VoiceStage.SPEAKING, true))
        assertFalse(LiveThinkingRecoveryPolicy.shouldRecover(25_000L, VoiceStage.THINKING, false))
    }
}
