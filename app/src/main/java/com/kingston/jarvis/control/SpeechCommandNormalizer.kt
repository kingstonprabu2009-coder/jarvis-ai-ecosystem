package com.kingston.jarvis.control

/**
 * Conservative offline ASR repair for high-confidence command phrases and app names.
 * It never uses fuzzy matching on arbitrary user content; uncertain speech remains unparsed.
 */
object SpeechCommandNormalizer {
    private val exactRepairs = listOf(
        Regex("""(?i)\binsta[ -]?gramm?\b""") to "Instagram",
        Regex("""(?i)\binsta grm\b""") to "Instagram",
        Regex("""(?i)\byou[ -]?tube\b""") to "YouTube",
        Regex("""(?i)\bspot ify\b""") to "Spotify",
        Regex("""(?i)\bspotfy\b""") to "Spotify",
        Regex("""(?i)\bsetings\b""") to "settings",
        Regex("""(?i)\bscrol down\b""") to "scroll down",
        Regex("""(?i)\bscroll doun\b""") to "scroll down",
        Regex("""(?i)\bscrol doun\b""") to "scroll down",
        Regex("""(?i)\bscrol up\b""") to "scroll up",
        Regex("""(?i)\bgo bak\b""") to "go back",
        Regex("""(?i)\bread dash board\b""") to "read dashboard",
        Regex("""(?i)\bjarvis\b""") to "Jarvis"
    )

    fun normalize(input: String): String {
        var value = input.trim()
            .replace(Regex("\\s+"), " ")
            .replace("ஜார்வே", "ஜார்விஸ்")
        exactRepairs.forEach { (pattern, replacement) -> value = pattern.replace(value, replacement) }
        // Common spoken Tamil imperative suffix; only strip it at the end of a command.
        value = value.replace(Regex("(?i)\\s+(?:pannu|pannunga|pannuda|pannitu)$"), "")
        return value.trim().trimEnd(',', '.', '!', '?')
    }
}
