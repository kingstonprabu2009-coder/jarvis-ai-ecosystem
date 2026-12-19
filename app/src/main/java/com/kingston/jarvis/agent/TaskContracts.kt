package com.kingston.jarvis.agent

/**
 * Platform-independent contracts for a single bounded JARVIS task run.
 * Android APIs and model-provider details must stay outside this package.
 */
enum class TaskRunState {
    IDLE, PLANNING, RUNNING, PAUSED, WAITING_CONFIRMATION,
    SUCCEEDED, FAILED, CANCELLED
}

enum class TaskStepStatus { PENDING, IN_PROGRESS, SUCCEEDED, FAILED, SKIPPED }

enum class ActionRisk {
    READ_ONLY, NAVIGATION, LOCAL_MUTATION, EXTERNAL_SEND,
    PURCHASE, DESTRUCTIVE, SECURITY, FINANCIAL
}

enum class PolicyDecision { ALLOW, CONFIRM_REQUIRED, BLOCK }

data class TaskStep(
    val id: String,
    val description: String,
    val status: TaskStepStatus = TaskStepStatus.PENDING
)

data class TaskPlan(
    val taskId: String,
    val goal: String,
    val steps: List<TaskStep>,
    val revision: Long = 0L
)

data class TaskBudget(
    val maxSteps: Int = 24,
    val maxModelCalls: Int = 32,
    val maxDurationMs: Long = 180_000L
) {
    fun isValid(): Boolean =
        maxSteps in 1..100 && maxModelCalls in 1..200 && maxDurationMs in 1L..900_000L

    fun allows(usage: TaskUsage): Boolean = allowsStep(usage) && allowsModelCall(usage)

    /** A completed plan may still execute its already-planned steps after model calls are exhausted. */
    fun allowsStep(usage: TaskUsage): Boolean =
        isValid() && usage.stepsExecuted >= 0 && usage.stepsExecuted < maxSteps &&
            usage.elapsedMs >= 0L && usage.elapsedMs < maxDurationMs

    /** Model-call limits are independent from the remaining execution-step budget. */
    fun allowsModelCall(usage: TaskUsage): Boolean =
        isValid() && usage.modelCalls >= 0 && usage.modelCalls < maxModelCalls &&
            usage.elapsedMs >= 0L && usage.elapsedMs < maxDurationMs
}

data class TaskUsage(
    val stepsExecuted: Int = 0,
    val modelCalls: Int = 0,
    val elapsedMs: Long = 0L
)

data class ScreenSnapshotRef(
    val packageName: String,
    val windowId: Int,
    val revision: Long,
    val fingerprint: String,
    val capturedAtElapsedMs: Long
) {
    fun isUsable(): Boolean =
        packageName.isNotBlank() && revision >= 0L &&
            fingerprint.isNotBlank() && capturedAtElapsedMs >= 0L
}

data class ActionProposal(
    val toolName: String,
    val risk: ActionRisk,
    val snapshot: ScreenSnapshotRef? = null,
    val targetNodeId: String? = null
)

object TaskPlanValidator {
    const val MAX_STEPS = 100

    /** Returns all validation errors; an empty list means the plan is structurally valid. */
    fun validate(plan: TaskPlan): List<String> = buildList {
        if (plan.taskId.isBlank()) add("task_id_empty")
        if (plan.goal.isBlank()) add("goal_empty")
        if (plan.revision < 0L) add("revision_negative")
        if (plan.steps.isEmpty()) add("steps_empty")
        if (plan.steps.size > MAX_STEPS) add("too_many_steps")
        if (plan.steps.any { it.id.isBlank() }) add("step_id_empty")
        if (plan.steps.any { it.description.isBlank() }) add("step_description_empty")
        if (plan.steps.any { it.status != TaskStepStatus.PENDING }) add("non_pending_initial_step")
        if (plan.steps.map { it.id }.distinct().size != plan.steps.size) add("duplicate_step_id")
        if (plan.steps.count { it.status == TaskStepStatus.IN_PROGRESS } > 1) {
            add("multiple_active_steps")
        }
    }
}

object AgentActionPolicy {
    /** Financial operations are never automatable in JARVIS, regardless of model/tool claims. */
    fun evaluate(risk: ActionRisk): PolicyDecision = when (risk) {
        ActionRisk.FINANCIAL -> PolicyDecision.BLOCK
        ActionRisk.EXTERNAL_SEND,
        ActionRisk.PURCHASE,
        ActionRisk.DESTRUCTIVE,
        ActionRisk.SECURITY -> PolicyDecision.CONFIRM_REQUIRED
        ActionRisk.READ_ONLY,
        ActionRisk.NAVIGATION,
        ActionRisk.LOCAL_MUTATION -> PolicyDecision.ALLOW
    }
}

object TaskRunTransitions {
    private val terminal = setOf(
        TaskRunState.SUCCEEDED, TaskRunState.FAILED, TaskRunState.CANCELLED
    )

    fun isTerminal(state: TaskRunState): Boolean = state in terminal

    fun canTransition(from: TaskRunState, to: TaskRunState): Boolean {
        if (from == to || isTerminal(from)) return false
        return when (from) {
            TaskRunState.IDLE -> to == TaskRunState.PLANNING || to == TaskRunState.CANCELLED
            TaskRunState.PLANNING -> to in setOf(
                TaskRunState.RUNNING, TaskRunState.FAILED, TaskRunState.CANCELLED
            )
            TaskRunState.RUNNING -> to in setOf(
                TaskRunState.PAUSED, TaskRunState.WAITING_CONFIRMATION,
                TaskRunState.SUCCEEDED, TaskRunState.FAILED, TaskRunState.CANCELLED
            )
            TaskRunState.PAUSED -> to in setOf(
                TaskRunState.RUNNING, TaskRunState.FAILED, TaskRunState.CANCELLED
            )
            TaskRunState.WAITING_CONFIRMATION -> to in setOf(
                TaskRunState.RUNNING, TaskRunState.FAILED, TaskRunState.CANCELLED
            )
            TaskRunState.SUCCEEDED, TaskRunState.FAILED, TaskRunState.CANCELLED -> false
        }
    }
}

/** Monotonic run generation. A stale coroutine must not continue after STOP or a new run. */
class TaskRunGeneration {
    private var generation: Long = 0L

    @Synchronized
    fun begin(): Long {
        generation += 1L
        return generation
    }

    @Synchronized
    fun cancel(): Long {
        generation += 1L
        return generation
    }

    @Synchronized
    fun isCurrent(token: Long): Boolean = token == generation
}
