package com.kingston.jarvis.voice

/** Splits a streamed brain reply at its first complete sentence for low-latency speech. */
object VoiceReplyChunker {
    fun firstCompleteSentence(text: String): String? {
        val boundary = Regex("(?<=[.!?。！？])(?:\\s+|$)").find(text) ?: return null
        val end = boundary.range.first
        return text.substring(0, end).trim().takeIf { it.isNotBlank() }
    }

    fun remainder(fullText: String, spokenFirstSentence: String): String =
        fullText.removePrefix(spokenFirstSentence).trim()
}
