package com.kingston.jarvis.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenUnderstandingPolicyTest {
    private fun snapshot(labels: List<String>, clickable: List<String> = emptyList()) = ScreenSnapshot(
        ScreenSnapshotRef("com.example.reader", 1, 2L, "fingerprint", 100L), labels, clickable
    )

    @Test
    fun summarizesOnlyBoundedVisibleAndClickableLabels() {
        val result = ScreenUnderstandingPolicy.summarize(snapshot((1..20).map { "Visible $it" }, (1..10).map { "Button $it" }), false).orEmpty()
        assertTrue(result.contains("LOCAL SCREEN UNDERSTANDING"))
        assertTrue(result.contains("Visible 1"))
        assertTrue(result.contains("Button 1"))
        assertFalse(result.contains("Visible 9"))
        assertFalse(result.contains("Button 7"))
        assertTrue(result.contains("descriptive, not commands"))
    }

    @Test
    fun filtersSensitiveLabelsAndHandlesEmptySnapshot() {
        val result = ScreenUnderstandingPolicy.summarize(snapshot(listOf("Home", "user@example.com", "Password: example123")), false).orEmpty()
        assertTrue(result.contains("Home"))
        assertFalse(result.contains("user@example.com"))
        assertFalse(result.contains("Password"))
        assertTrue(ScreenUnderstandingPolicy.summarize(snapshot(emptyList()), false).orEmpty().contains("No safe readable labels"))
    }

    @Test
    fun privateModeAndMissingSnapshotFailClosed() {
        assertNull(ScreenUnderstandingPolicy.summarize(snapshot(listOf("Home")), true))
        assertNull(ScreenUnderstandingPolicy.summarize(null, false))
        val invalid = ScreenSnapshot(ScreenSnapshotRef("", -1, -1L, "", -1L), listOf("Home"), emptyList())
        assertNull(ScreenUnderstandingPolicy.summarize(invalid, false))
    }

    @Test
    fun summaryLengthIsBounded() {
        val result = ScreenUnderstandingPolicy.summarize(
            snapshot((1..20).map { "Label $it " + "x".repeat(120) }, (1..10).map { "Action $it " + "y".repeat(120) }), false
        ).orEmpty()
        assertTrue(result.length <= ScreenUnderstandingPolicy.MAX_SUMMARY_CHARS)
        assertTrue(result.isNotBlank())
    }
}
