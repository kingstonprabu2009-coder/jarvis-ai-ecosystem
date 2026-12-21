package com.kingston.jarvis.agent

import java.security.MessageDigest

/** Ephemeral Accessibility observation; never persisted. */
data class ScreenSnapshot(
    val ref: ScreenSnapshotRef,
    val visibleLabels: List<String>,
    val clickableLabels: List<String>,
    val semanticElements: List<ScreenSemanticElement> = emptyList()
)

enum class ScreenSemanticKind { HEADING, TEXT, ACTION, EDITABLE_FIELD, CHECKABLE_CONTROL, SCROLL_CONTAINER, IMAGE }

data class ScreenSemanticElement(val kind:ScreenSemanticKind,val label:String)

object ScreenSnapshotFingerprint {
    fun create(packageName: String, windowId: Int, labels: List<String>, clickable: List<String>, semanticElements:List<ScreenSemanticElement> = emptyList()): String {
        // Length-prefix every field so embedded delimiters cannot create collisions.
        val canonical = buildString {
            fun field(value: String) { append(value.length).append(':').append(value) }
            field(packageName)
            field(windowId.toString())
            field("LABELS")
            labels.forEach { field(it.trim()) }
            field("CLICKABLE")
            clickable.forEach { field(it.trim()) }
            field("SEMANTIC")
            semanticElements.forEach { field(it.kind.name);field(it.label.trim()) }
        }
        val bytes = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

/** Distinguishes platform click acceptance from an observable UI transition. */
enum class AgentTapOutcome { REJECTED, ACCEPTED_NO_VISIBLE_CHANGE, ACCEPTED_VISIBLE_CHANGE }
