package com.kingston.jarvis.control

import com.kingston.jarvis.agent.ActionRisk
import com.kingston.jarvis.agent.AgentToolRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCommandTaskPlannerTest {
    @Test fun createsOnePlanStepPerParsedCommand() {
        val commands = listOf(
            DeviceCommand(DeviceCommandType.OPEN_APP, "Settings"),
            DeviceCommand(DeviceCommandType.READ_SCREEN)
        )
        val plan = DeviceCommandTaskPlanner.create("Open Settings then read screen", commands)
        assertNotNull(plan)
        assertEquals(2, plan!!.steps.size)
        assertEquals("device-command-1", plan.steps[0].id)
        assertTrue(plan.steps[0].description.contains("Settings"))
    }

    @Test fun rejectsEmptyAndOversizedPlans() {
        assertNull(DeviceCommandTaskPlanner.create("empty", emptyList()))
        val tooMany = List(DeviceCommandTaskPlanner.MAX_COMMAND_STEPS + 1) {
            DeviceCommand(DeviceCommandType.READ_SCREEN)
        }
        assertNull(DeviceCommandTaskPlanner.create("too many", tooMany))
    }

    @Test fun runtimeRegistryCoversEveryRiskClassifiedDeviceCommand() {
        val executable = DeviceCommandType.values().filter {
            AgentPolicyGateway.riskFor(DeviceCommand(it)) != null
        }
        assertTrue(executable.isNotEmpty())
        executable.forEach { type ->
            assertNotNull("Missing APK runtime tool for $type", AgentToolRegistry.resolve("device.${type.name.lowercase()}"))
            assertNotNull("Missing action proposal for $type", DeviceCommandTaskPlanner.proposal(DeviceCommand(type)))
        }
        assertNull(AgentToolRegistry.resolve("device.stop"))
        assertNull(AgentToolRegistry.resolve("device.blocked"))
        assertTrue(AgentToolRegistry.resolve("device.tap")!!.requiresFreshScreenSnapshot)
    }

    @Test fun commandRisksAreClassifiedAndStopCannotBecomeAnAction() {
        assertEquals(ActionRisk.READ_ONLY, AgentPolicyGateway.riskFor(DeviceCommand(DeviceCommandType.READ_SCREEN)))
        assertEquals(ActionRisk.NAVIGATION, AgentPolicyGateway.riskFor(DeviceCommand(DeviceCommandType.OPEN_APP, "Settings")))
        assertEquals(ActionRisk.LOCAL_MUTATION, AgentPolicyGateway.riskFor(DeviceCommand(DeviceCommandType.TAP, "Search")))
        assertNull(AgentPolicyGateway.riskFor(DeviceCommand(DeviceCommandType.STOP)))
        assertFalse(DeviceCommandTaskPlanner.proposal(DeviceCommand(DeviceCommandType.STOP)) != null)
    }
}
