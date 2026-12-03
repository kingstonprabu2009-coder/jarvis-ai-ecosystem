package com.kingston.jarvis.voice

/** Keeps engine names and internal lifecycle strings out of transcripts and spoken/UI replies. */
object SpeechStatusPolicy {
    const val COMPLETE = "Speech complete"
    const val CANCELLED = "Speech cancelled"
    const val UNAVAILABLE = "Speech output unavailable."

    fun userFacing(raw: String): String = when {
        raw.startsWith("Speaking", ignoreCase = true) -> COMPLETE
        raw.contains("stopped", ignoreCase = true) || raw.contains("cancel", ignoreCase = true) -> CANCELLED
        else -> UNAVAILABLE
    }
}
