package com.kingston.jarvis.agent

import java.security.MessageDigest

/** Immutable, redacted accessibility observation. Never stores raw screen text. */
data class ScreenSnapshot(
    val ref: ScreenSnapshotRef,
    val visibleLabels: List<String>,
    val clickableLabels: List<String>
)

object ScreenSnapshotFingerprint {
    fun create(packageName: String, windowId: Int, labels: List<String>, clickable: List<String>): String {
        // Length-prefix every field so embedded delimiters cannot create collisions.
        val canonical = buildString {
            fun field(value: String) { append(value.length).append(':').append(value) }
            field(packageName)
            field(windowId.toString())
            field("LABELS")
            labels.forEach { field(it.trim()) }
            field("CLICKABLE")
            clickable.forEach { field(it.trim()) }
        }
        val bytes = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

/** Distinguishes platform click acceptance from an observable UI transition. */
enum class AgentTapOutcome { REJECTED, ACCEPTED_NO_VISIBLE_CHANGE, ACCEPTED_VISIBLE_CHANGE }
