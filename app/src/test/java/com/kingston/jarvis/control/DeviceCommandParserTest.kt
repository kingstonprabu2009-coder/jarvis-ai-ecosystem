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
    @Test fun recognizesDashboardReadOnlyRequestAndCommonAsrRepairs() {
        assertEquals(DeviceCommandType.READ_DASHBOARD, DeviceCommandParser.parse("read dashboard")?.single()?.type)
        assertEquals(DeviceCommandType.READ_DASHBOARD, DeviceCommandParser.parse("read dash board")?.single()?.type)
        assertEquals(DeviceCommandType.OPEN_APP to "Instagram", DeviceCommandParser.parse("open insta gram app")?.single()?.let { it.type to it.value })
        assertEquals(DeviceCommandType.OPEN_APP to "Instagram", DeviceCommandParser.parse("instagram open pannu")?.single()?.let { it.type to it.value })
        assertEquals(DeviceCommandType.SCROLL_DOWN, DeviceCommandParser.parse("scrol doun")?.single()?.type)
        assertEquals(DeviceCommandType.BLOCKED, DeviceCommandParser.parse("open bank app")?.single()?.type)
    }

    @Test fun oneHundredNoisyCommandVariantsNeverBecomeUnknownOrUnsafeActions() {
        val bases = listOf(
            "scroll down" to DeviceCommandType.SCROLL_DOWN,
            "scroll up" to DeviceCommandType.SCROLL_UP,
            "go back" to DeviceCommandType.BACK,
            "read dashboard" to DeviceCommandType.READ_DASHBOARD,
            "open insta gram" to DeviceCommandType.OPEN_APP,
            "open you tube" to DeviceCommandType.OPEN_APP,
            "open spot ify" to DeviceCommandType.OPEN_APP,
            "volume up" to DeviceCommandType.VOLUME_UP,
            "mute" to DeviceCommandType.MUTE,
            "move left" to DeviceCommandType.MOVE_LEFT
        )
        val prefixes = listOf("", "Jarvis, ")
        val suffixes = listOf("", ".", "!", " pannu", " pannunga")
        var checked = 0
        bases.forEach { (base, expected) ->
            prefixes.forEach { prefix ->
                suffixes.forEach { suffix ->
                    val utterance = prefix + base + suffix
                    val parsed = DeviceCommandParser.parse(utterance)
                    assertNotNull("No parse for $utterance", parsed)
                    assertEquals("Wrong parse for $utterance", expected, parsed!!.single().type)
                    checked++
                }
            }
        }
        assertEquals(100, checked)
        val risky = listOf("make UPI payment", "open bank app", "send message to my friend", "delete this file", "buy this product")
        repeat(20) { risky.forEach { utterance ->
            val parsed = requireNotNull(DeviceCommandParser.parse(utterance))
            assertTrue("Unsafe action escaped policy: $utterance", parsed.any { it.type == DeviceCommandType.BLOCKED || it.type == DeviceCommandType.CONFIRM_REQUIRED })
        } }
    }

    @Test fun dashboardFormatterReportsExactLabelsReadTimeAndOnlyExplicitDateRange() {
        val text = "Account insights\nViews\n1,234\nLast 7 days\nProfile activity\n56"
        val report = DashboardSnapshotFormatter.format("com.instagram.android", text, text, "2026-12-01 12:30:00")
        assertTrue(report.contains("Views"))
        assertTrue(report.contains("1,234"))
        assertTrue(report.contains("Last 7 days"))
        assertTrue(report.contains("2026-12-01 12:30:00"))
        assertTrue(report.contains("two identical Accessibility reads"))
        assertTrue(report.contains("off-screen sections are not claimed"))
    }

    @Test fun dashboardFormatterRefusesToReportWhenSecondReadDiffers() {
        val report = DashboardSnapshotFormatter.format("com.instagram.android", "Views\n100", "Views\n101", "2026-12-01 12:30:00")
        assertTrue(report.startsWith("Dashboard read not verified:"))
        assertFalse(report.contains("100"))
        assertFalse(report.contains("101"))
    }

}
