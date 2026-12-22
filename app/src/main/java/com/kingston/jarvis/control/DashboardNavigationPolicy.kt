package com.kingston.jarvis.control

/** Offline allowlist: dashboard destinations first, then explicitly safe navigation labels only. */
object DashboardNavigationPolicy {
    private val dashboardLabels = listOf("dashboard", "insights", "analytics", "statistics", "professional dashboard", "account insights", "channel analytics", "business insights", "டாஷ்போர்டு", "டேஷ்போர்டு", "நுண்ணறிவு")
    private val navigationLabels = setOf("profile", "you", "menu", "more", "account", "home", "creator tools", "business tools", "professional tools", "profile tab", "you tab", "your channel", "channel", "studio", "சுயவிவரம்", "முகப்பு", "பட்டியல்", "மேலும்", "கணக்கு")
    private val forbiddenAction = Regex("(?i)(?:\\b(post|delete|follow|share|message|pay|send|confirm|buy|subscribe)\\b|பகிர்|அழி|அனுப்பு|செலுத்து|வாங்கு|பதிவிடு|பின்தொடர்)")

    fun isDashboardActionLabel(label: String): Boolean {
        val value = normalize(label)
        if (value.isEmpty() || forbiddenAction.containsMatchIn(value)) return false
        return dashboardLabels.any { value == it || value.startsWith("$it ") || value.endsWith(" $it") || value.contains("$it") }
    }

    fun hasDashboardHeading(visibleText: String): Boolean = visibleText.lineSequence()
        .map(::normalize).any { line -> line.isNotEmpty() && !forbiddenAction.containsMatchIn(line) && dashboardLabels.any { line == it || line.startsWith("$it ") || line.contains("$it") } }

    fun isNavigationLabel(label: String): Boolean = normalize(label) in navigationLabels

    private fun normalize(value: String): String = value.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()
}
