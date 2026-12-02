package com.kingston.jarvis.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TinyUtterancePolicyTest {
    @Test fun ignoresOneAndTwoCharacterFragments() {
        assertTrue(TinyUtterancePolicy.shouldIgnore("a", false))
        assertTrue(TinyUtterancePolicy.shouldIgnore(" hi ", false))
    }

    @Test fun preservesRecognizedShortCommandsAndAllThreeCharacterInputs() {
        assertFalse(TinyUtterancePolicy.shouldIgnore("go", true))
        assertFalse(TinyUtterancePolicy.shouldIgnore("ok", true))
        assertFalse(TinyUtterancePolicy.shouldIgnore("hey", false))
    }
}
