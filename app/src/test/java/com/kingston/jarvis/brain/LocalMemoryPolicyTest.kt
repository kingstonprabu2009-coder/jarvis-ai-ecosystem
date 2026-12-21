package com.kingston.jarvis.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalMemoryPolicyTest {
    private val now = 2_000_000_000_000L

    @Test
    fun acceptsSafeShortNotesAndRejectsSensitiveIdentifiersAndUrls() {
        assertEquals("Prefer concise Tamil creator scripts", LocalMemoryPolicy.sanitize("  Prefer concise Tamil creator scripts  "))
        assertNull(LocalMemoryPolicy.sanitize("Contact user@example.com"))
        assertNull(LocalMemoryPolicy.sanitize("Phone 9876543210"))
        assertNull(LocalMemoryPolicy.sanitize("Password: example123"))
        assertNull(LocalMemoryPolicy.sanitize("OTP is 123456"))
        assertNull(LocalMemoryPolicy.sanitize("https://example.com/private"))
        assertNull(LocalMemoryPolicy.sanitize("x".repeat(LocalMemoryPolicy.MAX_TEXT_CHARS + 1)))
    }

    @Test
    fun expiresEntriesAfterRetentionWindow() {
        val fresh = LocalMemoryEntry("fresh", "fresh note", now - 1_000L, now - 500L)
        val expired = LocalMemoryEntry("old", "old note", now - LocalMemoryPolicy.RETENTION_MS - 1L, now - LocalMemoryPolicy.RETENTION_MS)
        assertTrue(LocalMemoryPolicy.isRetained(fresh, now))
        assertFalse(LocalMemoryPolicy.isRetained(expired, now))
        assertEquals(listOf(fresh), LocalMemoryPolicy.prune(listOf(fresh, expired), now))
    }

    @Test
    fun pruneDeduplicatesAndCapsAtOneHundredNewestEntries() {
        val entries = (0..110).map { index -> LocalMemoryEntry("id-$index", "note-$index", now - index, now - index) }
        val pruned = LocalMemoryPolicy.prune(entries, now)
        assertEquals(LocalMemoryPolicy.MAX_ENTRIES, pruned.size)
        assertEquals("id-0", pruned.first().id)
    }

    @Test
    fun pruneKeepsNewestDuplicateEntry() {
        val older = LocalMemoryEntry("older", "same note", now - 2_000L, now - 2_000L)
        val newer = LocalMemoryEntry("newer", "SAME NOTE", now - 1_000L, now - 1_000L)
        assertEquals(listOf(newer), LocalMemoryPolicy.prune(listOf(older, newer), now))
    }

    @Test
    fun privateModeBlocksMutationAndGenerationRecall() {
        assertFalse(LocalMemoryPolicy.canMutate(true))
        assertFalse(LocalMemoryPolicy.canUseAsGenerationContext(true))
        assertTrue(LocalMemoryPolicy.canMutate(false))
        assertTrue(LocalMemoryPolicy.canUseAsGenerationContext(false))
    }
}
