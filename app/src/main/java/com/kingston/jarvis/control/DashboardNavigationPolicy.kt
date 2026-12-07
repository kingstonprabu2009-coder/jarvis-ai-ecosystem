package com.kingston.jarvis.control

/** Offline allowlist: dashboard destinations first, then explicitly safe navigation labels only. */
object DashboardNavigationPolicy {
    private val dashboardLabels = listOf("dashboard", "insights", "analytics", "statistics", "professional dashboard", "account insights", "channel analytics", "business insights")
    private val navigationLabels = setOf("profile", "you", "menu", "more", "account", "home", "creator tools", "business tools", "professional tools", "profile tab", "you tab", "your channel", "channel", "studio")
    private val forbiddenAction = Regex("\\b(post|delete|follow|share|message|pay|send|confirm|buy|subscribe)\\b")

    fun isDashboardActionLabel(label: String): Boolean {
        val value = normalize(label)
        if (value.isEmpty() || forbiddenAction.containsMatchIn(value)) return false
        return dashboardLabels.any { value == it || value.startsWith("$it ") || value.endsWith(" $it") || value.contains("$it") }
    }

    fun hasDashboardHeading(visibleText: String): Boolean = visibleText.lineSequence()
        .map(::normalize).any { line -> line.isNotEmpty() && !forbiddenAction.containsMatchIn(line) && dashboardLabels.any { line == it || line.startsWith("$it ") || line.contains("$it") } }

    fun isNavigationLabel(label: String): Boolean = normalize(label) in navigationLabels

    private fun normalize(value: String): String = value.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()
}
