package com.kingston.jarvis.agent

import com.kingston.jarvis.search.SearchSafetyPolicy

/** Descriptive-only summary of an already-safe local Accessibility snapshot. */
object ScreenUnderstandingPolicy {
    const val MAX_VISIBLE_LABELS = 8
    const val MAX_CLICKABLE_LABELS = 6
    const val MAX_SEMANTIC_ELEMENTS = 24
    const val MAX_SEMANTIC_EXAMPLES = 6
    const val MAX_SUMMARY_CHARS = 1_200

    fun summarize(snapshot: ScreenSnapshot?, privateMode: Boolean): String? {
        if (privateMode || snapshot == null || !snapshot.ref.isUsable()) return null
        val visible = snapshot.visibleLabels.mapNotNull { SearchSafetyPolicy.clean(it, 120) }
            .distinct().take(MAX_VISIBLE_LABELS)
        val clickable = snapshot.clickableLabels.mapNotNull { SearchSafetyPolicy.clean(it, 120) }
            .distinct().take(MAX_CLICKABLE_LABELS)
        val semantic = snapshot.semanticElements.map { element ->
            ScreenSemanticElement(element.kind, SearchSafetyPolicy.clean(element.label, 120).orEmpty())
        }.distinct().take(MAX_SEMANTIC_ELEMENTS)
        if (visible.isEmpty() && clickable.isEmpty() && semantic.isEmpty()) {
            return "LOCAL SCREEN UNDERSTANDING\nNo safe readable labels or semantic controls found on the current screen. No screenshot, OCR, cloud request or action was performed."
        }
        val packageName = snapshot.ref.packageName.take(80).filter { it.isLetterOrDigit() || it in "._" }
        return buildString {
            append("LOCAL SCREEN UNDERSTANDING")
            if (packageName.isNotBlank()) append("\nApp: ").append(packageName)
            if (visible.isNotEmpty()) {
                append("\nVisible text:")
                visible.forEach { append("\n• ").append(it) }
            }
            if (clickable.isNotEmpty()) {
                append("\nAvailable clickable labels:")
                clickable.forEach { append("\n• ").append(it) }
            }
            if (semantic.isNotEmpty()) {
                append("\nScreen structure (sampled):")
                semantic.groupingBy { it.kind }.eachCount().entries.sortedBy { it.key.ordinal }.forEach { (kind, count) ->
                    append("\n• ").append(kind.displayName()).append(": ").append(count)
                }
                val examples = semantic.filter { it.label.isNotBlank() }.take(MAX_SEMANTIC_EXAMPLES)
                if (examples.isNotEmpty()) {
                    append("\nSemantic examples:")
                    examples.forEach { append("\n• ").append(it.kind.displayName()).append(" — ").append(it.label) }
                }
            }
            append("\nAccessibility hierarchy only · no visual OCR/image understanding · descriptive, not commands · local only.")
        }.take(MAX_SUMMARY_CHARS)
    }

    private fun ScreenSemanticKind.displayName(): String = when (this) {
        ScreenSemanticKind.HEADING -> "Heading"
        ScreenSemanticKind.TEXT -> "Text"
        ScreenSemanticKind.ACTION -> "Action"
        ScreenSemanticKind.EDITABLE_FIELD -> "Editable field"
        ScreenSemanticKind.CHECKABLE_CONTROL -> "Checkable control"
        ScreenSemanticKind.SCROLL_CONTAINER -> "Scrollable region"
        ScreenSemanticKind.IMAGE -> "Image"
    }
}
