package com.kingston.jarvis.control

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyImprovementApprovalPolicyTest {
    @Test fun validCorrectionRequiresExplicitlyDifferentSafePhrases() {
        assertTrue(DailyImprovementApprovalPolicy.canApply("cap call", "CapCut", false))
        assertFalse(DailyImprovementApprovalPolicy.canApply("CapCut", "CapCut", false))
    }

    @Test fun privateModeNeverAppliesLearnedCorrections() {
        assertFalse(DailyImprovementApprovalPolicy.canApply("cap call", "CapCut", true))
    }

    @Test fun sensitiveOrUnboundedPhrasesAreRejected() {
        assertFalse(DailyImprovementApprovalPolicy.canApply("my password is secret", "reset password", false))
        assertFalse(DailyImprovementApprovalPolicy.canApply("open YouTube", "x".repeat(121), false))
    }

    @Test fun blankPhrasesCannotBeApproved() {
        assertFalse(DailyImprovementApprovalPolicy.canApply(" ", "CapCut", false))
        assertFalse(DailyImprovementApprovalPolicy.canApply("cap call", " ", false))
    }
    @Test fun learnNotesPromoteOnlyAfterExplicitApprovalOutsidePrivateMode() {
        assertTrue(DailyImprovementApprovalPolicy.canPromote(2, false, true))
        assertFalse(DailyImprovementApprovalPolicy.canPromote(2, false, false))
        assertFalse(DailyImprovementApprovalPolicy.canPromote(2, true, true))
        assertFalse(DailyImprovementApprovalPolicy.canPromote(0, false, true))
    }

}
