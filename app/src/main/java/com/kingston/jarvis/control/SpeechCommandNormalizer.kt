package com.kingston.jarvis.control

import com.kingston.jarvis.voice.VoiceLexiconData

/** Exact, reviewed ASR corrections. Unlisted Tamil sentences are returned byte-for-byte unchanged. */
object SpeechCommandNormalizer {
    private data class CompiledCorrection(val pattern: Regex, val replacement: String, val wakeWordOnly: Boolean = false)

    @Volatile private var cachedRuleSource: List<VoiceLexiconData.Correction>? = null
    @Volatile private var cachedCompiledRules: List<CompiledCorrection> = emptyList()
    @Volatile private var cachedAsrRuleSource: List<VoiceLexiconData.Correction>? = null
    @Volatile private var cachedCompiledAsrRules: List<CompiledCorrection> = emptyList()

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

    private fun compiledAsrCorrectionRules(): List<CompiledCorrection> {
        val rules = VoiceLexiconData.correctionRules()
        if (cachedAsrRuleSource == rules) return cachedCompiledAsrRules
        return synchronized(this) {
            if (cachedAsrRuleSource != rules) {
                cachedCompiledAsrRules = rules.map { rule ->
                    val flags = if (rule.caseInsensitive) setOf(RegexOption.IGNORE_CASE) else emptySet()
                    CompiledCorrection(
                        Regex("(?<![\\p{L}\\p{M}])${Regex.escape(rule.wrong)}(?![\\p{L}\\p{M}])", flags),
                        rule.correct,
                        rule.wakeWordOnly,
                    )
                }
                cachedAsrRuleSource = rules
            }
            cachedCompiledAsrRules
        }
    }

    fun correctForDisplay(input: String): String {
        var value = WakeWordNormalizer.normalize(input)
        compiledCorrectionRules().forEach { rule ->
            value = rule.pattern.replace(value, rule.replacement)
        }
        return value
    }

    /** ASR/TTS keeps reviewed Tamil spellings; wake-word display canonicalization is separate. */
    fun correctAsrTranscript(input: String): String {
        val rules = compiledAsrCorrectionRules()
        var value = input
        // Ordinary lexical corrections remain global; wake-only corrections must stay prefix-scoped.
        rules.filterNot { it.wakeWordOnly }.forEach { rule ->
            value = rule.pattern.replace(value, rule.replacement)
        }
        val tokens = Regex("\\S+").findAll(value).toList()
        if (tokens.isEmpty()) return value
        val greetings = setOf("hey", "hi", "hello", "ஹேய்", "ஏய்", "டேய்", "ஹாய்", "ஹலோ")
        val first = tokens[0].value.trim(',', ':', ';', '.', '!', '?').lowercase()
        val candidateIndex = if (tokens.size > 1 && first in greetings) 1 else 0
        val candidate = tokens[candidateIndex]
        var correctedToken = candidate.value
        rules.filter { it.wakeWordOnly }.forEach { rule ->
            correctedToken = rule.pattern.replace(correctedToken, rule.replacement)
        }
        return value.replaceRange(candidate.range, correctedToken)
    }

    /** Command-only canonicalization is separate from the visible YOU transcript. */
    fun normalizeCommand(input: String): String {
        var value = FuzzyCommandIntentNormalizer.normalize(TamilPhoneticCorrection.normalize(correctForDisplay(TamilCorrectionMemory.apply(input)))).trim().replace(Regex("\\s+"), " ")
        // Strip only known conversational/device fillers in command mode, before app+verb parsing.
        val leadingFillers = Regex("(?i)^(?:(?:என்\\s+)?(?:போன்ல|போனில்|மொபைல்ல|மொபைலில்|phone[- ]?(?:la|ல)|mobile[- ]?(?:la|ல))|இப்போ|konjam|pls|please|ப்ளீஸ்)\\s+")
        while (leadingFillers.containsMatchIn(value)) value = leadingFillers.replaceFirst(value, "")
        value = value.replace(Regex("(?i)\\s+(?:pls|please|ப்ளீஸ்)$"), "").trim()
            .replace("யூடியூப்", "YouTube")
            .replace("யூ டியூப்", "YouTube")
            .replace("இன்ஸ்டாகிராம்", "Instagram")
            .replace("ஸ்பாட்டிஃபை", "Spotify")
            .replace("குரோம்", "Chrome")
            .replace("வாட்ஸ்அப்", "WhatsApp")
            .replace("வாட்ஸ் அப்", "WhatsApp")
            .replace("டெலிகிராம்", "Telegram")
            .replace("ஃபேஸ்புக்", "Facebook")
            .replace("ஜிமெயில்", "Gmail")
            .replace("கேப்கட்", "CapCut")
            .replace("இன்ஸ்டா", "Instagram")
            .replace("இந்த ஆப்", "current app")
            .replace("இந்த app", "current app")
            .replace(Regex("(?i)\\bindha app\\b"), "current app")
            .replace(Regex("(?i)\\bintha app\\b"), "current app")
            .replace(Regex("(?i)\\bthis app\\b"), "current app")
            .replace("மீஷோ", "Meesho")
            .replace("யூடியூப் ஸ்டுடியோ", "YouTube Studio")
            .replace(Regex("(?i)[- ]oda\\b"), " ")
            .replace("மேப்ஸ்", "Maps")
            .replace("கேமரா", "Camera")
            .replace("கேலரி", "Gallery")
            .replace("செட்டிங்ஸ்", "Settings")
            .replace("போன்", "Phone")
            .replace("மெசேஜஸ்", "Messages")
            .replace("டேஷ்போர்டு", "dashboard")
            .replace("டாஷ்போர்டு", "dashboard")
            .replace("காட்டுங்க", "show")
            .replace("காட்டு", "show")
            .replace("எடிட்டிங்", "editing")
            .replace("சர்ச்", "search")
            .replace("தேடு", "search")
            .replace("வீடியோ", "video")
            .replace("பாட்டு போடு", "play song")
            .replace("பாடல் போடு", "play song")
            .replace("ஸ்க்ரோல் டவுன்", "scroll down")
            .replace("ஸ்க்ரோல் அப்", "scroll up")
            .replace("வால்யூம் அப்", "volume up")
            .replace("வால்யூம் டவுன்", "volume down")
            .replace("மியூட்", "mute")
            .replace("பேக் போ", "go back")
            .replace("டாஷ்போர்டு படி", "read dashboard")
            .replace("டாஷ் போர்டு படி", "read dashboard")
            .replace("dashboard படி", "read dashboard")
            .replace("ஜார்விஸ் மூடு", "close jarvis")
            .replace("ஹோலோகிராம்", "hologram")
            .replace("பின்னால் போ", "go back")
            .replace("முகப்புக்கு போ", "home")
            // Exact standalone Tamil navigation/control words; longer phrases above keep precedence.
            .replace(Regex("^மூடு$"), "close jarvis")
            .replace(Regex("^பின்னால்$"), "back")
            .replace(Regex("^முகப்பு$"), "home")
            .replace(Regex("^நிறுத்து$"), "stop")
            .replace("கீழே உருட்டு", "scroll down")
            .replace("மேலே உருட்டு", "scroll up")
            .replace("இடப்பக்கம் நகர்த்து", "move left")
            .replace("வலப்பக்கம் நகர்த்து", "move right")
            .replace("மேலே நகர்த்து", "move up")
            .replace("கீழே நகர்த்து", "move down")
            .replace("ஓபன்", "open")
            .replace("திறந்தேன்", "open")
            .replace("திறந்துட்டேன்", "open")
            .replace("தொறந்தேன்", "open")
            .replace("திறந்து", "open")
            .replace("திற", "open")
            .replace(Regex("(?i)\\b(?:insta[ -]?gramm?|insta grm)\\b"), "Instagram")
            .replace(Regex("(?i)\\binsta(?=\\s+open\\b)"), "Instagram")
            .replace(Regex("(?i)\\b(?:you[ -]?tub(?:e)?|u[ -]?tube|yu tube)\\b"), "YouTube")
            .replace(Regex("(?i)\\b(?:spot ify)\\b"), "Spotify")
            .replace(Regex("(?i)\\b(?:scrol down|scroll doun)\\b"), "scroll down")
            .replace(Regex("(?i)\\bscrol up\\b"), "scroll up")
            .replace(Regex("(?i)\\bread dash board\\b"), "read dashboard")
        value = value.replace(Regex("\\s+பண்ணு$"), " pannu")
            .replace(Regex("\\s+பண்ணுங்க$"), " pannunga")
        value = value.replace(Regex("(?i)\\s+(?:pannu|pannunga|pannuda|pannitu|pannen|panninen|pannitten|panniten|pannivitten|panniட்டேன்|panniவிட்டேன்|panniனேன்|panren|பண்ணு|பண்ணுங்க|பண்ணி|பண்ணேன்|பண்ணினேன்|பண்ணிட்டேன்|பண்ணிவிட்டேன்|பண்றேன்|பண்ணிடு|செய்தேன்)$"), "")
            .replace(Regex("(?i)\\s+(?:thora|thira|thura|thorandhu|thirandhu)$"), " open")
            .replace(Regex("\\s+(?:திறந்தேன்|திறந்துட்டேன்|தொறந்தேன்)$"), " open")
        if (Regex("(?i)^(?:jarvis[, ]+)?(?:scroll down|scroll up|go back|volume up|volume down|mute|read dashboard)$").matches(value)) return value.trim()
        value = Regex("(?i)^(.*\\b(?:scroll down|scroll up|go back|volume up|volume down|mute|read dashboard)\\b)\\s+(?:please|now)$").replace(value, "$1")
        return value.trim().trimEnd(',', '.', '!', '?')
    }
}
