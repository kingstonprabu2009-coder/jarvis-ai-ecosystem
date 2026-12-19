package com.kingston.jarvis.agent

/**
 * JARVIS-owned bounded task runtime. It does not call a model provider or network service.
 * Planning strategies can be plugged in later without owning safety or execution.
 */
class AgentOrchestrator(
    private val budget: TaskBudget = TaskBudget(),
    private val generation: TaskRunGeneration = TaskRunGeneration()
) {
    companion object {
        private const val MAX_SNAPSHOT_AGE_MS = 5_000L
    }

    var state: TaskRunState = TaskRunState.IDLE
        private set
    var plan: TaskPlan? = null
        private set
    var usage: TaskUsage = TaskUsage()
        private set
    private var startedAtMs: Long = 0L
    private var pendingConfirmation: ActionProposal? = null
    private var approvedConfirmation: ActionProposal? = null

    @Synchronized
    fun start(candidate: TaskPlan, nowMs: Long): List<String> {
        if (state != TaskRunState.IDLE && !TaskRunTransitions.isTerminal(state)) {
            return listOf("run_already_active")
        }
        val errors = TaskPlanValidator.validate(candidate)
        if (errors.isNotEmpty()) return errors
        if (!budget.isValid() || candidate.steps.size > budget.maxSteps) {
            return listOf("task_budget_exceeded")
        }
        generation.begin()
        plan = candidate
        usage = TaskUsage()
        startedAtMs = nowMs.coerceAtLeast(0L)
        pendingConfirmation = null
        approvedConfirmation = null
        state = TaskRunState.PLANNING
        if (!TaskRunTransitions.canTransition(state, TaskRunState.RUNNING)) {
            state = TaskRunState.FAILED
            return listOf("invalid_run_transition")
        }
        state = TaskRunState.RUNNING
        return emptyList()
    }

    /**
     * A node-targeted action must carry a fresh observation from the service.
     * High-impact actions are not even queued for confirmation until the target is verified.
     */
    @Synchronized
    fun authorize(
        proposal: ActionProposal,
        snapshot: ScreenSnapshotRef? = null,
        nowMs: Long? = null
    ): PolicyDecision {
        if (state != TaskRunState.RUNNING || approvedConfirmation != null) {
            return PolicyDecision.BLOCK
        }
        if (!budget.allowsStep(usage)) {
            state = TaskRunState.FAILED
            return PolicyDecision.BLOCK
        }
        if (proposal.toolName.isBlank()) return PolicyDecision.BLOCK
        if (proposal.targetNodeId != null && !isSnapshotFresh(proposal.snapshot, snapshot, nowMs)) {
            return PolicyDecision.BLOCK
        }

        val decision = AgentActionPolicy.evaluate(proposal.risk)
        if (decision == PolicyDecision.CONFIRM_REQUIRED) {
            pendingConfirmation = proposal
            state = TaskRunState.WAITING_CONFIRMATION
        }
        return decision
    }

    private fun isSnapshotFresh(
        expected: ScreenSnapshotRef?,
        observed: ScreenSnapshotRef?,
        nowMs: Long?
    ): Boolean {
        if (expected == null || observed == null || !expected.isUsable() || !observed.isUsable()) {
            return false
        }
        if (observed.packageName != expected.packageName ||
            observed.windowId != expected.windowId ||
            observed.fingerprint != expected.fingerprint ||
            observed.revision < expected.revision ||
            observed.capturedAtElapsedMs < expected.capturedAtElapsedMs
        ) return false

        val observationAge = observed.capturedAtElapsedMs - expected.capturedAtElapsedMs
        if (observationAge > MAX_SNAPSHOT_AGE_MS) return false
        if (nowMs != null &&
            (nowMs < observed.capturedAtElapsedMs ||
                nowMs - observed.capturedAtElapsedMs > MAX_SNAPSHOT_AGE_MS)
        ) return false
        return true
    }

    @Synchronized
    fun resolveConfirmation(approved: Boolean): Boolean {
        if (state != TaskRunState.WAITING_CONFIRMATION || pendingConfirmation == null) return false
        val proposal = pendingConfirmation
        pendingConfirmation = null
        if (approved) {
            approvedConfirmation = proposal
            state = TaskRunState.RUNNING
        } else {
            approvedConfirmation = null
            state = TaskRunState.CANCELLED
            generation.cancel()
        }
        return approved
    }

    /**
     * Approval is single-use and bound to the exact proposal that was shown to the user.
     * The dispatcher must call this before executing the approved consequential action.
     */
    @Synchronized
    fun consumeApprovedConfirmation(
        proposal: ActionProposal,
        snapshot: ScreenSnapshotRef? = null,
        nowMs: Long? = null
    ): Boolean {
        if (state != TaskRunState.RUNNING || approvedConfirmation != proposal) return false
        if (proposal.targetNodeId != null && !isSnapshotFresh(proposal.snapshot, snapshot, nowMs)) {
            approvedConfirmation = null
            return false
        }
        approvedConfirmation = null
        return true
    }

    /** Accounts for bounded planner/model work; no remote provider is implied. */
    @Synchronized
    fun recordModelCall(nowMs: Long? = null): Boolean {
        updateElapsed(nowMs)
        if (state != TaskRunState.RUNNING || !budget.allowsModelCall(usage)) {
            state = TaskRunState.FAILED
            return false
        }
        usage = usage.copy(modelCalls = usage.modelCalls + 1)
        if (usage.modelCalls > budget.maxModelCalls) {
            state = TaskRunState.FAILED
            return false
        }
        return true
    }

    @Synchronized
    fun recordStep(success: Boolean, nowMs: Long): Boolean {
        val next = plan?.steps?.firstOrNull { it.status == TaskStepStatus.PENDING }
            ?: run { state = TaskRunState.FAILED; return false }
        return recordStep(next.id, success, nowMs)
    }

    /** Records the exact planned step that completed; out-of-order or duplicate IDs fail closed. */
    @Synchronized
    fun recordStep(stepId: String, success: Boolean, nowMs: Long): Boolean {
        updateElapsed(nowMs)
        val currentPlan = plan
        if (state != TaskRunState.RUNNING || currentPlan == null) {
            state = TaskRunState.FAILED
            return false
        }
        val index = currentPlan.steps.indexOfFirst {
            it.id == stepId && it.status == TaskStepStatus.PENDING
        }
        val nextPendingIndex = currentPlan.steps.indexOfFirst { it.status == TaskStepStatus.PENDING }
        if (index < 0 || index != nextPendingIndex || !budget.allowsStep(usage)) {
            state = TaskRunState.FAILED
            return false
        }

        usage = usage.copy(stepsExecuted = usage.stepsExecuted + 1)
        val completed = success && usage.stepsExecuted <= budget.maxSteps &&
            usage.elapsedMs < budget.maxDurationMs
        val updatedSteps = currentPlan.steps.toMutableList()
        updatedSteps[index] = updatedSteps[index].copy(
            status = if (completed) TaskStepStatus.SUCCEEDED else TaskStepStatus.FAILED
        )
        plan = currentPlan.copy(steps = updatedSteps)
        if (!completed) state = TaskRunState.FAILED
        return completed
    }

    private fun updateElapsed(nowMs: Long?) {
        if (nowMs == null) return
        usage = usage.copy(elapsedMs = (nowMs - startedAtMs).coerceAtLeast(0L))
    }

    @Synchronized
    fun finish(): Boolean {
        val currentPlan = plan
        if (state != TaskRunState.RUNNING || currentPlan == null ||
            currentPlan.steps.any { it.status != TaskStepStatus.SUCCEEDED } ||
            pendingConfirmation != null || approvedConfirmation != null
        ) return false
        state = TaskRunState.SUCCEEDED
        return true
    }

    @Synchronized
    fun cancel() {
        generation.cancel()
        pendingConfirmation = null
        approvedConfirmation = null
        if (!TaskRunTransitions.isTerminal(state)) state = TaskRunState.CANCELLED
    }

    @Synchronized
    fun isCurrent(token: Long): Boolean = generation.isCurrent(token)

    @Synchronized
    fun beginGeneration(): Long = generation.begin()
}
