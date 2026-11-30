package com.kingston.jarvis.control

import org.junit.Assert.*
import org.junit.Test

class DeviceCommandParserTest {
    @Test fun commonNavigationAndScreenActionsAreParsedOffline() {
        assertEquals(DeviceCommandType.BACK, DeviceCommandParser.parse("go back")?.single()?.type)
        assertEquals(DeviceCommandType.HOME, DeviceCommandParser.parse("home")?.single()?.type)
        assertEquals(DeviceCommandType.RECENTS, DeviceCommandParser.parse("recent apps")?.single()?.type)
        assertEquals(DeviceCommandType.SCROLL_DOWN, DeviceCommandParser.parse("innum keezha")?.single()?.type)
        assertEquals(DeviceCommandType.MOVE_LEFT, DeviceCommandParser.parse("move left")?.single()?.type)
        assertEquals("Settings", DeviceCommandParser.parse("tap Settings")?.single()?.value)
        assertEquals(DeviceCommandType.READ_SCREEN, DeviceCommandParser.parse("read screen")?.single()?.type)
    }

    @Test fun voiceAndMediaCommandsAreParsedWithoutWakeWordRequirement() {
        assertEquals(DeviceCommandType.OPEN_APP, DeviceCommandParser.parse("Spotify open")?.first()?.type)
        assertEquals(DeviceCommandType.SEARCH_MUSIC, DeviceCommandParser.parse("play a song name")?.single()?.type)
        assertEquals(DeviceCommandType.SEARCH_VIDEO, DeviceCommandParser.parse("search video for Tamil cooking")?.single()?.type)
        assertEquals(DeviceCommandType.SEARCH_WEB, DeviceCommandParser.parse("search the web for Kotlin coroutines")?.single()?.type)
        assertEquals("Tamil Nadu weather", DeviceCommandParser.parse("google Tamil Nadu weather")?.single()?.value)
        assertEquals(listOf(DeviceCommandType.SCROLL_DOWN, DeviceCommandType.SEARCH_WEB), DeviceCommandParser.parse("scroll down then search the web for Kotlin coroutines")?.map { it.type })
        assertEquals("Kotlin coroutines", DeviceCommandParser.parse("back then search for Kotlin coroutines")?.last()?.value)
        assertEquals("cats and dogs", DeviceCommandParser.parse("search for cats and dogs")?.single()?.value)
        assertEquals(listOf(DeviceCommandType.MOVE_LEFT, DeviceCommandType.SCROLL_DOWN), DeviceCommandParser.parse("move left and scroll down")?.map { it.type })
        assertEquals(DeviceCommandType.OPEN_AND_PLAY, DeviceCommandParser.parse("open something and play")?.single()?.type)
        val chain = DeviceCommandParser.parse("Spotify open panni indha song play pannu")
        assertEquals(listOf(DeviceCommandType.OPEN_APP, DeviceCommandType.PLAY_LAST), chain?.map { it.type })
        assertNull("Jarvis alone is ordinary speech, not a wake-word command", DeviceCommandParser.parse("Jarvis"))
        assertEquals(DeviceCommandType.MOVE_LEFT, DeviceCommandParser.parse("Jarvis, move left")?.single()?.type)
    }

    @Test fun stopAndPermissionsAreExplicit() {
        assertEquals(DeviceCommandType.STOP, DeviceCommandParser.parse("STOP")?.single()?.type)
        assertEquals("60", DeviceCommandParser.parse("brightness 60")?.single()?.value)
        assertEquals(DeviceCommandType.VOLUME_UP, DeviceCommandParser.parse("volume up")?.single()?.type)
        assertEquals(DeviceCommandType.PAUSE_MEDIA, DeviceCommandParser.parse("stop music")?.single()?.type)
    }

    @Test fun financeAndSensitiveActionsNeverBecomeAutomaticCommands() {
        assertEquals(DeviceCommandType.BLOCKED, DeviceCommandParser.parse("open bank app")?.single()?.type)
        assertEquals(DeviceCommandType.BLOCKED, DeviceCommandParser.parse("make UPI payment")?.single()?.type)
        assertEquals(DeviceCommandType.CONFIRM_REQUIRED, DeviceCommandParser.parse("send message to my friend")?.single()?.type)
        assertEquals(DeviceCommandType.CONFIRM_REQUIRED, DeviceCommandParser.parse("delete this file")?.single()?.type)
        assertEquals(DeviceCommandType.CONFIRM_REQUIRED, DeviceCommandParser.parse("buy this product")?.single()?.type)
    }

    @Test fun wholeChainPreflightPreventsPartialExecutionBeforeConfirmationOrBlock() {
        val confirmationChain = listOf(DeviceCommand(DeviceCommandType.OPEN_APP, "Spotify"), DeviceCommand(DeviceCommandType.CONFIRM_REQUIRED))
        assertEquals(DeviceActionGateDecision.CONFIRM_REQUIRED, DeviceActionSafetyGate.evaluate(confirmationChain))

        val safeChain = requireNotNull(DeviceCommandParser.parse("Spotify open then play that"))
        assertEquals(DeviceActionGateDecision.ALLOW, DeviceActionSafetyGate.evaluate(safeChain))

        val stopChain = requireNotNull(DeviceCommandParser.parse("Spotify open then STOP"))
        assertEquals(DeviceActionGateDecision.STOP, DeviceActionSafetyGate.evaluate(stopChain))

        val blockedChain = requireNotNull(DeviceCommandParser.parse("open bank app"))
        assertEquals(DeviceActionGateDecision.BLOCKED, DeviceActionSafetyGate.evaluate(blockedChain))
        assertEquals(DeviceActionGateDecision.BLOCKED, DeviceActionSafetyGate.evaluate(listOf(DeviceCommand(DeviceCommandType.TAP, "Pay"))))
        assertEquals(DeviceActionGateDecision.CONFIRM_REQUIRED, DeviceActionSafetyGate.evaluate(listOf(DeviceCommand(DeviceCommandType.TAP, "Send"))))
    }

    @Test fun canLeaveJarvisAndApplySpokenCorrectionsToTheLastStep() {
        assertEquals(DeviceCommandType.HOME, DeviceCommandParser.parse("leave JARVIS app")?.single()?.type)
        assertEquals(DeviceCommandType.HOME, DeviceCommandParser.parse("close Jarvis")?.single()?.type)
        assertEquals(listOf(DeviceCommandType.SCROLL_DOWN),DeviceCommandParser.parse("scroll up, no down")?.map{it.type})
        assertEquals(listOf(DeviceCommandType.OPEN_APP,DeviceCommandType.PAUSE_MEDIA),DeviceCommandParser.parse("open Spotify then play that, actually pause it")?.map{it.type})
        assertEquals(DeviceActionGateDecision.CONFIRM_REQUIRED,DeviceActionSafetyGate.evaluate(requireNotNull(DeviceCommandParser.parse("scroll up, no send a message"))))
    }

    @Test fun multiStepCommandsPreserveOrder() {
        val actions = DeviceCommandParser.parse("move left then scroll down then go back")
        assertEquals(listOf(DeviceCommandType.MOVE_LEFT, DeviceCommandType.SCROLL_DOWN, DeviceCommandType.BACK), actions?.map { it.type })
    }
}
