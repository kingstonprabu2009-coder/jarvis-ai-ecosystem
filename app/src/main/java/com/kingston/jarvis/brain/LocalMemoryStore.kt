package com.kingston.jarvis.brain

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** App-private, local-only memory. No account identity, network, or cloud sync. */
object LocalMemoryStore {
    private const val PREFS = "jarvis_local_memory_v1"
    private const val KEY = "entries"
    private val lock = Any()

    data class Mutation(val success: Boolean, val message: String)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun privateMode(context: Context) = context.getSharedPreferences("jarvis_settings_v1", Context.MODE_PRIVATE).getBoolean("private_mode", false)

    fun list(context: Context, nowMs: Long = System.currentTimeMillis()): List<LocalMemoryEntry> = synchronized(lock) {
        val p = prefs(context)
        val raw = runCatching { JSONArray(p.getString(KEY, "[]") ?: "[]") }.getOrDefault(JSONArray())
        val loaded = (0 until raw.length()).mapNotNull { index ->
            val item = raw.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val text = LocalMemoryPolicy.sanitize(item.optString("text")) ?: return@mapNotNull null
            LocalMemoryEntry(id, text, item.optLong("created_at", 0L), item.optLong("updated_at", 0L))
        }
        val pruned = LocalMemoryPolicy.prune(loaded, nowMs)
        if (pruned != loaded) write(p, pruned)
        pruned
    }

    fun add(context: Context, raw: String, nowMs: Long = System.currentTimeMillis()): Mutation = synchronized(lock) {
        if (!LocalMemoryPolicy.canMutate(privateMode(context))) return Mutation(false, "Private Mode active · local memory is read-only.")
        val text = LocalMemoryPolicy.sanitize(raw) ?: return Mutation(false, "Memory note is empty, too long or contains sensitive identifiers/URLs; not saved.")
        val entries = list(context, nowMs)
        if (entries.any { it.text.equals(text, true) }) return Mutation(false, "This memory note already exists.")
        val entry = LocalMemoryEntry(UUID.randomUUID().toString(), text, nowMs, nowMs)
        if (!write(prefs(context), LocalMemoryPolicy.prune(entries + entry, nowMs))) return Mutation(false, "Local memory could not be saved; storage did not confirm the write.")
        Mutation(true, "Memory saved locally. It will expire after 180 days and is not synced.")
    }

    fun update(context: Context, id: String, raw: String, nowMs: Long = System.currentTimeMillis()): Mutation = synchronized(lock) {
        if (!LocalMemoryPolicy.canMutate(privateMode(context))) return Mutation(false, "Private Mode active · local memory is read-only.")
        val text = LocalMemoryPolicy.sanitize(raw) ?: return Mutation(false, "Memory note is empty, too long or contains sensitive identifiers/URLs; not saved.")
        val entries = list(context, nowMs)
        if (entries.none { it.id == id }) return Mutation(false, "Memory entry not found or expired.")
        if (entries.any { it.id != id && it.text.equals(text, true) }) return Mutation(false, "This memory note already exists.")
        val updated = entries.map { if (it.id == id) it.copy(text = text, updatedAtMs = nowMs) else it }
        if (!write(prefs(context), LocalMemoryPolicy.prune(updated, nowMs))) return Mutation(false, "Local memory update was not confirmed by storage.")
        Mutation(true, "Local memory updated.")
    }

    fun delete(context: Context, id: String): Mutation = synchronized(lock) {
        if (!LocalMemoryPolicy.canMutate(privateMode(context))) return Mutation(false, "Private Mode active · local memory is read-only.")
        val entries = list(context)
        val updated = entries.filterNot { it.id == id }
        if (updated.size == entries.size) return Mutation(false, "Memory entry not found.")
        if (!write(prefs(context), updated)) return Mutation(false, "Local memory delete was not confirmed by storage.")
        Mutation(true, "Local memory entry deleted.")
    }

    fun clear(context: Context): Mutation = synchronized(lock) {
        if (!LocalMemoryPolicy.canMutate(privateMode(context))) return Mutation(false, "Private Mode active · local memory is read-only.")
        val cleared = prefs(context).edit().remove(KEY).commit()
        Mutation(cleared, if (cleared) "All local memory entries cleared." else "Local memory clear was not confirmed by storage.")
    }

    private fun write(prefs: android.content.SharedPreferences, entries: List<LocalMemoryEntry>): Boolean {
        val json = JSONArray()
        entries.forEach { item ->
            json.put(JSONObject().put("id", item.id).put("text", item.text)
                .put("created_at", item.createdAtMs).put("updated_at", item.updatedAtMs))
        }
        return prefs.edit().putString(KEY, json.toString()).commit()
    }
}
