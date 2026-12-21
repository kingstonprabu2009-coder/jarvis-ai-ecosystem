package com.kingston.jarvis.brain

import com.kingston.jarvis.search.SearchSafetyPolicy

/** Retention, privacy and sanitization rules for the user-entered local memory vault. */
data class LocalMemoryEntry(
    val id: String,
    val text: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

object LocalMemoryPolicy {
    const val MAX_ENTRIES = 100
    const val MAX_TEXT_CHARS = 500
    const val RETENTION_MS = 180L * 24L * 60L * 60L * 1000L
    private val urlLike = Regex("(?i)(https?://|www\\.)")

    fun sanitize(raw: String): String? {
        if (raw.length > MAX_TEXT_CHARS) return null
        val clean = SearchSafetyPolicy.clean(raw, MAX_TEXT_CHARS) ?: return null
        if (urlLike.containsMatchIn(clean)) return null
        return clean.takeIf { it.isNotBlank() && it.length <= MAX_TEXT_CHARS }
    }

    fun canMutate(privateMode: Boolean): Boolean = !privateMode
    fun canUseAsGenerationContext(privateMode: Boolean): Boolean = !privateMode

    fun isRetained(entry: LocalMemoryEntry, nowMs: Long): Boolean =
        entry.createdAtMs > 0L && entry.createdAtMs <= nowMs && nowMs - entry.createdAtMs <= RETENTION_MS &&
            entry.updatedAtMs in entry.createdAtMs..nowMs && entry.text.isNotBlank() && entry.text.length <= MAX_TEXT_CHARS

    fun prune(entries: List<LocalMemoryEntry>, nowMs: Long): List<LocalMemoryEntry> = entries
        .filter { isRetained(it, nowMs) }
        .sortedByDescending { it.updatedAtMs }
        .distinctBy { it.text.trim().lowercase() }
        .take(MAX_ENTRIES)
}
