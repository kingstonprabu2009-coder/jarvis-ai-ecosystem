package com.kingston.jarvis.voice

import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Deterministic, offline fast paths. Anything ambiguous is sent to the cloud instead. */
object LocalCommandRouter {
    private val arithmetic = Regex(
        "^\\s*(?:(?:what(?:'s| is)|calculate|solve)\\s+)?(-?\\d+(?:\\.\\d+)?)\\s*([+×x*/-])\\s*(-?\\d+(?:\\.\\d+)?)\\s*[?=]*\\s*$",
        RegexOption.IGNORE_CASE
    )

    fun answer(prompt: String, now: LocalDateTime = LocalDateTime.now()): String? {
        val input = prompt.trim()
        if (input.isEmpty()) return null
        // "Jarvis" remains ordinary speech; this only permits it as a conversational prefix to a supported local command.
        val commandText = input.replace(Regex("(?i)^jarvis[, ]+"), "").trim()
        if (commandText.isEmpty()) return null
        val math = arithmetic.matchEntire(commandText)
        if (math != null) {
            val left = math.groupValues[1].toBigDecimalOrNull() ?: return null
            val right = math.groupValues[3].toBigDecimalOrNull() ?: return null
            val result = runCatching {
                when (math.groupValues[2].lowercase(Locale.ROOT)) {
                    "+" -> left.add(right)
                    "-" -> left.subtract(right)
                    "*", "x", "×" -> left.multiply(right)
                    "/" -> if (right.compareTo(BigDecimal.ZERO) == 0) null else left.divide(right, MathContext.DECIMAL64)
                    else -> null
                }
            }.getOrNull() ?: return if (math.groupValues[2] == "/" && right.compareTo(BigDecimal.ZERO) == 0) "பூஜ்ஜியத்தால் வகுக்க முடியாது." else null
            return "பதில் ${result.stripTrailingZeros().toPlainString()}."
        }

        val lower = commandText.lowercase(Locale.ROOT).trim().trimEnd('?', '.', '!')
        // Hearing checks are answered entirely on-device; tolerate common Tamil ASR variants.
        val hearingKey = lower.replace(Regex("[\\s,;:]+"), "")
        if (hearingKey in setOf(
                "கேக்குதா", "ஏக்குதா", "செய்யுதா", "கேட்குதா", "கேட்குதா", "கேக்குதா",
                "kekkudha", "kekkudhaa", "kekkutha", "kekkuthaa", "kekudha", "kekudhaa",
                "ketkudha", "ketkudhaa", "can you hear me", "canyouhearme"
            )) return "ஆமா, கேக்குது."
        val asksTime = lower in setOf("time", "what time", "what time is it", "time now", "current time", "neram", "neram enna", "mani", "mani enna") || lower.contains("நேரம்") || lower.contains("மணி")
        if (asksTime) return "இப்போது நேரம் ${now.format(DateTimeFormatter.ofPattern("HH:mm"))}."

        val asksTomorrow = lower in setOf("tomorrow", "naalaiku", "tomorrow date", "naalaiku date") || (lower.contains("நாளை") && lower.contains("தேதி"))
        val asksDate = asksTomorrow || lower in setOf("date", "today", "innaiku", "indru", "today date", "date today", "what is the date", "what's the date", "what is today's date") || lower.contains("தேதி") || lower == "இன்று"
        if (asksDate) {
            val date = if (asksTomorrow) now.toLocalDate().plusDays(1) else now.toLocalDate()
            return "${if (asksTomorrow) "நாளைய" else "இன்றைய"} தேதி ${date.dayOfMonth} ${date.monthValue} ${date.year}."
        }
        return null
    }
}
