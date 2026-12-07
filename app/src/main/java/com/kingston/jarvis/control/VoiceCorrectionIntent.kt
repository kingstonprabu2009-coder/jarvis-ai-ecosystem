package com.kingston.jarvis.control

/** Extracts an explicit user correction; it never guesses the intended phrase. */
object VoiceCorrectionIntent {
    fun parse(input: String): String? {
        val value = SpeechCommandNormalizer.correctForDisplay(input).trim()
        val patterns = listOf(
            Regex("(?i)^(?:illa|illai|illa jarvis|no)\\s*[,,:-]?\\s+(?:naan\\s+)?(?:sonnadhu|sonnen|naan sonnadhu)\\s*[:,-]?\\s*(.+)$"),
            Regex("(?i)^(?:no|illa|illai)\\s*[,,:-]?\\s*(?:i meant|i said|what i said was)\\s*[:,-]?\\s*(.+)$"),
            Regex("(?i)^(?:i meant|what i said was|i said)\\s*[:,-]?\\s+(.+)$"),
            Regex("^இல்லை\\s*(?:நான்\\s*)?சொன்னது\\s*[:：,-]?\\s*(.+)$")
        )
        return patterns.firstNotNullOfOrNull { it.find(value)?.groupValues?.getOrNull(1)?.trim() }
            ?.takeIf { it.isNotBlank() && it.length <= 180 }
    }
}
