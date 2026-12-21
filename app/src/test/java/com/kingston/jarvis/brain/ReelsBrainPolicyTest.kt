package com.kingston.jarvis.brain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelsBrainPolicyTest {
    @Test fun refusesToGenerateWhenThereIsNoApprovedEvidence() {
        assertFalse(ReelsBrainPolicy.hasEnoughEvidence(0, 0, false))
        assertFalse(ReelsBrainPolicy.hasEnoughEvidence(1, 0, false))
    }

    @Test fun acceptsTwoApprovedNotesOrOneNoteAndOneApprovedResearchItem() {
        assertTrue(ReelsBrainPolicy.hasEnoughEvidence(2, 0, false))
        assertTrue(ReelsBrainPolicy.hasEnoughEvidence(1, 1, false))
    }

    @Test fun cachedCommonAnswerCanBeTheSecondEvidenceItem() {
        assertTrue(ReelsBrainPolicy.hasEnoughEvidence(1, 0, true))
    }
}
