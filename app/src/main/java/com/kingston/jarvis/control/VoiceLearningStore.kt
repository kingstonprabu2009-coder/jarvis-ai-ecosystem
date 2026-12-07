package com.kingston.jarvis.control

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Daily voice-learning journal. Local-only, bounded, and excludes likely secrets/personal identifiers. */
object VoiceLearningStore {
    private const val PREFS = "jarvis_voice_learning_local_v1"
    private const val KEY = "entries"
    private const val MAX_ENTRIES = 120
    private const val MAX_AGE_DAYS = 14L
    private val lock = Any()
    @Volatile private var preferences: SharedPreferences? = null
    private val writer = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "JarvisVoiceLearning").apply { isDaemon = true } }

    private data class Entry(val day: String, val kind: String, val text: String, val at: Long)

    fun initialize(context: Context) {
        if (preferences == null) synchronized(lock) {
            if (preferences == null) preferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    fun recordUtterance(context: Context, phrase: String, recognizedCommand: Boolean) {
        val safe = sanitize(phrase) ?: return
        val appContext = context.applicationContext
        writer.execute {
            append(appContext, Entry(today(), if (recognizedCommand) "command" else "spoken", safe, System.currentTimeMillis()))
            if (!recognizedCommand && isCommandLike(safe)) append(appContext, Entry(today(), "unrecognized", safe, System.currentTimeMillis()))
        }
    }

    fun recordCorrection(context: Context) {
        val appContext = context.applicationContext
        writer.execute { append(appContext, Entry(today(), "correction", "user-approved correction", System.currentTimeMillis())) }
    }

    fun dailySummary(context: Context): String {
        initialize(context)
        val today = today()
        val rows = read().filter { it.day == today }
        val spoken = rows.count { it.kind == "spoken" || it.kind == "command" }
        val failed = rows.filter { it.kind == "unrecognized" }.groupingBy { it.text }.eachCount()
        val suggestions = failed.entries.sortedByDescending { it.value }.take(3)
            .joinToString(" · ") { "${it.key} (${it.value})" }
        val corrections = rows.count { it.kind == "correction" }
        return "Today · $spoken safe phrases · ${failed.values.sum()} unrecognized commands · $corrections approved corrections" +
            if (suggestions.isBlank()) " · Suggestions: none yet" else " · Review suggestions: $suggestions"
    }

    fun sanitize(phrase: String): String? {
        val value = phrase.trim().replace(Regex("\\s+"), " ")
        if (value.isBlank() || value.length > 120 || value.split(' ').size > 16) return null
        if (com.kingston.jarvis.security.SafetyPolicy.isFinancialIntent(value) ||
            com.kingston.jarvis.security.SafetyPolicy.isRestrictedIntent(value) ||
            com.kingston.jarvis.security.SafetyPolicy.requiresConfirmation(value)) return null
        if (Regex("(?i)(password|passcode|\\bpin\\b|\\botp\\b|secret|token|bearer|aadhaar|pan card|upi|bank|credit card|debit card|account number|medical|medicine|diagnosis|home address)").containsMatchIn(value)) return null
        if (Regex("(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}").containsMatchIn(value)) return null
        if (Regex("https?://|www\\.").containsMatchIn(value)) return null
        if (Regex("(?:\\+?\\d[\\d -]{8,}\\d)").containsMatchIn(value)) return null
        if (Regex("\\b\\d{4,}\\b").containsMatchIn(value)) return null
        return value
    }

    private fun isCommandLike(value: String): Boolean = Regex("(?i)^(open|launch|scroll|swipe|move|back|home|stop|play|pause|search|type|tap|read|show|go to|navigate|set|increase|decrease)\\b").containsMatchIn(value) ||
        value.lowercase().startsWith("jarvis ")

    private fun append(context: Context, entry: Entry) {
        initialize(context)
        synchronized(lock) {
            val cutoff = System.currentTimeMillis() - MAX_AGE_DAYS * 24L * 60L * 60L * 1000L
            val rows = read().filter { it.at >= cutoff }.toMutableList()
            rows.add(entry)
            val json = JSONArray()
            rows.takeLast(MAX_ENTRIES).forEach { row ->
                json.put(JSONObject().put("day", row.day).put("kind", row.kind).put("text", row.text).put("at", row.at))
            }
            preferences?.edit()?.putString(KEY, json.toString())?.apply()
        }
    }

    private fun read(): List<Entry> {
        val raw = preferences?.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val row = array.optJSONObject(i) ?: return@mapNotNull null
                val day = row.optString("day")
                val kind = row.optString("kind")
                val text = row.optString("text")
                val at = row.optLong("at")
                if (day.isBlank() || kind.isBlank() || at <= 0L) null else Entry(day, kind, text, at)
            }
        }.getOrDefault(emptyList())
    }

    private fun today(): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
}
