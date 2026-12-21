package com.kingston.jarvis.search

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Fetches only allowlisted, public Tamil RSS metadata; article pages are never requested. */
class DailyNewsRepository {
    private data class Feed(val name: String, val url: String, val feedHosts: Set<String>, val articleHosts: Set<String>)
    private data class RawEntry(var title: String = "", var link: String = "", var summary: String = "", var date: String = "")

    private val feeds = listOf(
        Feed("BBC Tamil", "https://feeds.bbci.co.uk/tamil/rss.xml", setOf("feeds.bbci.co.uk", "bbc.co.uk", "bbc.com"), setOf("bbc.co.uk", "bbc.com")),
        Feed("Hindu Tamil", "https://www.hindutamil.in/stories.rss", setOf("hindutamil.in"), setOf("hindutamil.in")),
    )

    fun collect(topics: List<String>, shouldContinue: () -> Boolean): List<DailyNewsItem> {
        val safeTopics = DailyNewsPolicy.safeTopics(topics)
        if (safeTopics.isEmpty()) return emptyList()
        val found = mutableListOf<DailyNewsItem>()
        feeds.forEach { feed ->
            if (!shouldContinue()) return@forEach
            runCatching { fetchFeed(feed, safeTopics, shouldContinue) }.getOrDefault(emptyList()).let(found::addAll)
        }
        return DailyNewsPolicy.deduplicate(found)
    }

    private fun fetchFeed(feed: Feed, topics: List<String>, shouldContinue: () -> Boolean): List<DailyNewsItem> {
        val bytes = getFeedBytes(feed) ?: return emptyList()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }
        val rows = mutableListOf<DailyNewsItem>()
        var current: RawEntry? = null
        var currentTag = ""
        var event = parser.eventType
        val now = System.currentTimeMillis()
        while (event != XmlPullParser.END_DOCUMENT && rows.size < 40 && shouldContinue()) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name.lowercase(Locale.ROOT)
                    if (name == "item" || name == "entry") current = RawEntry()
                    if (current != null) {
                        if (name == "link") {
                            val href = parser.getAttributeValue(null, "href")
                            if (!href.isNullOrBlank()) current.link = href
                        }
                        currentTag = name
                    }
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (current != null) {
                    val text = parser.text.orEmpty()
                    when (currentTag) {
                        "title" -> current.title += text
                        "link" -> current.link += text
                        "description", "summary", "content" -> current.summary += text
                        "pubdate", "published", "updated" -> current.date += text
                        "guid", "id" -> if (current.link.isBlank()) current.link = text
                    }
                }
                XmlPullParser.END_TAG -> {
                    val name = parser.name.lowercase(Locale.ROOT)
                    if ((name == "item" || name == "entry") && current != null) {
                        val title = DailyNewsPolicy.cleanText(current.title, DailyNewsPolicy.MAX_TITLE_CHARS)
                        val summary = DailyNewsPolicy.cleanText(current.summary, DailyNewsPolicy.MAX_SUMMARY_CHARS).orEmpty()
                        val link = DailyNewsPolicy.allowedHttpsUrl(current.link.trim(), feed.articleHosts)
                        if (title != null && link != null && DailyNewsPolicy.matchesTopics(title, summary, topics)) {
                            val published = parseDate(current.date) ?: now
                            rows += DailyNewsItem(DailyNewsPolicy.canonicalId(link), feed.name, title, summary, link, published, now)
                        }
                        current = null
                    }
                    currentTag = ""
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun getFeedBytes(feed: Feed): ByteArray? {
        var url = DailyNewsPolicy.allowedHttpsUrl(feed.url, feed.feedHosts) ?: return null
        repeat(2) { redirectCount ->
            var connection: HttpURLConnection? = null
            try {
                connection = URL(url).openConnection() as HttpURLConnection
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 6_000
                connection.readTimeout = 8_000
                connection.setRequestProperty("User-Agent", "JARVIS-Daily-News/1.0 (public RSS metadata)")
                connection.setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml;q=0.9")
                val status = connection.responseCode
                if (status in 300..399 && redirectCount == 0) {
                    val location = connection.getHeaderField("Location") ?: return null
                    val resolved = URL(URL(url), location).toString()
                    url = DailyNewsPolicy.allowedHttpsUrl(resolved, feed.feedHosts) ?: return null
                    return@repeat
                }
                if (status !in 200..299) return null
                val contentType = connection.contentType.orEmpty().lowercase(Locale.ROOT)
                if (contentType.isNotBlank() && !listOf("xml", "rss", "atom", "text/plain").any { it in contentType }) return null
                val output = ByteArrayOutputStream()
                connection.inputStream.use { input ->
                    val buffer = ByteArray(4096)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (output.size() + read > 1_000_000) throw IOException("RSS feed exceeded 1 MB")
                        output.write(buffer, 0, read)
                    }
                }
                return output.toByteArray()
            } catch (_: Exception) {
                return null
            } finally {
                connection?.disconnect()
            }
        }
        return null
    }

    private fun parseDate(raw: String): Long? {
        val value = raw.trim().take(100)
        if (value.isBlank()) return null
        val formats = listOf("EEE, dd MMM yyyy HH:mm:ss Z", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss'Z'")
        formats.forEach { pattern ->
            runCatching {
                val parser = SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                parser.parse(value)?.time
            }.getOrNull()?.let { return it }
        }
        return null
    }
}
