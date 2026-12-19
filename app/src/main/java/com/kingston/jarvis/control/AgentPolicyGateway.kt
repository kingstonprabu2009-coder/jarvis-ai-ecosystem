package com.kingston.jarvis.control

import com.kingston.jarvis.agent.ActionRisk
import com.kingston.jarvis.agent.AgentActionPolicy
import com.kingston.jarvis.agent.PolicyDecision
import com.kingston.jarvis.security.SafetyPolicy

/**
 * Single adapter from parsed device commands to JARVIS-owned risk policy.
 * Provider/model output never overrides this decision.
 */
object AgentPolicyGateway {
    fun riskFor(command: DeviceCommand): ActionRisk? = when (command.type) {
        DeviceCommandType.READ_SCREEN,
        DeviceCommandType.READ_DASHBOARD,
        DeviceCommandType.SHOW_APP_DASHBOARD,
        DeviceCommandType.CLARIFY -> ActionRisk.READ_ONLY

        DeviceCommandType.BACK,
        DeviceCommandType.HOME,
        DeviceCommandType.RECENTS,
        DeviceCommandType.SCROLL_UP,
        DeviceCommandType.SCROLL_DOWN,
        DeviceCommandType.MOVE_LEFT,
        DeviceCommandType.MOVE_RIGHT,
        DeviceCommandType.MOVE_UP,
        DeviceCommandType.MOVE_DOWN,
        DeviceCommandType.OPEN_APP,
        DeviceCommandType.SEARCH_WEB,
        DeviceCommandType.SEARCH_MUSIC,
        DeviceCommandType.SEARCH_VIDEO,
        DeviceCommandType.OPEN_AND_PLAY,
        DeviceCommandType.PLAY_LAST,
        DeviceCommandType.PAUSE_MEDIA,
        DeviceCommandType.VOLUME_UP,
        DeviceCommandType.VOLUME_DOWN,
        DeviceCommandType.MUTE -> ActionRisk.NAVIGATION

        DeviceCommandType.TAP,
        DeviceCommandType.TYPE_TEXT,
        DeviceCommandType.BRIGHTNESS,
        DeviceCommandType.STOP_SCROLL,
        DeviceCommandType.UNDO -> ActionRisk.LOCAL_MUTATION

        DeviceCommandType.STOP,
        DeviceCommandType.BLOCKED,
        DeviceCommandType.CONFIRM_REQUIRED -> null
    }

    fun evaluate(command: DeviceCommand): DeviceActionGateDecision {
        if (command.type == DeviceCommandType.STOP) return DeviceActionGateDecision.STOP
        if (command.type == DeviceCommandType.BLOCKED ||
            SafetyPolicy.isFinancialIntent(command.value) ||
            SafetyPolicy.isRestrictedIntent(command.value) ||
            SafetyPolicy.isBlockedPackage(command.value)
        ) return DeviceActionGateDecision.BLOCKED

        if (command.type == DeviceCommandType.CONFIRM_REQUIRED ||
            SafetyPolicy.requiresConfirmation(command.value)
        ) return DeviceActionGateDecision.CONFIRM_REQUIRED

        val risk = riskFor(command) ?: return DeviceActionGateDecision.BLOCKED
        return when (AgentActionPolicy.evaluate(risk)) {
            PolicyDecision.ALLOW -> DeviceActionGateDecision.ALLOW
            PolicyDecision.CONFIRM_REQUIRED -> DeviceActionGateDecision.CONFIRM_REQUIRED
            PolicyDecision.BLOCK -> DeviceActionGateDecision.BLOCKED
        }
    }

    /** Preflight the complete chain before any command in it is executed. */
    fun evaluate(commands: List<DeviceCommand>): DeviceActionGateDecision {
        if (commands.isEmpty()) return DeviceActionGateDecision.BLOCKED
        if (commands.any { it.type == DeviceCommandType.STOP }) return DeviceActionGateDecision.STOP
        val decisions = commands.map(::evaluate)
        return when {
            decisions.any { it == DeviceActionGateDecision.BLOCKED } -> DeviceActionGateDecision.BLOCKED
            decisions.any { it == DeviceActionGateDecision.CONFIRM_REQUIRED } -> DeviceActionGateDecision.CONFIRM_REQUIRED
            else -> DeviceActionGateDecision.ALLOW
        }
    }
}
