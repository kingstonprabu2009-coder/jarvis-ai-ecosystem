package com.kingston.jarvis.agent

import org.junit.Assert.*
import org.junit.Test

class ActionPostconditionPolicyTest {
    private val before = ScreenSnapshotRef("com.example.app", 1, 1, "before", 10)
    private val checkpoint = ActionCheckpoint("tap-1", "com.example.app", setOf("Saved"), "before")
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
        val changed = ScreenSnapshot(before.copy(packageName="com.android.launcher", windowId=2, fingerprint="launcher"), listOf("Launcher"), emptyList())
        val unchanged = ScreenSnapshot(before, listOf("Home"), listOf("Home"))
        assertEquals(PostconditionResult.VERIFIED, ActionPostconditionPolicy.verifyTransition(beforeSnapshot, changed))
        assertEquals(PostconditionResult.NO_CHANGE, ActionPostconditionPolicy.verifyTransition(beforeSnapshot, unchanged))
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
