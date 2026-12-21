package com.kingston.jarvis.control

import com.kingston.jarvis.agent.ActionProposal
import com.kingston.jarvis.agent.AgentToolRegistry
import com.kingston.jarvis.agent.TaskPlan
import com.kingston.jarvis.agent.TaskStep

/**
 * Deterministic offline decomposition for commands already understood by the parser.
 * This is bounded task planning, not a claim of general language-model reasoning.
 */
object DeviceCommandTaskPlanner {
    const val MAX_COMMAND_STEPS = 24

    fun create(goal: String, commands: List<DeviceCommand>): TaskPlan? {
        val cleanGoal = goal.trim().take(500)
        if (cleanGoal.isBlank() || commands.isEmpty() || commands.size > MAX_COMMAND_STEPS) return null
        val steps = commands.mapIndexed { index, command ->
            val detail = command.value.trim().take(120)
            TaskStep(
                id = "device-command-${index + 1}",
                description = if (detail.isBlank()) command.type.name else "${command.type.name}: $detail"
            )
        }
        return TaskPlan(
            taskId = "device-${cleanGoal.hashCode().toUInt().toString(16)}",
            goal = cleanGoal,
            steps = steps
        )
    }

    fun proposal(command: DeviceCommand): ActionProposal? {
        val risk = AgentPolicyGateway.riskFor(command) ?: return null
        val tool = AgentToolRegistry.resolve("device.${command.type.name.lowercase()}") ?: return null
        return ActionProposal(
            toolName = tool.name,
            risk = risk
        )
    }
}
