package com.kingston.jarvis.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskContractsTest {
    @Test fun planRejectsDuplicateIdsAndMultipleActiveSteps() {
        val plan = TaskPlan(
            taskId = "task-1",
            goal = "Open an app and verify it",
            steps = listOf(
                TaskStep("same", "Open app", TaskStepStatus.IN_PROGRESS),
                TaskStep("same", "Verify app", TaskStepStatus.IN_PROGRESS)
            )
        )
        assertTrue(TaskPlanValidator.validate(plan).contains("duplicate_step_id"))
        assertTrue(TaskPlanValidator.validate(plan).contains("multiple_active_steps"))
    }

    @Test fun validPlanHasNoValidationErrors() {
        val plan = TaskPlan(
            taskId = "task-2",
            goal = "Read the current screen",
            steps = listOf(TaskStep("observe", "Read visible labels"))
        )
        assertTrue(TaskPlanValidator.validate(plan).isEmpty())
    }

    @Test fun invalidBudgetsAndExhaustedUsageAreRejected() {
        assertFalse(TaskBudget(maxSteps = 0).isValid())
        val budget = TaskBudget(maxSteps = 3, maxModelCalls = 4, maxDurationMs = 5000)
        assertTrue(budget.allows(TaskUsage(stepsExecuted = 2, modelCalls = 3, elapsedMs = 4999)))
        assertFalse(budget.allows(TaskUsage(stepsExecuted = 3, modelCalls = 1, elapsedMs = 100)))
        assertFalse(budget.allows(TaskUsage(stepsExecuted = 1, modelCalls = 4, elapsedMs = 100)))
        assertFalse(budget.allows(TaskUsage(stepsExecuted = 1, modelCalls = 1, elapsedMs = 5000)))
    }

    @Test fun financialActionsAreBlockedAndConsequentialActionsRequireConfirmation() {
        assertEquals(PolicyDecision.BLOCK, AgentActionPolicy.evaluate(ActionRisk.FINANCIAL))
        assertEquals(PolicyDecision.CONFIRM_REQUIRED, AgentActionPolicy.evaluate(ActionRisk.EXTERNAL_SEND))
        assertEquals(PolicyDecision.CONFIRM_REQUIRED, AgentActionPolicy.evaluate(ActionRisk.DESTRUCTIVE))
        assertEquals(PolicyDecision.ALLOW, AgentActionPolicy.evaluate(ActionRisk.READ_ONLY))
    }

    @Test fun taskStateTransitionsRejectResumeAfterTerminalState() {
        assertTrue(TaskRunTransitions.canTransition(TaskRunState.IDLE, TaskRunState.PLANNING))
        assertTrue(TaskRunTransitions.canTransition(TaskRunState.RUNNING, TaskRunState.PAUSED))
        assertTrue(TaskRunTransitions.canTransition(TaskRunState.PAUSED, TaskRunState.RUNNING))
        assertFalse(TaskRunTransitions.canTransition(TaskRunState.SUCCEEDED, TaskRunState.RUNNING))
        assertFalse(TaskRunTransitions.canTransition(TaskRunState.CANCELLED, TaskRunState.PLANNING))
    }

    @Test fun cancellationInvalidatesOldRunGeneration() {
        val generations = TaskRunGeneration()
        val oldToken = generations.begin()
        assertTrue(generations.isCurrent(oldToken))
        generations.cancel()
        assertFalse(generations.isCurrent(oldToken))
        val nextToken = generations.begin()
        assertTrue(generations.isCurrent(nextToken))
        assertFalse(generations.isCurrent(oldToken))
    }

    @Test fun unusableScreenSnapshotIsRejected() {
        assertFalse(ScreenSnapshotRef("", 1, 1, "hash", 10).isUsable())
        assertFalse(ScreenSnapshotRef("com.example", 1, 1, "", 10).isUsable())
        assertTrue(ScreenSnapshotRef("com.example", 1, 2, "hash", 10).isUsable())
    }
}
