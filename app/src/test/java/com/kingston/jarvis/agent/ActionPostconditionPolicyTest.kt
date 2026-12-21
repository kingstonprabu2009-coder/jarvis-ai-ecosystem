package com.kingston.jarvis.agent

import org.junit.Assert.*
import org.junit.Test

class ActionPostconditionPolicyTest {
    private val before = ScreenSnapshotRef("com.example.app", 1, 1, "before", 10)
    private val checkpoint = ActionCheckpoint("tap-1", "com.example.app", setOf("Saved"), "before", beforeRevision = 1, beforeCapturedAtElapsedMs = 10)
    @Test fun verifiesOnlyFreshExpectedPostcondition() {
        val success = ScreenSnapshot(before.copy(revision = 2, fingerprint = "after"), listOf("Saved"), listOf("Saved"))
        assertEquals(PostconditionResult.VERIFIED, ActionPostconditionPolicy.verify(checkpoint, success))
        assertTrue(ActionPostconditionPolicy.isActionComplete(PostconditionResult.VERIFIED))
        val unchanged = ScreenSnapshot(before, listOf("Home"), emptyList())
        assertEquals(PostconditionResult.NO_CHANGE, ActionPostconditionPolicy.verify(checkpoint, unchanged))
        assertFalse(ActionPostconditionPolicy.isActionComplete(PostconditionResult.NO_CHANGE))
        assertFalse(ActionPostconditionPolicy.isActionComplete(AgentTapOutcome.ACCEPTED_NO_VISIBLE_CHANGE))
        assertTrue(ActionPostconditionPolicy.isActionComplete(AgentTapOutcome.ACCEPTED_VISIBLE_CHANGE))
        val other = ScreenSnapshot(before.copy(packageName = "com.bank.app"), listOf("Saved"), emptyList())
        assertEquals(PostconditionResult.WRONG_PACKAGE, ActionPostconditionPolicy.verify(checkpoint, other))
    }
    @Test fun genericNavigationRequiresARealSnapshotChangeEvenAcrossPackages() {
        val beforeSnapshot = ScreenSnapshot(before, listOf("Home"), listOf("Home"))
        val changed = ScreenSnapshot(before.copy(packageName="com.android.launcher", windowId=2, revision=2, fingerprint="launcher"), listOf("Launcher"), emptyList())
        val unchanged = ScreenSnapshot(before, listOf("Home"), listOf("Home"))
        assertEquals(PostconditionResult.VERIFIED, ActionPostconditionPolicy.verifyTransition(beforeSnapshot, changed))
        assertEquals(PostconditionResult.NO_CHANGE, ActionPostconditionPolicy.verifyTransition(beforeSnapshot, unchanged))
    }

    @Test fun missingExpectedLabelsNeverTurnsAnyScreenChangeIntoSuccess() {
        val noExpectedLabel = checkpoint.copy(expectedAnyLabel = emptySet())
        val changed = ScreenSnapshot(before.copy(revision = 2, fingerprint = "after"), listOf("Different screen"), emptyList())
        assertEquals(PostconditionResult.NO_CHANGE, ActionPostconditionPolicy.verify(noExpectedLabel, changed))
    }

    @Test fun invalidFreshSnapshotCannotVerifyAnAction() {
        val invalid = ScreenSnapshot(before.copy(packageName = "", revision = -1), listOf("Saved"), listOf("Saved"))
        assertEquals(PostconditionResult.STALE_OR_INVALID, ActionPostconditionPolicy.verify(checkpoint, invalid))
    }

    @Test fun staleRevisionCannotVerifyActionOrNavigationTransition() {
        val staleTap = ScreenSnapshot(before.copy(fingerprint = "after"), listOf("Saved"), listOf("Saved"))
        assertEquals(PostconditionResult.STALE_OR_INVALID, ActionPostconditionPolicy.verify(checkpoint, staleTap))

        val beforeSnapshot = ScreenSnapshot(before, listOf("Home"), listOf("Home"))
        val sameRevision = ScreenSnapshot(before.copy(fingerprint = "different"), listOf("Launcher"), emptyList())
        val olderRevision = ScreenSnapshot(before.copy(revision = 0, fingerprint = "older"), listOf("Launcher"), emptyList())
        assertEquals(PostconditionResult.STALE_OR_INVALID, ActionPostconditionPolicy.verifyTransition(beforeSnapshot, sameRevision))
        assertEquals(PostconditionResult.STALE_OR_INVALID, ActionPostconditionPolicy.verifyTransition(beforeSnapshot, olderRevision))
    }

    @Test fun retriesAreBoundedAndScreenChangesRequireReplan() {
        assertFalse(ActionPostconditionPolicy.recover(PostconditionResult.NO_CHANGE, 0).retry)
        assertTrue(ActionPostconditionPolicy.recover(PostconditionResult.NO_CHANGE, 0).checkpointRequired)
        assertFalse(ActionPostconditionPolicy.recover(PostconditionResult.NO_CHANGE, 2).retry)
        assertEquals("retry_budget_exhausted_refresh_and_replan", ActionPostconditionPolicy.recover(PostconditionResult.NO_CHANGE, 2).reason)
        assertTrue(ActionPostconditionPolicy.recover(PostconditionResult.WRONG_PACKAGE, 0).checkpointRequired)
        assertFalse(ActionPostconditionPolicy.recover(PostconditionResult.VERIFIED, 0).checkpointRequired)
    }
}
