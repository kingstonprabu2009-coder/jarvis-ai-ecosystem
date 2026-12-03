package com.kingston.jarvis.voice

/** Groups mixed-language speech without rewriting the original token text. */
object SpeechLanguageSegmenter {
    enum class Kind { TAMIL, LATIN, NUMBER, URL, PUNCTUATION }
    data class Segment(val text: String, val kind: Kind)

    private val tokenPattern = Regex("https?://[^\\s]+|www\\.[^\\s]+|[\\p{L}\\p{M}]+(?:['’_-][\\p{L}\\p{M}]+)*|[0-9]+(?:[.,:/-][0-9]+)*%?|[^\\p{L}\\p{M}0-9\\s]+")

    fun segment(input: String): List<Segment> {
        val tokens = tokenPattern.findAll(input).map { match ->
            val token = match.value
            val kind = when {
                token.startsWith("http://", true) || token.startsWith("https://", true) || token.startsWith("www.", true) -> Kind.URL
                token.any { it in '\u0B80'..'\u0BFF' } -> Kind.TAMIL
                token.firstOrNull()?.isDigit() == true -> Kind.NUMBER
                token.all { !it.isLetterOrDigit() } -> Kind.PUNCTUATION
                else -> Kind.LATIN
            }
            Segment(token, kind)
        }.toList()
        if (tokens.isEmpty()) return emptyList()
        val output = mutableListOf<Segment>()
        tokens.forEach { token ->
            val previous = output.lastOrNull()
            if (previous != null && previous.kind == token.kind && token.kind !in setOf(Kind.NUMBER, Kind.URL, Kind.PUNCTUATION)) {
                output[output.lastIndex] = previous.copy(text = previous.text + " " + token.text)
            } else output += token
        }
        return output
    }
}
