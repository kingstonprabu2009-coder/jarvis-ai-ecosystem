package com.kingston.jarvis.search

import java.net.URI
import java.security.MessageDigest
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime

/** Pure validation and retention rules for public Tamil RSS metadata. */
object DailyNewsPolicy {
    const val RETENTION_DAYS = 14L
    const val MAX_ITEMS = 200
    const val MAX_TITLE_CHARS = 180
    const val MAX_SUMMARY_CHARS = 420
    val ARTICLE_HOSTS = setOf("bbc.com", "bbc.co.uk", "hindutamil.in")

    private val email = Regex("\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b", RegexOption.IGNORE_CASE)
    private val phone = Regex("(?<!\\d)(?:\\+?\\d{1,3}[ .-]?)?(?:\\d[ .-]?){9,12}(?!\\d)")
    private val credential = Regex("(?i)\\b(?:password|passcode|otp|one.time.code|api[_-]?key|access[_-]?token|secret)\\s*[:=]\\s*\\S+")
    private val privateLabel = Regex("(?i)\\b(?:my address|home address|personal email|private phone|account number|credit card number)\\b")
    private val markup = Regex("<[^>]{0,500}>")
    private val controls = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]")

    fun cleanText(raw: String, maxChars: Int): String? {
        val value = raw.replace(markup, " ")
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .replace("&#39;", "'", ignoreCase = true)
            .replace(controls, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(maxChars)
        if (value.length < 3 || email.containsMatchIn(value) || phone.containsMatchIn(value) ||
            credential.containsMatchIn(value) || privateLabel.containsMatchIn(value)) return null
        return value
    }

    fun safeTopics(raw: List<String>): List<String> = raw.mapNotNull { SearchSafetyPolicy.safeTopic(it.trim()) }
        .distinctBy { it.lowercase() }.take(20)

    fun allowedHttpsUrl(raw: String, allowedHosts: Set<String>): String? = runCatching {
        val uri = URI(raw.trim())
        val host = uri.host?.lowercase() ?: return null
        if (!uri.scheme.equals("https", true) || uri.userInfo != null || uri.port !in listOf(-1, 443)) return null
        val allowed = allowedHosts.any { host == it || host.endsWith(".$it") }
        if (!allowed || uri.path.isNullOrBlank() || raw.length > 2048) return null
        uri.toASCIIString()
    }.getOrNull()

    fun canonicalId(url: String): String {
        val canonical = runCatching {
            val uri = URI(url)
            URI("https", null, uri.host.lowercase(), -1, uri.path, null, null).normalize().toASCIIString()
        }.getOrDefault(url.substringBefore('#').substringBefore('?').lowercase())
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun matchesTopics(title: String, summary: String, topics: List<String>): Boolean {
        if (topics.isEmpty()) return false
        val haystack = "$title $summary".lowercase()
        return topics.any { topic -> topic.isNotBlank() && haystack.contains(topic.lowercase()) }
    }

    fun deduplicate(items: List<DailyNewsItem>): List<DailyNewsItem> = items
        .map { it.copy(id = canonicalId(it.url)) }
        .sortedByDescending { maxOf(it.publishedAtMs, it.collectedAtMs) }
        .distinctBy { it.id }
        .take(MAX_ITEMS)

    fun retain(items: List<DailyNewsItem>, nowMs: Long): List<DailyNewsItem> {
        val cutoff = nowMs - Duration.ofDays(RETENTION_DAYS).toMillis()
        return deduplicate(items.filter {
            it.collectedAtMs in cutoff..nowMs && allowedHttpsUrl(it.url, ARTICLE_HOSTS) != null
        })
    }

    fun nextRunDelayMillis(now: ZonedDateTime, localTime: LocalTime): Long {
        var next = now.withHour(localTime.hour).withMinute(localTime.minute).withSecond(0).withNano(0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next).toMillis().coerceAtLeast(1_000L)
    }

    fun parseTime(value: String): LocalTime? = runCatching { LocalTime.parse(value.trim()) }.getOrNull()

    fun tamilDigest(items: List<DailyNewsItem>): String {
        if (items.isEmpty()) return "இன்று புதிய செய்திகள் கிடைக்கவில்லை. அடுத்த திட்டமிட்ட நேரத்தில் மீண்டும் முயற்சி செய்கிறேன்."
        return buildString {
            append("இன்றைய முக்கிய செய்திகள்")
            items.take(3).forEachIndexed { index, item ->
                append("\n${index + 1}. ")
                append(item.title.take(MAX_TITLE_CHARS))
                if (item.summary.isNotBlank()) append(" — ${item.summary.take(150)}")
            }
        }
    }
}
