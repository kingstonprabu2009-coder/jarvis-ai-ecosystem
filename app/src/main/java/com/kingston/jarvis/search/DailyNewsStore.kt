package com.kingston.jarvis.search

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

 data class DailyNewsItem(
    val id: String,
    val source: String,
    val title: String,
    val summary: String,
    val url: String,
    val publishedAtMs: Long,
    val collectedAtMs: Long,
)

class DailyNewsStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("jarvis_daily_news_v1", Context.MODE_PRIVATE)
    private val root = File(app.filesDir, "daily_news").apply { mkdirs() }
    private val dataFile = File(root, "items.json")

    fun enabled(): Boolean = prefs.getBoolean("enabled", false)
    fun setEnabled(value: Boolean) { prefs.edit().putBoolean("enabled", value).apply() }
    fun topics(): List<String> {
        val raw = prefs.getString("topics", null)
        if (raw == null) return DailyNewsPolicy.safeTopics(listOf("தமிழ்நாடு", "இந்தியா", "உலகம்", "தொழில்நுட்பம்", "அறிவியல்"))
        return runCatching {
            val array = JSONArray(raw)
            DailyNewsPolicy.safeTopics((0 until array.length()).map { array.optString(it) })
        }.getOrDefault(emptyList())
    }
    fun setTopics(values: List<String>): List<String> {
        val safe = DailyNewsPolicy.safeTopics(values)
        prefs.edit().putString("topics", JSONArray(safe).toString()).apply()
        return safe
    }
    fun dailyTime(): String = prefs.getString("daily_time", "07:30") ?: "07:30"
    fun setDailyTime(value: String) { prefs.edit().putString("daily_time", value).apply() }
    fun wifiOnly(): Boolean = prefs.getBoolean("wifi_only", true)
    fun setWifiOnly(value: Boolean) { prefs.edit().putBoolean("wifi_only", value).apply() }
    fun batteryNotLow(): Boolean = prefs.getBoolean("battery_not_low", true)
    fun setBatteryNotLow(value: Boolean) { prefs.edit().putBoolean("battery_not_low", value).apply() }
    fun chargingOnly(): Boolean = prefs.getBoolean("charging_only", false)
    fun setChargingOnly(value: Boolean) { prefs.edit().putBoolean("charging_only", value).apply() }
    fun privateMode(): Boolean = app.getSharedPreferences("jarvis_settings_v1", Context.MODE_PRIVATE).getBoolean("private_mode", false)
    fun setStatus(value: String) { prefs.edit().putString("status", value.take(160)).putLong("last_run_ms", System.currentTimeMillis()).apply() }
    fun status(): String = prefs.getString("status", "Daily News has not run yet.") ?: "Daily News has not run yet."
    fun lastRunMs(): Long = prefs.getLong("last_run_ms", 0L)

    @Synchronized fun latestItems(nowMs: Long = System.currentTimeMillis()): List<DailyNewsItem> {
        val loaded = readItems()
        val retained = DailyNewsPolicy.retain(loaded, nowMs)
        if (retained.size != loaded.size) writeItems(retained)
        return retained
    }

    @Synchronized fun save(items: List<DailyNewsItem>, nowMs: Long = System.currentTimeMillis()): Int {
        val previous = latestItems(nowMs).mapTo(mutableSetOf()) { it.id }
        val merged = DailyNewsPolicy.retain(items + readItems(), nowMs)
        writeItems(merged)
        return merged.count { it.id !in previous }
    }

    private fun readItems(): List<DailyNewsItem> = runCatching {
        if (!dataFile.exists() || dataFile.length() > 2L * 1024L * 1024L) return emptyList()
        val array = JSONArray(dataFile.readText(Charsets.UTF_8))
        (0 until array.length()).mapNotNull { index ->
            val row = array.optJSONObject(index) ?: return@mapNotNull null
            val url = row.optString("url")
            if (DailyNewsPolicy.allowedHttpsUrl(url, DailyNewsPolicy.ARTICLE_HOSTS) == null) return@mapNotNull null
            DailyNewsItem(
                row.optString("id"), row.optString("source"), row.optString("title"),
                row.optString("summary"), url, row.optLong("published_at_ms"), row.optLong("collected_at_ms")
            ).takeIf { it.id.isNotBlank() && it.title.isNotBlank() }
        }
    }.getOrDefault(emptyList())

    private fun writeItems(items: List<DailyNewsItem>) {
        val temp = File(root, "items.tmp")
        val array = JSONArray()
        DailyNewsPolicy.deduplicate(items).forEach { item ->
            array.put(JSONObject().put("id", item.id).put("source", item.source).put("title", item.title)
                .put("summary", item.summary).put("url", item.url)
                .put("published_at_ms", item.publishedAtMs).put("collected_at_ms", item.collectedAtMs))
        }
        temp.writeText(array.toString(), Charsets.UTF_8)
        if (!temp.renameTo(dataFile)) {
            temp.copyTo(dataFile, overwrite = true)
            temp.delete()
        }
    }
}
