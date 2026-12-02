package com.kingston.jarvis.control

import com.kingston.jarvis.voice.VoiceLexiconData

/** Exact, reviewed ASR corrections. Unlisted Tamil sentences are returned byte-for-byte unchanged. */
object SpeechCommandNormalizer {
    private data class CompiledCorrection(val pattern: Regex, val replacement: String)

    @Volatile private var cachedRuleSource: List<VoiceLexiconData.Correction>? = null
    @Volatile private var cachedCompiledRules: List<CompiledCorrection> = emptyList()

    fun normalize(input: String): String = correctForDisplay(input)

    private fun compiledCorrectionRules(): List<CompiledCorrection> {
        val rules = VoiceLexiconData.correctionRules().filterNot { it.wakeWordOnly }
        if (cachedRuleSource == rules) return cachedCompiledRules
        return synchronized(this) {
            if (cachedRuleSource != rules) {
                cachedCompiledRules = rules.map { rule ->
                    val flags = if (rule.caseInsensitive) setOf(RegexOption.IGNORE_CASE) else emptySet()
                    CompiledCorrection(
                        Regex("(?<![\\p{L}\\p{M}])${Regex.escape(rule.wrong)}(?![\\p{L}\\p{M}])", flags),
                        rule.correct,
                    )
                }
                cachedRuleSource = rules
            }
            cachedCompiledRules
        }
    }

    fun correctForDisplay(input: String): String {
        var value = WakeWordNormalizer.normalize(input)
        compiledCorrectionRules().forEach { rule ->
            value = rule.pattern.replace(value, rule.replacement)
        }
        return value
    }

    /** Command-only canonicalization is separate from the visible YOU transcript. */
    fun normalizeCommand(input: String): String {
        var value = correctForDisplay(input).trim().replace(Regex("\\s+"), " ")
            .replace("யூடியூப்", "YouTube")
            .replace("யூ டியூப்", "YouTube")
            .replace("இன்ஸ்டாகிராம்", "Instagram")
            .replace("ஸ்பாட்டிஃபை", "Spotify")
            .replace("குரோம்", "Chrome")
            .replace("ஸ்க்ரோல் டவுன்", "scroll down")
            .replace("ஸ்க்ரோல் அப்", "scroll up")
            .replace("வால்யூம் அப்", "volume up")
            .replace("வால்யூம் டவுன்", "volume down")
            .replace("மியூட்", "mute")
            .replace("பேக் போ", "go back")
            .replace("டாஷ்போர்டு படி", "read dashboard")
            .replace("டாஷ் போர்டு படி", "read dashboard")
            .replace("ஓபன்", "open")
            .replace("திறந்து", "open")
            .replace("திற", "open")
            .replace(Regex("(?i)\\b(?:insta[ -]?gramm?|insta grm)\\b"), "Instagram")
            .replace(Regex("(?i)\\b(?:you[ -]?tub(?:e)?|u[ -]?tube|yu tube)\\b"), "YouTube")
            .replace(Regex("(?i)\\b(?:spot ify)\\b"), "Spotify")
            .replace(Regex("(?i)\\b(?:scrol down|scroll doun)\\b"), "scroll down")
            .replace(Regex("(?i)\\bscrol up\\b"), "scroll up")
            .replace(Regex("(?i)\\bread dash board\\b"), "read dashboard")
        value = value.replace(Regex("\\s+பண்ணு$"), " pannu")
            .replace(Regex("\\s+பண்ணுங்க$"), " pannunga")
        value = value.replace(Regex("(?i)\\s+(?:pannu|pannunga|pannuda|pannitu)$"), "")
        if (Regex("(?i)^(?:jarvis[, ]+)?(?:scroll down|scroll up|go back|volume up|volume down|mute|read dashboard)$").matches(value)) return value.trim()
        value = Regex("(?i)^(.*\\b(?:scroll down|scroll up|go back|volume up|volume down|mute|read dashboard)\\b)\\s+(?:please|now)$").replace(value, "$1")
        return value.trim().trimEnd(',', '.', '!', '?')
    }
}
