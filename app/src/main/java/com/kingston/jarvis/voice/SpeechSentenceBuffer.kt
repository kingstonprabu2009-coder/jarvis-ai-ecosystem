package com.kingston.jarvis.voice

/** Buffers streamed model tokens until a complete speakable sentence is available. */
class SpeechSentenceBuffer(private val maxSentenceChars: Int = 260) {
    private val pending = StringBuilder()
    @Synchronized fun append(chunk: String): List<String> {
        if (chunk.isNotEmpty()) pending.append(chunk)
        return drain(flush = false)
    }
    @Synchronized fun finish(): List<String> = drain(flush = true)
    private fun drain(flush: Boolean): List<String> {
        val ready = mutableListOf<String>()
        while (pending.isNotEmpty()) {
            val text = pending.toString()
            var boundary = -1
            for (index in text.indices) {
                if (text[index] in ".!?।" && (index == text.lastIndex || text[index + 1].isWhitespace())) { boundary = index; break }
            }
            if (boundary < 0 && text.length > maxSentenceChars) {
                val space = text.lastIndexOf(' ', maxSentenceChars)
                boundary = if (space > 0) space - 1 else maxSentenceChars - 1
            }
            if (boundary < 0) break
            val sentence = text.substring(0, boundary + 1).trim()
            if (sentence.isNotEmpty()) ready += sentence
            pending.delete(0, boundary + 1)
            while (pending.isNotEmpty() && pending[0].isWhitespace()) pending.deleteCharAt(0)
        }
        if (flush && pending.isNotBlank()) ready += pending.toString().trim()
        if (flush) pending.setLength(0)
        return ready
    }
}
