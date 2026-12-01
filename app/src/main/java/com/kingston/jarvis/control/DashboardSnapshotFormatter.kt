package com.kingston.jarvis.control

/** Formats only accessibility-exposed values; it never fills missing labels or predicts metrics. */
object DashboardSnapshotFormatter {
    fun format(appPackage: String, firstRead: String, secondRead: String, readAt: String): String {
        if (firstRead != secondRead) {
            return "Dashboard read not verified: two Accessibility reads differed. No numbers will be reported; repeat when the screen is stable."
        }
        val dateRange = Regex("(?i)(last\\s+\\d+\\s+(?:days?|weeks?|months?)|past\\s+\\d+\\s+(?:days?|weeks?|months?)|(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\\s+\\d{1,2}\\s*[-–]\\s*(?:(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\\s+)?\\d{1,2}(?:,\\s*\\d{4})?)")
            .find(firstRead)?.value ?: "not exposed on this screen"
        val lines = firstRead.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return buildString {
            append("READ-ONLY DASHBOARD SNAPSHOT\n")
            append("App package: ").append(appPackage).append('\n')
            append("Read at (device local time): ").append(readAt).append('\n')
            append("Verification: two identical Accessibility reads\n")
            append("Date range shown: ").append(dateRange).append('\n')
            append("Scope: labels and values exposed in the current Accessibility tree only; off-screen sections are not claimed as read. Scroll to another section and repeat if needed.\n")
            append("Visible labels and values:\n")
            lines.forEach { append("• ").append(it).append('\n') }
        }.take(12000)
    }
}
