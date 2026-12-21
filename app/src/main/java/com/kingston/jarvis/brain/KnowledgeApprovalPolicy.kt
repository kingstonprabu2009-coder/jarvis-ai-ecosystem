package com.kingston.jarvis.brain

import java.security.MessageDigest

/** Knowledge is inert until a user explicitly approves its provenance and licence. */
data class StagedKnowledge(
    val id: String,
    val title: String,
    val content: String,
    val sourceName: String,
    val sourceUrl: String,
    val licence: String,
    val contentSha256: String,
    val stagedAtMs: Long,
    val status: KnowledgeStatus = KnowledgeStatus.PENDING,
    val reviewedAtMs: Long? = null
)

enum class KnowledgeStatus { PENDING, APPROVED, REJECTED }

object KnowledgeApprovalPolicy {
    const val MAX_ENTRIES = 200
    const val MAX_TITLE_CHARS = 160
    const val MAX_CONTENT_CHARS = 12_000
    const val MAX_SOURCE_CHARS = 120

    fun validate(item: StagedKnowledge): String? = when {
        item.id.isBlank() || item.id.length > 96 -> "Invalid knowledge ID"
        item.title.isBlank() || item.title.length > MAX_TITLE_CHARS -> "Invalid title"
        item.content.isBlank() || item.content.length > MAX_CONTENT_CHARS -> "Invalid content"
        item.sourceName.isBlank() || item.sourceName.length > MAX_SOURCE_CHARS -> "Missing source name"
        !isSafeSourceUrl(item.sourceUrl) -> "Source must be an HTTPS URL"
        item.licence.isBlank() || item.licence.length > 100 -> "Licence must be recorded"
        !item.contentSha256.matches(Regex("[a-fA-F0-9]{64}")) || !item.contentSha256.equals(hashContent(item.content), true) -> "Missing or invalid content hash"
        item.stagedAtMs <= 0L -> "Invalid staging timestamp"
        else -> null
    }

    fun isSafeSourceUrl(value: String): Boolean = runCatching {
        val uri = java.net.URI(value.trim())
        uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() && uri.userInfo == null && uri.port in listOf(-1, 443)
    }.getOrDefault(false)

    fun approve(item: StagedKnowledge, nowMs: Long, privateMode: Boolean = false): StagedKnowledge? =
        if (!privateMode && validate(item) == null && item.status == KnowledgeStatus.PENDING && nowMs >= item.stagedAtMs)
            item.copy(status = KnowledgeStatus.APPROVED, reviewedAtMs = nowMs) else null

    fun reject(item: StagedKnowledge, nowMs: Long, privateMode: Boolean = false): StagedKnowledge? =
        if (!privateMode && validate(item) == null && item.status == KnowledgeStatus.PENDING && nowMs >= item.stagedAtMs)
            item.copy(status = KnowledgeStatus.REJECTED, reviewedAtMs = nowMs) else null

    fun trimOldest(items: List<StagedKnowledge>): List<StagedKnowledge> = items.takeLast(MAX_ENTRIES)
    fun hashContent(content: String): String = MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
