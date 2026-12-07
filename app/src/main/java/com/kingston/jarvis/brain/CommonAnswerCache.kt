package com.kingston.jarvis.brain

import java.util.LinkedHashMap
import java.util.Locale

/** Process-memory-only cache for repeatable, non-personal general questions. Never persisted or uploaded. */
object CommonAnswerCache {
    private const val MAX_ENTRIES = 32
    private const val TTL_MS = 15 * 60 * 1000L
    private data class Entry(val answer: String, val savedAtMs: Long)
    private val entries = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {}

    private val dynamicOrSensitive = Regex("(?i)\\b(my|me|mine|i|you|your|we|our|today|tomorrow|now|current|latest|recent|weather|price|cost|stock|news|score|time|date|password|passcode|pin|otp|account|bank|upi|medical|health|medicine|address|phone|email)\\b|(?:^|\\s)(என்|என்னுடைய|எனது|எனக்கு|உன்|உங்கள்|உனது|உங்களுக்கு)(?:\\s|$)")
    private val sensitiveAnswer = Regex("(?i)\\b(password|passcode|pin|otp|secret|token|bearer|aadhaar|pan card|upi|bank|credit card|debit card|account number|medical|medicine|diagnosis|home address|phone number|email address)\\b")
    private val genericQuestion = Regex("(?i)^(?:(what is|what are|define|meaning of|explain|how does|how do)\\s+.{2,120}[?!.]?|.{2,120}(?:என்றால் என்ன|என்ன|யார்|எப்படி|ஏன்|எதற்கு|பற்றி|விளக்கம்)|.{2,120}\\b(?:enna|yaar|eppadi|yen|pathi)\\b.*)$")

    @Synchronized fun get(prompt: String, hasAttachments: Boolean = false, nowMs: Long = System.currentTimeMillis()): String? {
        val key = key(prompt) ?: return null
        if (hasAttachments) return null
        val entry = entries[key] ?: return null
        if (nowMs - entry.savedAtMs !in 0L..TTL_MS) { entries.remove(key); return null }
        return entry.answer
    }

    @Synchronized fun put(prompt: String, answer: String, hasAttachments: Boolean = false, nowMs: Long = System.currentTimeMillis()) {
        val key = key(prompt) ?: return
        if (hasAttachments || answer.isBlank() || answer.length > 1200 || sensitiveAnswer.containsMatchIn(answer) || Regex("\\b\\d{4,}\\b").containsMatchIn(answer) || answer.contains('@')) return
        entries[key] = Entry(answer.trim(), nowMs)
        while (entries.size > MAX_ENTRIES) entries.remove(entries.entries.first().key)
    }

    @Synchronized fun clearForTests() { entries.clear() }

    private fun key(prompt: String): String? {
        val value = prompt.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trimEnd('?', '.', '!')
        if (value.length !in 8..160 || dynamicOrSensitive.containsMatchIn(value)) return null
        if (value.any { it.isDigit() } || value.contains('@') || value.contains("http")) return null
        if (!genericQuestion.matches(value)) return null
        return value
    }
}
