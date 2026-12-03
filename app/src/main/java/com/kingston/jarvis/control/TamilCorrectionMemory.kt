package com.kingston.jarvis.control

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** User-reviewed phrase corrections stored only in this app's private preferences. */
object TamilCorrectionMemory {
    private const val PREFS = "jarvis_tamil_correction_memory_v1"
    private const val KEY = "phrase_pairs"
    @Volatile private var preferences: SharedPreferences? = null

    fun initialize(context: Context) {
        if (preferences == null) synchronized(this) {
            if (preferences == null) preferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    fun apply(input: String): String {
        val key = input.trim().lowercase()
        if (key.isBlank()) return input
        return read().firstOrNull { it.first.lowercase() == key }?.second ?: input
    }

    fun save(heard: String, intended: String): Boolean {
        val left = heard.trim()
        val right = intended.trim()
        if (left.isBlank() || right.isBlank() || left == right) return false
        val values = read().filterNot { it.first.equals(left, true) }.toMutableList()
        values.add(0, left to right)
        val json = JSONArray()
        values.take(100).forEach { (a, b) -> json.put(JSONObject().put("heard", a).put("intended", b)) }
        preferences?.edit()?.putString(KEY, json.toString())?.apply() ?: return false
        return true
    }

    fun clear() { preferences?.edit()?.remove(KEY)?.apply() }
    fun entries(): List<Pair<String, String>> = read()

    private fun read(): List<Pair<String, String>> {
        val raw = preferences?.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val json = JSONArray(raw)
            (0 until json.length()).mapNotNull { index ->
                val row = json.optJSONObject(index) ?: return@mapNotNull null
                val heard = row.optString("heard").trim()
                val intended = row.optString("intended").trim()
                if (heard.isBlank() || intended.isBlank()) null else heard to intended
            }
        }.getOrDefault(emptyList())
    }
}
