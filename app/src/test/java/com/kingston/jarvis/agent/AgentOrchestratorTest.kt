package com.kingston.jarvis.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentOrchestratorTest {
    private fun plan() = TaskPlan("task-1", "Open settings", listOf(TaskStep("s1", "Open settings")))

    @Test fun startsOnlyAValidBoundedPlan() {
        val agent = AgentOrchestrator()
        assertTrue(agent.start(plan(), 100L).isEmpty())
        assertEquals(TaskRunState.RUNNING, agent.state)
        val invalidAgent = AgentOrchestrator()
        assertEquals(listOf("steps_empty"), invalidAgent.start(plan().copy(steps = emptyList()), 101L))
    }

    @Test fun financialActionIsBlockedAndHighImpactActionWaitsForApproval() {
        val agent = AgentOrchestrator()
        assertTrue(agent.start(plan(), 100L).isEmpty())
        assertEquals(PolicyDecision.BLOCK, agent.authorize(ActionProposal("pay", ActionRisk.FINANCIAL)))
        val send = ActionProposal("send", ActionRisk.EXTERNAL_SEND)
        assertEquals(PolicyDecision.CONFIRM_REQUIRED, agent.authorize(send))
        assertEquals(TaskRunState.WAITING_CONFIRMATION, agent.state)
        assertTrue(agent.resolveConfirmation(true))
        assertEquals(TaskRunState.RUNNING, agent.state)
        assertTrue(agent.consumeApprovedConfirmation(send))
        assertFalse(agent.consumeApprovedConfirmation(send))
    }

    @Test fun approvalCannotBeReusedForAnotherAction() {
        val agent = AgentOrchestrator()
        assertTrue(agent.start(plan(), 100L).isEmpty())
        val approved = ActionProposal("send_message", ActionRisk.EXTERNAL_SEND)
        val substituted = ActionProposal("delete_account", ActionRisk.DESTRUCTIVE)
        assertEquals(PolicyDecision.CONFIRM_REQUIRED, agent.authorize(approved))
        assertTrue(agent.resolveConfirmation(true))
        assertFalse(agent.consumeApprovedConfirmation(substituted))
        assertTrue(agent.consumeApprovedConfirmation(approved))
    }

    @Test fun nodeActionRequiresMatchingFreshSnapshot() {
        val agent = AgentOrchestrator()
        assertTrue(agent.start(plan(), 100L).isEmpty())
        val ref = ScreenSnapshotRef("com.example", 2, 1, "fingerprint", 10)
        val proposal = ActionProposal("tap", ActionRisk.LOCAL_MUTATION, ref, "node-1")
        val fresh = ref.copy(revision = 2, capturedAtElapsedMs = 20)
        assertEquals(PolicyDecision.ALLOW, agent.authorize(proposal, fresh, 30))
        val stale = fresh.copy(fingerprint = "stale")
        assertEquals(PolicyDecision.BLOCK, agent.authorize(proposal, stale, 30))
    }

    @Test fun staleNodeActionIsRejectedBeforeConfirmation() {
        val agent = AgentOrchestrator()
        assertTrue(agent.start(plan(), 100L).isEmpty())
        val ref = ScreenSnapshotRef("com.example", 2, 1, "fingerprint", 10)
        val proposal = ActionProposal("send", ActionRisk.EXTERNAL_SEND, ref, "node-1")
        val stale = ref.copy(fingerprint = "changed")
        assertEquals(PolicyDecision.BLOCK, agent.authorize(proposal, stale, 30))
        assertEquals(TaskRunState.RUNNING, agent.state)
    }

    @Test fun oldObservedSnapshotIsRejected() {
        val agent = AgentOrchestrator()
        assertTrue(agent.start(plan(), 100L).isEmpty())
        val ref = ScreenSnapshotRef("com.example", 2, 1, "fingerprint", 10)
        val proposal = ActionProposal("tap", ActionRisk.LOCAL_MUTATION, ref, "node-1")
        val observed = ref.copy(revision = 2, capturedAtElapsedMs = 20)
        assertEquals(PolicyDecision.BLOCK, agent.authorize(proposal, observed, 6_000))
    }

    @Test fun modelCallsAndStepsRespectIndependentBudgets() {
        val agent = AgentOrchestrator(TaskBudget(maxSteps = 2, maxModelCalls = 1, maxDurationMs = 10_000L))
        assertTrue(agent.start(plan(), 100L).isEmpty())
        assertTrue(agent.recordModelCall())
        assertFalse(agent.recordModelCall())
        assertEquals(TaskRunState.FAILED, agent.state)

        val steps = AgentOrchestrator(TaskBudget(maxSteps = 1, maxModelCalls = 2, maxDurationMs = 10_000L))
        assertTrue(steps.start(plan(), 100L).isEmpty())
        assertTrue(steps.recordStep(true, 200L))
        assertEquals(TaskRunState.RUNNING, steps.state)
        assertTrue(steps.finish())
    }

    @Test fun exhaustedModelBudgetDoesNotBlockAlreadyPlannedSteps() {
        val agent = AgentOrchestrator(
            TaskBudget(maxSteps = 2, maxModelCalls = 1, maxDurationMs = 10_000L)
        )
        assertTrue(agent.start(plan(), 100L).isEmpty())
        assertTrue(agent.recordModelCall())
        assertTrue(agent.recordStep(true, 200L))
        assertEquals(TaskRunState.RUNNING, agent.state)
        assertTrue(agent.finish())
    }

    @Test fun planProgressMustCompleteInOrderBeforeFinish() {
        val twoStepPlan = TaskPlan(
            "two-step",
            "Open settings and read screen",
            listOf(TaskStep("open", "Open settings"), TaskStep("read", "Read screen"))
        )
        val agent = AgentOrchestrator()
        assertTrue(agent.start(twoStepPlan, 100L).isEmpty())
        assertFalse(agent.finish())
        assertFalse(agent.recordStep("read", true, 150L))
        assertEquals(TaskRunState.FAILED, agent.state)

        val ordered = AgentOrchestrator()
        assertTrue(ordered.start(twoStepPlan, 100L).isEmpty())
        assertTrue(ordered.recordStep("open", true, 150L))
        assertEquals(TaskStepStatus.SUCCEEDED, ordered.plan!!.steps[0].status)
        assertEquals(TaskStepStatus.PENDING, ordered.plan!!.steps[1].status)
        assertFalse(ordered.finish())
        assertTrue(ordered.recordStep("read", true, 200L))
        assertTrue(ordered.finish())
    }

    @Test fun blankToolNamesAreRejectedBeforeConfirmation() {
        val agent = AgentOrchestrator()
        assertTrue(agent.start(plan(), 100L).isEmpty())
        assertEquals(PolicyDecision.BLOCK, agent.authorize(ActionProposal("", ActionRisk.EXTERNAL_SEND)))
        assertEquals(TaskRunState.RUNNING, agent.state)
    }

    @Test fun stopInvalidatesRunAndPreventsFurtherActions() {
        val agent = AgentOrchestrator()
        assertTrue(agent.start(plan(), 100L).isEmpty())
        val token = agent.beginGeneration()
        assertTrue(agent.isCurrent(token))
        agent.cancel()
        assertFalse(agent.isCurrent(token))
        assertEquals(TaskRunState.CANCELLED, agent.state)
        assertEquals(PolicyDecision.BLOCK, agent.authorize(ActionProposal("read", ActionRisk.READ_ONLY)))
    }
}
