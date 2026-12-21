package com.kingston.jarvis.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenUnderstandingPolicyTest {
    private fun snapshot(labels: List<String>, actions: List<String>) = ScreenSnapshot(
        ScreenSnapshotRef("com.example.reader", 2, 4L, "fingerprint", 100L), labels, actions
    )

    @Test
    fun summaryIncludesOnlySafeVisibleLabelsAndActions() {
        val result = ScreenUnderstandingPolicy.summarize(snapshot(
            listOf("Article title", "Read more", "user@example.com", "Password: secret", "Article title"),
            listOf("Open article", "Send", "9876543210", "Open article")
        ))
        assertEquals("reader", result.appLabel)
        assertEquals(listOf("Article title", "Read more"), result.visibleLabels)
        assertEquals(listOf("Open article", "Send"), result.clickableLabels)
        assertFalse(result.text.contains("user@example.com"))
        assertFalse(result.text.contains("9876543210"))
        assertFalse(result.text.contains("Password"))
    }

    @Test
    fun summaryBoundsAndDeduplicatesAccessibilityLabels() {
        val labels = (1..20).map { "Label $it" } + "Label 1"
        val actions = (1..16).map { "Action $it" }
        val result = ScreenUnderstandingPolicy.summarize(snapshot(labels, actions))
        assertEquals(ScreenUnderstandingPolicy.MAX_VISIBLE_LABELS, result.visibleLabels.size)
        assertEquals(ScreenUnderstandingPolicy.MAX_CLICKABLE_LABELS, result.clickableLabels.size)
        assertTrue(result.text.length <= ScreenUnderstandingPolicy.MAX_SUMMARY_CHARS)
    }

    @Test
    fun invalidSnapshotIsRejectedWithoutReadingLabels() {
        val invalid = ScreenSnapshot(ScreenSnapshotRef("", 2, 4L, "fingerprint", 100L), listOf("secret"), emptyList())
        val result = ScreenUnderstandingPolicy.summarize(invalid)
        assertEquals("unknown", result.appLabel)
        assertTrue(result.visibleLabels.isEmpty())
        assertTrue(result.text.contains("snapshot is invalid"))
    }

    @Test
    fun emptySnapshotReportsNoReadableTextWithoutGuessing() {
        val result = ScreenUnderstandingPolicy.summarize(snapshot(emptyList(), emptyList()))
        assertTrue(result.text.contains("did not expose safe readable text"))
        assertTrue(result.text.contains("no screenshot or cloud upload"))
    }
}
