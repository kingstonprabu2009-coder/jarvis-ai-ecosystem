package com.kingston.jarvis.voice

/** Keeps display/subtitle text untouched and prepares a clean, Tamil-script TTS-only string. */
object TamilSpeechText {
    /** Corrects the common Tamil ASR rendering of the product name before commands/history are handled. */
    fun normalizeAsrTranscript(input:String):String = com.kingston.jarvis.control.SpeechCommandNormalizer.correctAsrTranscript(input)

    /** Public token helpers for the multilingual router; display/subtitle text is never modified. */
    fun isTamilTransliteration(token: String): Boolean = VoiceLexiconData.thunglishWords().containsKey(token.lowercase().trim())
    fun toTamilToken(token: String): String = VoiceLexiconData.thunglishWords()[token.lowercase().trim()] ?: token

    // Explicit readings for names and technical terms commonly spoken by JARVIS.
    // Unknown words are not silently guessed; extend this reviewed lexicon from pronunciation tests.
    private val smallNumbers = arrayOf("பூஜ்ஜியம்", "ஒன்று", "இரண்டு", "மூன்று", "நான்கு", "ஐந்து", "ஆறு", "ஏழு", "எட்டு", "ஒன்பது")
    private val tens = arrayOf("", "பத்து", "இருபது", "முப்பது", "நாற்பது", "ஐம்பது", "அறுபது", "எழுபது", "எண்பது", "தொண்ணூறு")
    private val teens = arrayOf("பத்து", "பதினொன்று", "பன்னிரண்டு", "பதின்மூன்று", "பதினான்கு", "பதினைந்து", "பதினாறு", "பதினேழு", "பதினெட்டு", "பத்தொன்பது")
    private val units = arrayOf("", "ஒன்று", "இரண்டு", "மூன்று", "நான்கு", "ஐந்து", "ஆறு", "ஏழு", "எட்டு", "ஒன்பது")

    fun forSpeech(input: String): String {
        // Exact reviewed lexicon tokens must be resolved before number/acronym cleanup.
        // This also guarantees the single-word lexicon review corpus uses the same readings.
        val directToken = input.trim()
        val directKey = directToken.lowercase().trim('.', ',', '!', '?', ';', ':', '\'', '’', '/')
        val directReading = VoiceLexiconData.thunglishWords()[directKey]
            ?: VoiceLexiconData.englishPronunciations()[directKey]
            ?: VoiceLexiconData.appNames()[directKey]
        if (directReading != null) {
            val punctuation = directToken.takeLastWhile { it in ".,!?:;/'’" }
            return directReading + punctuation
        }
        var text = input
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("\\[[^\\]]*\\]"), " ")
            .replace(Regex("\\{[^}]*\\}"), " ")
            .replace(Regex("https?://\\S+|www\\.\\S+"), " ")
            .replace(Regex("[\\uD800-\\uDBFF][\\uDC00-\\uDFFF]"), " ")
        // Resolve complete reviewed alphanumeric tokens before number/acronym expansion.
        // Otherwise a token such as sha256 is split into "sha" + "256" before its exact
        // lexicon entry can match, leaking Latin text into the single Piper voice.
        val reviewedWords = VoiceLexiconData.thunglishWords() + VoiceLexiconData.englishPronunciations() + VoiceLexiconData.appNames()
        text = text.replace(Regex("[\\p{L}\\p{M}][\\p{L}\\p{M}0-9]*")) { token ->
            reviewedWords[token.value.lowercase()] ?: token.value
        }
        text = text.replace(Regex("₹\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)")) {
            val amount = it.groupValues[1].replace(",", "").split(".")
            val rupees = numberWords(amount[0].toLongOrNull() ?: 0L)
            if (amount.size == 2) "$rupees ரூபாய் ${numberWords(amount[1].toLongOrNull() ?: 0L)} பைசா" else "$rupees ரூபாய்"
        }
        text = text.replace(Regex("\\b([0-9]{1,2}):([0-9]{2})\\b")) { "${numberWords(it.groupValues[1].toLong())} மணி ${numberWords(it.groupValues[2].toLong())}" }
        text = text.replace(Regex("\\b([0-9]+)%")) { "${numberWords(it.groupValues[1].toLong())} சதவீதம்" }
        text = text.replace(Regex("\\b([0-9]+)\\.([0-9]+)\\b")) { "${numberWords(it.groupValues[1].toLong())} புள்ளி ${numberWords(it.groupValues[2].toLong())}" }
        text = text.replace(Regex("\\b[0-9]+\\b")) { numberWords(it.value.toLongOrNull() ?: 0L) }
        text = text.replace(Regex("\\b[A-Z]{2,5}\\b")) { token ->
            val key = token.value.lowercase()
            VoiceLexiconData.englishPronunciations()[key] ?: VoiceLexiconData.appNames()[key] ?: run {
                val letters = mapOf('A' to "ஏ", 'B' to "பி", 'C' to "சி", 'D' to "டி", 'E' to "ஈ", 'F' to "எஃப்", 'G' to "ஜி", 'H' to "எச்", 'I' to "ஐ", 'J' to "ஜே", 'K' to "கே", 'L' to "எல்", 'M' to "எம்", 'N' to "என்", 'O' to "ஓ", 'P' to "பி", 'Q' to "க்யூ", 'R' to "ஆர்", 'S' to "எஸ்", 'T' to "டி", 'U' to "யூ", 'V' to "வி", 'W' to "டபிள்யூ", 'X' to "எக்ஸ்", 'Y' to "வை", 'Z' to "ஸெட்")
                token.value.mapNotNull { letters[it] }.joinToString(" ")
            }
        }
        text = text.replace(Regex("[^\\p{L}\\p{M}\\s.,!?;:]"), " ")
        text = text.split(Regex("\\s+")).filter { it.isNotBlank() }.joinToString(" ") { token ->
            val key = token.lowercase().trim('.', ',', '!', '?', ';', ':', '\'', '’', '/')
            val mapped = VoiceLexiconData.thunglishWords()[key] ?: VoiceLexiconData.englishPronunciations()[key] ?: VoiceLexiconData.appNames()[key]
            if (mapped == null) token else token.replace(Regex("^[.,!?;:'’/]+|[.,!?;:'’/]+$"), "")
                .let { mapped + token.takeLastWhile { c -> c in ".,!?:;/'’" } }
        }.replace(Regex("\\s+([.,!?;:])"), "$1").trim()
        return text
    }

    private fun numberWords(value: Long): String {
        if (value < 0) return "மைனஸ் ${numberWords(-value)}"
        if (value < 10) return smallNumbers[value.toInt()]
        if (value < 20) return teens[(value - 10).toInt()]
        if (value < 100) {
            val ten = value / 10
            val unit = value % 10
            return if (unit == 0L) tens[ten.toInt()] else "${tens[ten.toInt()]} ${units[unit.toInt()]}"
        }
        if (value < 1000) {
            val hundred = when (value / 100) { 1L -> "நூறு"; 2L -> "இருநூறு"; 3L -> "முந்நூறு"; 4L -> "நானூறு"; 5L -> "ஐநூறு"; 6L -> "அறுநூறு"; 7L -> "எழுநூறு"; 8L -> "எண்ணூறு"; else -> "ஒன்பதுநூறு" }
            return hundred + if (value % 100 == 0L) "" else " ${numberWords(value % 100)}"
        }
        if (value < 100000) return "${numberWords(value / 1000)} ஆயிரம்" + if (value % 1000 == 0L) "" else " ${numberWords(value % 1000)}"
        if (value < 10000000) return "${numberWords(value / 100000)} லட்சம்" + if (value % 100000 == 0L) "" else " ${numberWords(value % 100000)}"
        return value.toString().mapNotNull { it.digitToIntOrNull()?.let { digit -> smallNumbers[digit] } }.joinToString(" ")
    }
}
