package com.kingston.jarvis.control

/** Preflights an entire command chain so no safe-looking prefix runs before a blocked/confirm step. */
enum class DeviceActionGateDecision { ALLOW, BLOCKED, CONFIRM_REQUIRED, STOP }

object DeviceActionSafetyGate {
    fun evaluate(commands: List<DeviceCommand>): DeviceActionGateDecision =
        AgentPolicyGateway.evaluate(commands)
}
