package com.kingston.jarvis.brain

import com.kingston.jarvis.search.SearchItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchLearningBridgePolicyTest {
    private fun approvedItem(
        approved: Boolean = true,
        license: String = "MIT",
        url: String = "https://github.com/open/android-agent?utm_source=search",
    ) = SearchItem(
        id = "source-1",
        provider = "GitHub",
        title = "Android agent framework",
        description = "This repository contains an open source Android project with clear documentation and tested examples.",
        url = url,
        license = license,
        topic = "android",
        collectedAt = 1_000L,
        approved = approved,
    )

    private fun existing(item: SearchItem, status: KnowledgeStatus = KnowledgeStatus.PENDING): StagedKnowledge {
        val content = ResearchLearningBridgePolicy.contentFor(item)!!
        return StagedKnowledge(
            id = "knowledge-1", title = item.title, content = content,
            sourceName = item.provider, sourceUrl = item.url, licence = item.license,
            contentSha256 = KnowledgeApprovalPolicy.hashContent(content), stagedAtMs = 1_000L,
            status = status, reviewedAtMs = if (status == KnowledgeStatus.APPROVED) 2_000L else null,
        )
    }

    @Test
    fun onlyAlreadyApprovedOpenLicenseSourcesCanBeStaged() {
        assertTrue(ResearchLearningBridgePolicy.shouldStage(approvedItem(), false, emptyList()))
        assertFalse(ResearchLearningBridgePolicy.shouldStage(approvedItem(approved = false), false, emptyList()))
        assertFalse(ResearchLearningBridgePolicy.shouldStage(approvedItem(license = "metadata-only"), false, emptyList()))
        assertFalse(ResearchLearningBridgePolicy.shouldStage(approvedItem(url = "http://github.com/open/android-agent"), false, emptyList()))
    }

    @Test
    fun privateModeBlocksResearchStaging() {
        assertFalse(ResearchLearningBridgePolicy.shouldStage(approvedItem(), true, emptyList()))
    }

    @Test
    fun canonicalSourceAndContentHashPreventDuplicateStaging() {
        val item = approvedItem()
        assertFalse(ResearchLearningBridgePolicy.shouldStage(item, false, listOf(existing(item))))
        assertFalse(ResearchLearningBridgePolicy.shouldStage(item, false, listOf(existing(item.copy(url = "https://github.com/open/android-agent#readme")))))
    }

    @Test
    fun rejectedSourceCanBeRestagedOnlyByExplicitUserChoice() {
        val item = approvedItem()
        assertTrue(ResearchLearningBridgePolicy.shouldStage(item, false, listOf(existing(item, KnowledgeStatus.REJECTED))))
    }

    @Test
    fun contentIncludesSourceTitleAndDescriptionAfterSanitization() {
        val content = ResearchLearningBridgePolicy.contentFor(approvedItem())
        assertNotNull(content)
        assertTrue(content!!.contains("Android agent framework"))
        assertTrue(content.contains("clear documentation"))
        assertNull(ResearchLearningBridgePolicy.contentFor(approvedItem(license = "metadata-only")))
    }

    @Test
    fun onlyApprovedAndValidKnowledgeCanBeUsedAsEvidence() {
        val item = approvedItem()
        assertFalse(ResearchLearningBridgePolicy.canUseAsEvidence(existing(item, KnowledgeStatus.PENDING)))
        assertTrue(ResearchLearningBridgePolicy.canUseAsEvidence(existing(item, KnowledgeStatus.APPROVED)))
        assertFalse(ResearchLearningBridgePolicy.canUseAsEvidence(existing(item, KnowledgeStatus.REJECTED)))
        assertFalse(ResearchLearningBridgePolicy.canUseAsEvidence(existing(item, KnowledgeStatus.APPROVED).copy(contentSha256 = "bad")))
    }

    @Test
    fun canonicalSourceUrlDropsTrackingQueryAndFragment() {
        assertEquals(
            "https://github.com/open/android-agent",
            ResearchLearningBridgePolicy.canonicalSourceUrl("https://github.com/open/android-agent?utm_source=x#readme"),
        )
    }
}
