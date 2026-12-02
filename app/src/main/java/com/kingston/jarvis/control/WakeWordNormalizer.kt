package com.kingston.jarvis.control

import com.kingston.jarvis.voice.VoiceLexiconData
import java.text.Normalizer

/** Fuzzy wake-word handling is deliberately limited to the first two transcript tokens. */
object WakeWordNormalizer {
    private val latinSeeds = setOf("jarvis", "dari", "zaris", "kami")

    fun normalize(input: String): String {
        val tokens = Regex("\\S+").findAll(input).toList()
        if (tokens.isEmpty()) return input
        val aliases = VoiceLexiconData.wakeWordAliases()
        val candidateIndex = when {
            matches(tokens[0].value, aliases) -> 0
            tokens.size > 1 && normalizeToken(tokens[0].value) in setOf("hey", "hi", "hello", "ஹேய்", "ஏய்", "டேய்", "ஹாய்", "ஹலோ") && matches(tokens[1].value, aliases) -> 1
            else -> -1
        }
        if (candidateIndex < 0) return input
        val token = tokens[candidateIndex]
        val leading = token.value.takeWhile { it in ",:;.!?" }
        val trailing = token.value.takeLastWhile { it in ",:;.!?" }
        return input.replaceRange(token.range, leading + "JARVIS" + trailing)
    }

    private fun matches(raw: String, aliases: List<VoiceLexiconData.WakeWordAlias>): Boolean {
        val value = normalizeToken(raw)
        if (value.isBlank()) return false
        // The complete Tamil spelling is correct speech, not a fuzzy alias for its truncated form.
        if (value == normalizeToken("ஜார்விஸ்")) return false
        val scopedCorrections = VoiceLexiconData.correctionRules().filter { it.wakeWordOnly }.map { normalizeToken(it.wrong) }
        val known = aliases.map { normalizeToken(it.word) }.toSet() + scopedCorrections + latinSeeds
        if (value in known) return true
        if (value.all { it.code < 128 }) return known.filter { it.all { c -> c.code < 128 } }.any { levenshtein(value, it) <= 1 }
        return known.filter { it.any { c -> c.code > 127 } }.any { levenshtein(value, it) <= 1 }
    }

    private fun normalizeToken(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFC)
        .lowercase().replace(Regex("^[,.:;!?]+|[,.:;!?]+$"), "")

    private fun levenshtein(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 1) return 2
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1, previous[j] + if (a[i] == b[j]) 0 else 1)
            previous = current
        }
        return previous[b.length]
    }
}
