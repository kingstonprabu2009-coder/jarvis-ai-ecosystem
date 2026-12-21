package com.kingston.jarvis.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class DailyNewsPolicyTest {
    private fun item(id: String, url: String, collectedAt: Long, title: String = "தமிழ்நாடு செய்தி") =
        DailyNewsItem(id, "BBC Tamil", title, "தமிழில் சுருக்கம்", url, collectedAt, collectedAt)

    @Test
    fun onlyAllowlistedHttpsUrlsAreAccepted() {
        assertNotNull(DailyNewsPolicy.allowedHttpsUrl("https://www.bbc.com/tamil/story", setOf("bbc.com")))
        assertNull(DailyNewsPolicy.allowedHttpsUrl("http://www.bbc.com/tamil/story", setOf("bbc.com")))
        assertNull(DailyNewsPolicy.allowedHttpsUrl("https://evil.example/tamil/story", setOf("bbc.com")))
        assertNull(DailyNewsPolicy.allowedHttpsUrl("https://user:pass@www.bbc.com/tamil/story", setOf("bbc.com")))
    }

    @Test
    fun canonicalIdIgnoresTrackingQueryAndFragment() {
        val a = DailyNewsPolicy.canonicalId("https://www.bbc.com/tamil/story?utm_source=feed#top")
        val b = DailyNewsPolicy.canonicalId("https://www.bbc.com/tamil/story")
        assertEquals(a, b)
    }

    @Test
    fun cleanTextStripsMarkupAndRejectsPrivateData() {
        assertEquals("தமிழ்நாடு செய்தி", DailyNewsPolicy.cleanText("<b>தமிழ்நாடு</b> செய்தி", 180))
        assertNull(DailyNewsPolicy.cleanText("Contact me at user@example.com", 180))
        assertNull(DailyNewsPolicy.cleanText("Password: secret-value", 180))
    }

    @Test
    fun topicsAreSanitizedAndMatchedWithoutExecutingContent() {
        val topics = DailyNewsPolicy.safeTopics(listOf("தமிழ்நாடு", "தமிழ்நாடு", "password", "AI"))
        assertEquals(listOf("தமிழ்நாடு", "AI"), topics)
        assertTrue(DailyNewsPolicy.matchesTopics("தமிழ்நாடு புதிய செய்தி", "விவரம்", topics))
        assertFalse(DailyNewsPolicy.matchesTopics("விளையாட்டு செய்தி", "பொது தகவல்", listOf("தமிழ்நாடு")))
    }

    @Test
    fun duplicateUrlsAreCollapsedAndOldRecordsExpire() {
        val now = 2_000_000_000_000L
        val fresh = item("same", "https://www.bbc.com/tamil/a", now - 1000)
        val duplicate = item("same", "https://www.bbc.com/tamil/a", now - 500)
        val expired = item("old", "https://www.bbc.com/tamil/old", now - 15L * 24 * 60 * 60 * 1000)
        val kept = DailyNewsPolicy.retain(listOf(fresh, duplicate, expired), now)
        assertEquals(1, kept.size)
        assertEquals(DailyNewsPolicy.canonicalId(fresh.url), kept.single().id)
    }

    @Test
    fun deduplicationUsesCanonicalSourceUrlEvenWhenIdsDiffer() {
        val now = 2_000_000_000_000L
        val first = item("id-a", "https://www.bbc.com/tamil/story?utm_source=one", now - 1000)
        val second = item("id-b", "https://www.bbc.com/tamil/story?utm_source=two", now)
        val kept = DailyNewsPolicy.deduplicate(listOf(first, second))
        assertEquals(1, kept.size)
        assertEquals(DailyNewsPolicy.canonicalId(second.url), kept.single().id)
    }

    @Test
    fun retentionIsBoundedToMaximumItems() {
        val now = 2_000_000_000_000L
        val many = (0 until 250).map { item("$it", "https://www.bbc.com/tamil/$it", now - it * 1000L) }
        assertEquals(DailyNewsPolicy.MAX_ITEMS, DailyNewsPolicy.retain(many, now).size)
    }

    @Test
    fun localScheduleUsesNextOccurrenceAndTomorrowAfterTimePassed() {
        val now = ZonedDateTime.of(2026, 12, 21, 7, 0, 0, 0, ZoneId.of("Asia/Kolkata"))
        val delay = DailyNewsPolicy.nextRunDelayMillis(now, LocalTime.of(7, 30))
        assertEquals(30L * 60L * 1000L, delay)
        val passed = DailyNewsPolicy.nextRunDelayMillis(now, LocalTime.of(6, 30))
        assertEquals(23L * 60L * 60L * 1000L + 30L * 60L * 1000L, passed)
    }

    @Test
    fun tamilDigestHasShortTamilHeadingAndOnlyThreeHeadlines() {
        val now = 2_000_000_000_000L
        val items = (1..5).map { item("$it", "https://www.bbc.com/tamil/$it", now, "தமிழ் செய்தி $it") }
        val digest = DailyNewsPolicy.tamilDigest(items)
        assertTrue(digest.startsWith("இன்றைய முக்கிய செய்திகள்"))
        assertTrue(digest.contains("தமிழ் செய்தி 1"))
        assertTrue(digest.contains("தமிழ் செய்தி 3"))
        assertFalse(digest.contains("தமிழ் செய்தி 4"))
    }
}
