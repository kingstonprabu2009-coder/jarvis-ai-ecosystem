package com.kingston.jarvis.control

/** User approval is mandatory before a learned phrase can enter the active correction memory. */
object DailyImprovementApprovalPolicy {
    fun canPromote(stagedCount: Int, privateMode: Boolean, explicitlyApproved: Boolean): Boolean =
        stagedCount > 0 && !privateMode && explicitlyApproved

    fun canApply(heard: String, intended: String, privateMode: Boolean): Boolean {
        if (privateMode) return false
        // The heard side may contain an ASR near-match such as "cap call"; the intended
        // side must not itself be an action requiring confirmation. This avoids blocking
        // benign speech corrections while preventing an approval from learning a command.
        val safeHeard = safePhrase(heard, allowActionWords = true) ?: return false
        val safeIntended = safePhrase(intended, allowActionWords = false) ?: return false
        return safeHeard.isNotBlank() && safeIntended.isNotBlank() &&
            !safeHeard.equals(safeIntended, ignoreCase = true)
    }

    private fun safePhrase(phrase: String, allowActionWords: Boolean): String? {
        val value = phrase.trim().replace(Regex("\\s+"), " ")
        if (value.isBlank() || value.length > 120 || value.split(' ').size > 16) return null
        if (com.kingston.jarvis.security.SafetyPolicy.isFinancialIntent(value) ||
            com.kingston.jarvis.security.SafetyPolicy.isRestrictedIntent(value) ||
            (!allowActionWords && com.kingston.jarvis.security.SafetyPolicy.requiresConfirmation(value))) return null
        if (Regex("(?i)(password|passcode|\\bpin\\b|\\botp\\b|secret|token|bearer|aadhaar|pan card|upi|bank|credit card|debit card|account number|medical|medicine|diagnosis|home address)").containsMatchIn(value)) return null
        if (Regex("(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}").containsMatchIn(value)) return null
        if (Regex("https?://|www\\.").containsMatchIn(value)) return null
        if (Regex("(?:\\+?\\d[\\d -]{8,}\\d)").containsMatchIn(value)) return null
        if (Regex("\\b\\d{4,}\\b").containsMatchIn(value)) return null
        return value
    }
}
