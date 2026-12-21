package com.kingston.jarvis.brain

import org.junit.Assert.*
import org.junit.Test

class KnowledgeApprovalPolicyTest {
    private fun item(url: String = "https://example.org/guide") = StagedKnowledge("k1", "Guide", "trusted content", "Example", url, "CC-BY-4.0", KnowledgeApprovalPolicy.hashContent("trusted content"), 100L)
    @Test fun requiresHttpsAndRecordedLicenceAndHash() {
        assertNull(KnowledgeApprovalPolicy.validate(item()))
        assertNotNull(KnowledgeApprovalPolicy.validate(item("http://example.org")))
        assertNotNull(KnowledgeApprovalPolicy.validate(item("https://user:pass@example.org/x")))
        assertNotNull(KnowledgeApprovalPolicy.validate(item().copy(licence = "")))
        assertNotNull(KnowledgeApprovalPolicy.validate(item().copy(contentSha256 = "bad")))
    }
    @Test fun approvalRequiresPendingValidEntryAndLaterTimestamp() {
        assertEquals(KnowledgeStatus.APPROVED, KnowledgeApprovalPolicy.approve(item(), 101L)?.status)
        assertNull(KnowledgeApprovalPolicy.approve(item(), 99L))
        assertNull(KnowledgeApprovalPolicy.approve(item().copy(status = KnowledgeStatus.REJECTED), 101L))
    }
    @Test fun rejectedItemsCannotBeApprovedAndRetentionIsBounded() {
        assertEquals(KnowledgeStatus.REJECTED, KnowledgeApprovalPolicy.reject(item(), 101L)?.status)
        val rows = (1..220).map { item().copy(id = it.toString()) }
        assertEquals(200, KnowledgeApprovalPolicy.trimOldest(rows).size)
        assertEquals("21", KnowledgeApprovalPolicy.trimOldest(rows).first().id)
    }

    @Test fun privateModeBlocksApprovalAndRejection() {
        val pending = item()
        assertNull(KnowledgeApprovalPolicy.approve(pending, pending.stagedAtMs + 1, privateMode = true))
        assertNull(KnowledgeApprovalPolicy.reject(pending, pending.stagedAtMs + 1, privateMode = true))
    }
}
