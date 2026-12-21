package com.kingston.jarvis.brain

import com.kingston.jarvis.search.SearchItem
import com.kingston.jarvis.search.SearchSafetyPolicy
import java.net.URI

/** Explicit two-stage gate from approved public research to local learning evidence. */
object ResearchLearningBridgePolicy {
    fun contentFor(item: SearchItem): String? {
        val safe = SearchSafetyPolicy.sanitize(item) ?: return null
        val content = "${safe.title}\n\n${safe.description}".trim().take(KnowledgeApprovalPolicy.MAX_CONTENT_CHARS)
        return content.takeIf { it.isNotBlank() }
    }

    fun canonicalSourceUrl(value: String): String? = runCatching {
        if (value.length > 2048) return null
        val uri = URI(value.trim())
        if (!uri.scheme.equals("https", true) || uri.host.isNullOrBlank() || uri.userInfo != null || uri.port !in listOf(-1, 443)) return null
        URI("https", null, uri.host.lowercase(), -1, uri.path.orEmpty(), null, null).normalize().toASCIIString()
    }.getOrNull()

    fun shouldStage(item: SearchItem, privateMode: Boolean, existing: List<StagedKnowledge>): Boolean {
        if (privateMode || !item.approved) return false
        val safe = SearchSafetyPolicy.sanitize(item) ?: return false
        if (SearchSafetyPolicy.normalizeLicense(safe.license) !in SearchSafetyPolicy.allowedLicenses) return false
        if (!KnowledgeApprovalPolicy.isSafeSourceUrl(safe.url)) return false
        val content = contentFor(safe) ?: return false
        val hash = KnowledgeApprovalPolicy.hashContent(content)
        val source = canonicalSourceUrl(safe.url) ?: return false
        return existing.none { row ->
            row.status != KnowledgeStatus.REJECTED &&
                canonicalSourceUrl(row.sourceUrl) == source && row.contentSha256.equals(hash, true)
        }
    }

    fun canUseAsEvidence(item: StagedKnowledge): Boolean =
        item.status == KnowledgeStatus.APPROVED && KnowledgeApprovalPolicy.validate(item) == null
}
