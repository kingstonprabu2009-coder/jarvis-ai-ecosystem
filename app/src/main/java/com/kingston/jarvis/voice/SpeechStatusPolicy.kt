package com.kingston.jarvis.voice

/** Maps provider lifecycle details to short, provider-neutral UI status. */
object SpeechStatusPolicy {
    const val COMPLETE = "Speech complete"
    const val CANCELLED = "Speech cancelled"
    const val UNAVAILABLE = "Speech output unavailable."

    fun userFacing(raw: String): String = when {
        raw.contains("complete", ignoreCase = true) || raw.startsWith("Speaking", ignoreCase = true) -> COMPLETE
        raw.contains("stopped", ignoreCase = true) || raw.contains("cancel", ignoreCase = true) -> CANCELLED
        else -> UNAVAILABLE
    }
}
