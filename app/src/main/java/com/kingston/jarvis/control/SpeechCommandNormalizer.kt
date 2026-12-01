package com.kingston.jarvis.control

/**
 * Conservative offline ASR repair for high-confidence command phrases and app names.
 * It never uses fuzzy matching on arbitrary user content; uncertain speech remains unparsed.
 */
object SpeechCommandNormalizer {
    private val exactRepairs = listOf(
        // App-name repairs are deliberately bounded to a small, explicit lexicon.
        // Never fuzzy-match arbitrary words into an app or an executable command.
        Regex("""(?i)\b(?:insta[ -]?gramm?|insta grm|instgram|instagarm)\b""") to "Instagram",
        Regex("""(?i)\b(?:you[ -]?tube|u[ -]?tube|youtub|you tub|yu tube)\b""") to "YouTube",
        Regex("""(?i)\b(?:spotify|spot ify|spotfy|spotif)\b""") to "Spotify",
        Regex("""(?i)\b(?:chrome|chrom|chorme)\b""") to "Chrome",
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
            // Tamil-script app/action words are normalized only in known command phrases.
            .replace("யூடியூப்", "YouTube")
            .replace("யூ டியூப்", "YouTube")
            .replace("இன்ஸ்டாகிராம்", "Instagram")
            .replace("ஸ்பாட்டிஃபை", "Spotify")
            .replace("குரோம்", "Chrome")
            .replace("ஸ்க்ரோல் டவுன்", "scroll down")
            .replace("ஸ்க்ரோல் அப்", "scroll up")
            .replace("வால்யூம் அப்", "volume up")
            .replace("மியூட்", "mute")
            .replace("பேக் போ", "go back")
            .replace("டாஷ்போர்டு படி", "read dashboard")
            .replace("ஓபன்", "open")
            .replace("திறந்து", "open")
            .replace("திற", "open")
            .replace(Regex("\\s+பண்ணு$"), " pannu")
            .replace(Regex("\\s+பண்ணுங்க$"), " pannunga")
        exactRepairs.forEach { (pattern, replacement) -> value = pattern.replace(value, replacement) }
        // Common spoken Tamil imperative suffix and polite fillers on known commands only.
        value = value.replace(Regex("(?i)\\s+(?:pannu|pannunga|pannuda|pannitu)$"), "")
        if (Regex("(?i)^(?:jarvis[, ]+)?(?:scroll down|scroll up|go back|volume up|mute|read dashboard)$").matches(value)) return value.trim()
        value = Regex("(?i)^(.*\\b(?:scroll down|scroll up|go back|volume up|mute|read dashboard)\\b)\\s+(?:please|now)$").replace(value, "$1")
        return value.trim().trimEnd(',', '.', '!', '?')
    }
}
