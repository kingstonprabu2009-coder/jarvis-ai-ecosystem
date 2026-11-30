package com.kingston.jarvis.control

import com.kingston.jarvis.security.SafetyPolicy

enum class DeviceActionGateDecision { ALLOW, BLOCKED, CONFIRM_REQUIRED, STOP }

/** Preflights an entire command chain so no safe-looking prefix runs before a blocked/confirm step. */
object DeviceActionSafetyGate {
    fun evaluate(commands: List<DeviceCommand>): DeviceActionGateDecision {
        if (commands.isEmpty()) return DeviceActionGateDecision.BLOCKED
        if (commands.any { it.type == DeviceCommandType.STOP }) return DeviceActionGateDecision.STOP
        if (commands.any { command ->
                command.type == DeviceCommandType.BLOCKED ||
                    SafetyPolicy.isFinancialIntent(command.value) ||
                    SafetyPolicy.isRestrictedIntent(command.value) ||
                    SafetyPolicy.isBlockedPackage(command.value)
            }) return DeviceActionGateDecision.BLOCKED
        if (commands.any { command ->
                command.type == DeviceCommandType.CONFIRM_REQUIRED || SafetyPolicy.requiresConfirmation(command.value)
            }) return DeviceActionGateDecision.CONFIRM_REQUIRED
        return DeviceActionGateDecision.ALLOW
    }
}
