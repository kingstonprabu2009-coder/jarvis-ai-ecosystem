package com.kingston.jarvis.brain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelsBrainPolicyTest {
    @Test fun refusesToGenerateWhenThereIsNoApprovedEvidence() {
        assertFalse(ReelsBrainPolicy.hasEnoughEvidence(0, 0, false))
        assertFalse(ReelsBrainPolicy.hasEnoughEvidence(1, 0, false))
    }

    @Test fun acceptsTwoApprovedNotesOrOneNoteAndOneSeparatelyApprovedKnowledgeItem() {
        assertTrue(ReelsBrainPolicy.hasEnoughEvidence(2, 0, false))
        assertTrue(ReelsBrainPolicy.hasEnoughEvidence(1, 1, false))
    }

    @Test fun cachedCommonAnswerCanBeTheSecondEvidenceItem() {
        assertTrue(ReelsBrainPolicy.hasEnoughEvidence(1, 0, true))
    }

    @Test fun separatelyApprovedKnowledgeCanContributeEvidence() {
        assertTrue(ReelsBrainPolicy.hasEnoughEvidence(0, 2, false))
        assertTrue(ReelsBrainPolicy.hasEnoughEvidence(1, 1, false))
        assertFalse(ReelsBrainPolicy.hasEnoughEvidence(0, 1, false))
    }

    @Test fun localMemoryCanContributeOnlyWhenPolicyAllowsIt() {
        assertTrue(ReelsBrainPolicy.hasEnoughEvidence(0, 0, false, 2))
        assertTrue(LocalMemoryPolicy.canUseAsGenerationContext(false))
        assertFalse(LocalMemoryPolicy.canUseAsGenerationContext(true))
    }
}
