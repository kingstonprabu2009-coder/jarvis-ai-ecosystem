package com.kingston.jarvis.voice

/** Converts the one reviewed lexicon into sherpa-onnx cjkchar hotword stream text. */
object SherpaHotwordText {
    fun forStreamingRecognizer(phrases: List<String> = VoiceLexiconData.sherpaHotwordPhrases()): String =
        phrases.mapNotNull(::encodePhrase).distinct().joinToString("/")

    private fun encodePhrase(value: String): String? {
        val phrase = value.trim().replace(Regex("[^\\p{L}\\p{M}\\s]"), " ")
        if (phrase.isBlank()) return null
        return phrase.split(Regex("\\s+")).filter { it.isNotBlank() }.joinToString(" ") { word ->
            word.codePoints().toArray().joinToString(" ") { codePoint -> String(Character.toChars(codePoint)) }
        }.takeIf { it.isNotBlank() }
    }
}
