package com.kingston.jarvis.control

/** Keeps floating answer cards limited to JARVIS's own short-lived reply text. */
object HologramVoiceAnswerPolicy {
    const val MAX_CHARS = 700
    private val email = Regex("\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b", RegexOption.IGNORE_CASE)
    private val phone = Regex("(?<!\\d)(?:\\+?\\d{1,3}[ .-]?)?(?:\\d[ .-]?){9,12}(?!\\d)")
    private val credential = Regex("(?i)\\b(?:password|passcode|otp|one.time.code|api[_-]?key|access[_-]?token|secret)\\b")

    fun displayText(answer: String, hudRunning: Boolean, sensitiveScreen: Boolean): String? {
        if (!hudRunning || sensitiveScreen) return null
        val normalized = answer.replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (normalized.isBlank() || email.containsMatchIn(normalized) || phone.containsMatchIn(normalized) || credential.containsMatchIn(normalized)) return null
        return normalized.take(MAX_CHARS)
    }
}
