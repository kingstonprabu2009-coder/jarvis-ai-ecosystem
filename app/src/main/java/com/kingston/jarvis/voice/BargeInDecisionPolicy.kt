package com.kingston.jarvis.voice

/** Snapshot of the phrase currently being rendered by TTS, read safely from the mic thread. */
data class TtsCaptureSnapshot(val active: Boolean = false, val startedAtMs: Long = 0L, val spokenText: String = "")

data class BargeInDecision(val accepted: Boolean, val reason: String, val msSinceTtsStart: Long, val voicedMs: Long, val partialChars: Int, val matchesOwnTts: Boolean)

/** Deterministic echo-resistant barge-in gate; this never changes transcript text. */
object BargeInDecisionPolicy {
    const val IGNORE_INITIAL_TTS_MS = 600L
    const val MIN_VOICED_MS = 400L
    const val MIN_PARTIAL_CHARS = 6

    fun evaluate(nowMs: Long, ttsStartedAtMs: Long, voicedMs: Long, partial: String, spokenText: String): BargeInDecision {
        val since = (nowMs - ttsStartedAtMs).coerceAtLeast(0L)
        val matches = matchesOwnTts(partial, spokenText)
        val chars = partial.trim().length
        val reason = when {
            ttsStartedAtMs <= 0L -> "no_tts_clock"
            since < IGNORE_INITIAL_TTS_MS -> "initial_tts_guard"
            voicedMs < MIN_VOICED_MS -> "insufficient_voiced_audio"
            chars < MIN_PARTIAL_CHARS -> "partial_too_short"
            matches -> "matches_own_tts"
            else -> "sustained_user_speech"
        }
        return BargeInDecision(reason == "sustained_user_speech", reason, since, voicedMs, chars, matches)
    }

    fun matchesOwnTts(partial: String, spokenText: String): Boolean {
        val candidate = normalize(partial)
        val spoken = normalize(spokenText)
        if (candidate.length < MIN_PARTIAL_CHARS || spoken.length < MIN_PARTIAL_CHARS) return false
        if (candidate in spoken || spoken in candidate) return true
        val low = (candidate.length - 1).coerceAtLeast(MIN_PARTIAL_CHARS)
        val high = candidate.length + 1
        for (size in low..high) {
            if (size > spoken.length) continue
            for (start in 0..(spoken.length - size)) {
                if (distanceAtMostOne(candidate, spoken.substring(start, start + size))) return true
            }
        }
        return false
    }

    private fun normalize(value: String): String = value.lowercase().filter { it.isLetterOrDigit() }

    private fun distanceAtMostOne(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0; var j = 0; var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) { i++; j++ } else {
                edits++; if (edits > 1) return false
                if (a.length > b.length) i++ else if (b.length > a.length) j++ else { i++; j++ }
            }
        }
        if (i < a.length || j < b.length) edits++
        return edits <= 1
    }
}
