package com.kingston.jarvis.agent

import com.kingston.jarvis.search.SearchSafetyPolicy

/** Local-only, bounded explanation of the already-redacted Accessibility snapshot. */
data class ScreenUnderstandingSummary(
    val appLabel: String,
    val visibleLabels: List<String>,
    val clickableLabels: List<String>,
    val text: String,
)

object ScreenUnderstandingPolicy {
    const val MAX_VISIBLE_LABELS = 10
    const val MAX_CLICKABLE_LABELS = 8
    const val MAX_LABEL_CHARS = 120
    const val MAX_SUMMARY_CHARS = 900

    fun summarize(snapshot: ScreenSnapshot): ScreenUnderstandingSummary {
        if (!snapshot.ref.isUsable()) {
            val message = "Screen snapshot is invalid; no screen details were read."
            return ScreenUnderstandingSummary("unknown", emptyList(), emptyList(), message)
        }
        val visible = snapshot.visibleLabels.mapNotNull { SearchSafetyPolicy.clean(it, MAX_LABEL_CHARS) }
            .distinct().take(MAX_VISIBLE_LABELS)
        val actions = snapshot.clickableLabels.mapNotNull { SearchSafetyPolicy.clean(it, MAX_LABEL_CHARS) }
            .distinct().take(MAX_CLICKABLE_LABELS)
        val appLabel = snapshot.ref.packageName.substringAfterLast('.').replace('_', ' ').replace('-', ' ').take(48)
            .ifBlank { "current app" }
        val text = buildString {
            append("Screen app: $appLabel.")
            if (visible.isEmpty()) append(" Android Accessibility did not expose safe readable text on this screen.")
            else append(" Visible text: ${visible.joinToString("; ")}.")
            if (actions.isNotEmpty()) append(" Available actions: ${actions.joinToString("; ")}.")
            append(" Local Accessibility summary only; no screenshot or cloud upload.")
        }.take(MAX_SUMMARY_CHARS)
        return ScreenUnderstandingSummary(appLabel, visible, actions, text)
    }
}
