package com.kingston.jarvis.control

import com.kingston.jarvis.voice.VoiceLexiconData
import kotlin.math.abs

/** Conservative, offline phonetic candidate generation used only when the utterance looks like a command. */
object TamilPhoneticCorrection {
    data class Candidate(val text: String, val distance: Int)

    private val commandHints = listOf(
        "open", "launch", "search", "play", "scroll", "back", "close", "next", "pause", "resume", "mute", "volume",
        "call", "message", "camera", "photo", "dashboard", "edit", "பண்ணு", "பண்ணேன்", "பண்றேன்", "பண்ணுங்க", "பண்ணுடா",
        "பண்ணிடு", "செய்", "செஞ்சிடு", "போடு", "போடுங்க", "தேடு", "திற", "மூடு", "நிறுத்து", "ஆரம்பி", "அனுப்பு",
        "எடு", "காட்டு", "சொல்லு", "படி", "அழி", "மாத்து", "ஏத்து", "குறை", "ஓபன்", "ப்ளே", "சர்ச்", "டாஷ்போர்டு",
        "pannu", "pannen", "panren", "pannunga", "pannuda", "pannidu", "panni", "sei", "seiyu", "senjidu",
        "podu", "podunga", "thedu", "thira", "moodu", "niruthu", "aarambi", "anuppu", "edu", "kaatu",
        "sollu", "padi", "azhi", "maathu", "ethu", "kurai", "start", "send", "take", "show", "tell", "read", "delete", "change", "increase", "decrease"
    )
    private val commandVocabulary = listOf(
        "கீழப்போ", "கேக்குதா", "கேட்குதா", "ஏக்குதா", "பண்ணு", "பண்ணேன்", "பண்றேன்", "பண்ணுங்க", "பண்ணுடா", "பண்ணிடு", "செய்", "செஞ்சிடு", "போடு", "போடுங்க",
        "தேடு", "திற", "மூடு", "நிறுத்து", "ஆரம்பி", "அனுப்பு", "எடு", "காட்டு", "சொல்லு", "படி", "அழி", "மாத்து", "ஏத்து", "குறை",
        "எடிட்டிங்", "சர்ச்", "ப்ளே", "சாங்", "சாங்க", "பாட்டு", "வீடியோ", "ஓபன்", "க்ளோஸ்", "நெக்ஸ்ட்", "பேக்", "மேல", "கீழ",
        "பாஸ்", "ரிச்யூம்", "மியூட்", "வால்யூம் அப்", "வால்யூம் டவுன்", "கால்", "மெசேஜ்", "போட்டோ", "கேமரா", "ஸ்டாப்", "டாஷ்போர்டு",
        "scroll down", "scroll up", "go back", "volume up", "volume down", "pause", "resume", "mute", "unmute", "next", "back", "close", "stop",
        "open", "search", "play", "song", "video", "edit", "dashboard", "call", "message", "photo", "camera", "YouTube", "WhatsApp",
        "Instagram", "CapCut", "Chrome", "Maps", "Camera", "Gallery", "Settings", "Phone", "Messages", "Spotify", "Telegram", "Facebook", "Gmail"
    )

    fun isCommandMode(input: String): Boolean {
        val value = input.lowercase().trim()
        val hasCommandCue = commandHints.any { cue ->
            Regex("(?:^|\\s)${Regex.escape(cue.lowercase())}(?:$|\\s)").containsMatchIn(value)
        }
        return hasCommandCue || value == "கீழப்பம்"
    }

    fun candidates(token: String): List<Candidate> {
        val words = vocabulary()
        if (words.any { it.equals(token, ignoreCase = true) }) return emptyList()
        val key = phoneticKey(token)
        if (key.isBlank()) return emptyList()
        return words.asSequence()
            .filter { it != token }
            .map { Candidate(it, distance(key, phoneticKey(it))) }
            .filter { it.distance <= maxDistance(key.length) }
            .sortedWith(compareBy<Candidate> { it.distance }.thenBy { it.text.length })
            .distinctBy { it.text.lowercase() }
            .take(4)
            .toList()
    }

    fun normalize(input: String): String {
        if (!isCommandMode(input)) return input
        var value = input
        // Verb inflection is only normalized in command context; ordinary Tamil speech is untouched.
        if (Regex("(?i)(?:open|launch|ஓபன்|திற).*(?:பண்ணேன்|பண்ணினேன்)$").containsMatchIn(value.trim())) {
            value = value.replace(Regex("(?:பண்ணேன்|பண்ணினேன்)$"), "பண்ணு")
        } else if (Regex("(?i)(?:open|launch|ஓபன்|திற).*(?:pannen|panninen)$").containsMatchIn(value.trim())) {
            value = value.replace(Regex("(?i)(?:pannen|panninen)$"), "pannu")
        }
        val matches = Regex("[\\p{L}\\p{M}]+(?:[0-9]+)?").findAll(value).toList()
        val queryStart = Regex("(?i)\\b(?:play|search(?:\\s+(?:for|video|web))?)\\b").find(value)?.range?.last?.plus(1)
        for (match in matches.asReversed()) {
            if (queryStart != null && match.range.first >= queryStart) continue // Preserve song/search query text verbatim.
            val token = match.value
            if (token.length < 4 || token.any { it in '0'..'9' }) continue
            val candidates = candidates(token)
            val best = candidates.firstOrNull() ?: continue
            val second = candidates.getOrNull(1)
            // Autocorrect only a clearly separated winner. Close/ambiguous candidates are left for confirmation.
            val unique = second == null || second.distance >= best.distance + 2
            if (best.distance <= 1 && unique) value = value.replaceRange(match.range, best.text)
        }
        return value
    }

    /** Unknown app + song intent is a low-confidence YouTube candidate, never an automatic action. */
    fun ambiguousSongSuggestion(input: String): String? {
        val lower = input.lowercase()
        val songIntent = listOf("song", "சாங்க", "சாங்", "பாட்டு", "பாடல்").any { lower.contains(it) }
        if (!songIntent) return null
        val knownApp = listOf("youtube", "you tube", "யூடியூப்", "spotify", "ஸ்பாட்டிஃபை").any { lower.contains(it) }
        if (knownApp) return null
        val hasUnresolvedTarget = lower.contains("ஐ") || lower.contains("unifi") || lower.contains("unify")
        return if (hasUnresolvedTarget) "YouTube-ல் இந்த song-ஐ தேடட்டுமா?" else null
    }

    private fun vocabulary(): List<String> = buildList {
        addAll(commandVocabulary)
        addAll(VoiceLexiconData.correctionRules().map { it.correct })
        addAll(VoiceLexiconData.appNames().keys)
        addAll(VoiceLexiconData.appNames().values)
        addAll(VoiceLexiconData.thunglishWords().keys)
        addAll(VoiceLexiconData.thunglishWords().values)
    }.filter { it.length >= 3 }.distinctBy { it.lowercase() }

    private fun maxDistance(length: Int): Int = if (length <= 5) 1 else 2

    private fun phoneticKey(value: String): String {
        val lower = value.lowercase()
        val reviewed = VoiceLexiconData.thunglishWords()[lower]
            ?: VoiceLexiconData.appNames()[lower]
            ?: VoiceLexiconData.correctionRules().firstOrNull { it.wrong.equals(value, ignoreCase = true) }?.correct
            ?: value
        if (reviewed.none { it in '\u0B80'..'\u0BFF' }) {
            return reviewed.lowercase()
                .replace("zh", "l").replace("ḻ", "l").replace("ḷ", "l")
                .replace("rr", "r").replace("ṟ", "r")
                .replace("ṇ", "n").replace("ṉ", "n").replace("nn", "n")
                .replace("v", "b").replace("w", "b")
                .replace("aa", "a").replace("ee", "e").replace("ii", "i")
                .replace("oo", "o").replace("uu", "u")
                .filter { it.isLetterOrDigit() }
        }
        return buildString {
            reviewed.lowercase().forEach { ch ->
                val mapped = when (ch) {
                    'ழ', 'ள' -> 'ல'
                    'ண', 'ன' -> 'ந'
                    'ற' -> 'ர'
                    'வ' -> 'ப'
                    'ங' -> 'க'
                    'ஆ' -> 'அ'
                    'ஈ' -> 'இ'
                    'ஊ' -> 'உ'
                    'ஏ' -> 'எ'
                    'ஓ' -> 'ஒ'
                    'ா' -> 'அ'
                    'ி', 'ீ' -> 'இ'
                    'ு', 'ூ' -> 'உ'
                    'ெ', 'ே' -> 'எ'
                    'ொ', 'ோ' -> 'ஒ'
                    'ஜ', 'ஷ', 'ஸ' -> 'ச'
                    'ஹ' -> 'க'
                    'ஃ' -> return@forEach
                    else -> ch
                }
                if (mapped != '்' && !mapped.isWhitespace() && mapped != '-' && mapped != '_') append(mapped)
            }
        }
    }

    private fun distance(a: String, b: String): Int {
        if (abs(a.length - b.length) > 2) return 3
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) current[j + 1] = minOf(
                current[j] + 1,
                previous[j + 1] + 1,
                previous[j] + if (a[i] == b[j]) 0 else 1
            )
            previous = current
        }
        return previous[b.length]
    }
}
