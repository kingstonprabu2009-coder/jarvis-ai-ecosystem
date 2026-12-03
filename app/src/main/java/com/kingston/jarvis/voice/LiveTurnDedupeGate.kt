package com.kingston.jarvis.voice

/** Drops duplicate callbacks for one finalized audio capture, not genuine repeated speech. */
class LiveTurnDedupeGate(private val maxRemembered: Int = 64) {
    private val accepted = LinkedHashMap<String, Unit>()

    @Synchronized
    fun accept(transcript: String, speechEndAtMs: Long): Boolean {
        val normalized = transcript.trim().lowercase().replace(Regex("\\s+"), " ")
        if (normalized.isBlank() || speechEndAtMs <= 0L) return true
        val key = "$speechEndAtMs|$normalized"
        if (accepted.containsKey(key)) return false
        accepted[key] = Unit
        while (accepted.size > maxRemembered.coerceAtLeast(1)) {
            accepted.remove(accepted.keys.first())
        }
        return true
    }

    @Synchronized
    fun clear() = accepted.clear()
}
