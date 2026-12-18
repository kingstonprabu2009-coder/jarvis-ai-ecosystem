package com.kingston.jarvis.control

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveCommandDispatchGateTest {
    private var now = 10_000L
    private fun gate() = LiveCommandDispatchGate(6_000L) { now }

    @Test fun transcriptExecutesAndMatchingToolCallIsSuppressed() {
        val gate = gate()
        assertTrue(gate.acceptTranscript("swipe left"))
        assertFalse(gate.acceptToolCall("move left"))
    }

    @Test fun toolCallExecutesAndMatchingTranscriptIsSuppressed() {
        val gate = gate()
        assertTrue(gate.acceptToolCall("open YouTube"))
        assertFalse(gate.acceptTranscript("YouTube open pannu"))
    }

    @Test fun repeatedIdenticalCommandsAreNotCollapsed() {
        val gate = gate()
        assertTrue(gate.acceptTranscript("swipe left"))
        assertTrue(gate.acceptTranscript("swipe left"))
        assertFalse(gate.acceptToolCall("move left"))
        assertFalse(gate.acceptToolCall("move left"))
    }

    @Test fun expiredCounterpartDoesNotSuppressANewCommand() {
        val gate = gate()
        assertTrue(gate.acceptTranscript("scroll down"))
        now += 6_001L
        assertTrue(gate.acceptToolCall("scroll down"))
    }


    @Test fun distinctConfirmationCommandsDoNotCollide() {
        val gate = gate()
        assertTrue(gate.acceptTranscript("send message to Alice"))
        assertTrue(gate.acceptToolCall("send message to Bob"))
    }

    @Test fun chainedYouTubeCommandsMatchAcrossPhraseVariants() {
        val gate = gate()
        assertTrue(gate.acceptTranscript("YouTube open panni Nenjukkul Peidhidum search panni type panni play pannu"))
        assertFalse(gate.acceptToolCall("YouTube open panni Nenjukkul Peidhidum search panni play"))
    }
}
