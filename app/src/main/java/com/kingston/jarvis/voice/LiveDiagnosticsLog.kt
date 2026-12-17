package com.kingston.jarvis.voice

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import org.json.JSONArray
import java.util.ArrayDeque

/** Bounded, on-device voice diagnostics. Persists metadata only; never stores tokens or transcript text. */
object LiveDiagnosticsLog {
    private const val MAX_EVENTS = 200
    private const val PREFS = "jarvis_live_diagnostics_v1"
    private val lock = Any()
    private val events = ArrayDeque<String>()
    @Volatile private var preferences: SharedPreferences? = null

    fun initialize(context: Context) {
        synchronized(lock) {
            if (preferences != null) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val saved = runCatching { JSONArray(prefs.getString("events", "[]") ?: "[]") }.getOrNull()
            if (saved != null) for (i in 0 until saved.length()) {
                val event = saved.optString(i)
                if (event.isNotBlank()) events.addLast(event)
            }
            while (events.size > MAX_EVENTS) events.removeFirst()
            preferences = prefs
        }
    }

    fun record(event: String, detail: String = "") {
        val safeEvent = event.replace(Regex("[^A-Za-z0-9_.-]"), "_").take(24)
        val safeDetail = detail
            .replace(Regex("(?i)(bearer\\s+)[^\\s]+"), "\\$1[redacted]")
            .replace(Regex("(?i)(token|password|secret|authorization)[=: ]+[^\\s,;]+"), "\\$1=[redacted]")
            .replace(Regex("[\\r\\n\\t]"), " ").take(180)
        val line = "${SystemClock.elapsedRealtime()}ms $safeEvent${if (safeDetail.isBlank()) "" else " · $safeDetail"}"
        synchronized(lock) {
            events.addLast(line)
            while (events.size > MAX_EVENTS) events.removeFirst()
            val array = JSONArray()
            events.forEach { array.put(it) }
            preferences?.edit()?.putString("events", array.toString())?.apply()
        }
    }

    fun snapshot(): String = synchronized(lock) { events.joinToString("\n") }
}
