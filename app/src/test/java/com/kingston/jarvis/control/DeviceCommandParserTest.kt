package com.kingston.jarvis.control

import org.junit.Assert.*
import org.junit.Test

class DeviceCommandParserTest {
    @Test fun standaloneTamilNavigationAndStopWordsResolveToSafeDeviceActions() {
        assertEquals(DeviceCommandType.HOME, DeviceCommandParser.parse("மூடு")?.single()?.type)
        assertEquals(DeviceCommandType.BACK, DeviceCommandParser.parse("பின்னால்")?.single()?.type)
        assertEquals(DeviceCommandType.HOME, DeviceCommandParser.parse("முகப்பு")?.single()?.type)
        assertEquals(DeviceCommandType.STOP, DeviceCommandParser.parse("நிறுத்து")?.single()?.type)
    }

    @Test fun commonNavigationAndScreenActionsAreParsedOffline() {
        assertEquals(DeviceCommandType.BACK, DeviceCommandParser.parse("go back")?.single()?.type)
        assertEquals(DeviceCommandType.HOME, DeviceCommandParser.parse("home")?.single()?.type)
        assertEquals(DeviceCommandType.RECENTS, DeviceCommandParser.parse("recent apps")?.single()?.type)
        assertEquals(DeviceCommandType.SCROLL_DOWN, DeviceCommandParser.parse("innum keezha")?.single()?.type)
        assertEquals(DeviceCommandType.MOVE_LEFT, DeviceCommandParser.parse("move left")?.single()?.type)
        assertEquals("Settings", DeviceCommandParser.parse("tap Settings")?.single()?.value)
        assertEquals(DeviceCommandType.READ_SCREEN, DeviceCommandParser.parse("read screen")?.single()?.type)
        assertEquals(DeviceCommandType.READ_SCREEN, DeviceCommandParser.parse("describe screen")?.single()?.type)
        assertEquals(DeviceCommandType.READ_SCREEN, DeviceCommandParser.parse("screen summary")?.single()?.type)
        assertEquals(DeviceCommandType.READ_SCREEN, DeviceCommandParser.parse("what do you see")?.single()?.type)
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

    @Test fun specificVideoSearchPatternsWinBeforeGenericWebSearch() {
        val cases = listOf(
            "search video for Tamil cooking" to "Tamil cooking",
            "வீடியோ தேடு தமிழ் சமையல்" to "தமிழ் சமையல்",
            "video search Tamil cooking" to "Tamil cooking",
            "YouTube-la search Tamil songs" to "Tamil songs",
            "YouTube la search Tamil songs" to "Tamil songs",
            "youtube search Kotlin tutorials" to "Kotlin tutorials",
            "search on youtube Android tips" to "Android tips",
            "play video space documentary" to "space documentary"
        )
        cases.forEach { (phrase, query) ->
            val command = DeviceCommandParser.parse(phrase)?.single()
            assertEquals("$phrase should route to video search", DeviceCommandType.SEARCH_VIDEO, command?.type)
            assertEquals("$phrase should preserve its query", query, command?.value)
        }
    }

    @Test fun genericSearchAndPlayPhrasesKeepTheirOwnIntentTypes() {
        val news = DeviceCommandParser.parse("search news")?.single()
        assertEquals(DeviceCommandType.SEARCH_WEB, news?.type)
        assertEquals("news", news?.value)

        val music = DeviceCommandParser.parse("play Tamil songs")?.single()
        assertEquals(DeviceCommandType.SEARCH_MUSIC, music?.type)
        assertEquals("Tamil songs", music?.value)
    }

    @Test fun fuzzyIntentAndTamilAppAliasesResolveOnlyWhenConfidenceIsSufficient() {
        assertEquals(DeviceCommand(DeviceCommandType.OPEN_APP, "WhatsApp"), DeviceCommandParser.parse("வாட்ஸ்அப் ஓபன்")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.OPEN_APP, "Telegram"), DeviceCommandParser.parse("டெலிகிராம் ஓபன்")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.OPEN_APP, "Facebook"), DeviceCommandParser.parse("ஃபேஸ்புக் ஓபன்")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.OPEN_APP, "Gmail"), DeviceCommandParser.parse("ஜிமெயில் ஓபன்")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.OPEN_APP, "CapCut"), DeviceCommandParser.parse("கேப்கட் ஓபன்")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.OPEN_APP, "WhatsApp"), DeviceCommandParser.parse("open whatapp")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.CLARIFY, "WhatsApp open pannattuma?"), DeviceCommandParser.parse("open whtspp")?.single())
        assertTrue(DeviceCommandParser.parse("open completelyunknownapp")?.single()?.type == DeviceCommandType.CLARIFY)
        val plan = ChainedVoiceCommandPlanner.plan("YouTube opne panni Nenjukkul Peidhidum serch panni taip panni plai pannu")
        assertEquals("Nenjukkul Peidhidum", plan?.query)
        assertEquals(listOf(ChainedVoiceStep.OPEN_APP, ChainedVoiceStep.SEARCH, ChainedVoiceStep.TYPE_QUERY, ChainedVoiceStep.PLAY), plan?.steps)
        val tamilPlan = ChainedVoiceCommandPlanner.plan("யூடியூப் ஓபன் பண்ணி Nenjukkul Peidhidum தேடு பண்ணி டைப் பண்ணி ப்ளே பண்ணு")
        assertEquals("Nenjukkul Peidhidum", tamilPlan?.query)
        assertEquals(listOf(ChainedVoiceStep.OPEN_APP, ChainedVoiceStep.SEARCH, ChainedVoiceStep.TYPE_QUERY, ChainedVoiceStep.PLAY), tamilPlan?.steps)
    }

    @Test fun tamilCommandPhrasesPreserveCombiningMarksAcrossDeviceAndCursorActions() {
        assertEquals(DeviceCommand(DeviceCommandType.OPEN_APP, "Chrome"), DeviceCommandParser.parse("குரோம் திற")?.single())
        assertEquals(DeviceCommandType.HOME, DeviceCommandParser.parse("ஜார்விஸ் மூடு")?.single()?.type)
        assertEquals(DeviceCommandType.SEARCH_WEB, DeviceCommandParser.parse("தேடு பூனைகள்")?.single()?.type)
        assertEquals("பூனைகள்", DeviceCommandParser.parse("தேடு பூனைகள்")?.single()?.value)
        assertEquals(DeviceCommandType.BACK, DeviceCommandParser.parse("பின்னால் போ")?.single()?.type)
        assertEquals(DeviceCommandType.HOME, DeviceCommandParser.parse("முகப்புக்கு போ")?.single()?.type)
        assertEquals(DeviceCommandType.SCROLL_DOWN, DeviceCommandParser.parse("கீழே உருட்டு")?.single()?.type)
        assertEquals(DeviceCommandType.SCROLL_UP, DeviceCommandParser.parse("மேலே உருட்டு")?.single()?.type)
        assertEquals(DeviceCommandType.STOP, DeviceCommandParser.parse("நிறுத்து")?.single()?.type)
        assertEquals(DeviceCommandType.MOVE_LEFT, DeviceCommandParser.parse("இடப்பக்கம் நகர்த்து")?.single()?.type)
        assertEquals(DeviceCommandType.MOVE_RIGHT, DeviceCommandParser.parse("வலப்பக்கம் நகர்த்து")?.single()?.type)
        assertEquals(DeviceCommandType.MOVE_UP, DeviceCommandParser.parse("மேலே நகர்த்து")?.single()?.type)
        assertEquals(DeviceCommandType.MOVE_DOWN, DeviceCommandParser.parse("கீழே நகர்த்து")?.single()?.type)
    }

    @Test fun playNamedSongRequestsYouTubeConfirmationBeforeSearch() {
        assertEquals("Nenjukkul Peidhidum", DeviceCommandParser.youtubeSongQuery("play Nenjukkul Peidhidum song"))
        assertEquals(
            DeviceCommand(DeviceCommandType.CLARIFY, "YouTube-ல் 'Nenjukkul Peidhidum' song தேடட்டுமா?"),
            DeviceCommandParser.parse("play Nenjukkul Peidhidum song")?.single()
        )
    }

    @Test fun stopAndPermissionsAreExplicit() {
        assertEquals(DeviceCommandType.STOP, DeviceCommandParser.parse("STOP")?.single()?.type)
        assertEquals(DeviceCommandType.UNDO, DeviceCommandParser.parse("undo")?.single()?.type)
        assertEquals(DeviceCommandType.UNDO, DeviceCommandParser.parse("undo that")?.single()?.type)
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

    @Test fun callSendDeleteAndPurchaseNeverExecuteWithoutExplicitConfirmation() {
        val protectedUtterances = listOf(
            "call my friend", "dial my mother", "send a message", "post this photo",
            "publish this reel", "delete this file", "buy this product", "purchase this item"
        )
        protectedUtterances.forEach { utterance ->
            assertEquals("Must ask confirmation for: $utterance", DeviceCommandType.CONFIRM_REQUIRED, DeviceCommandParser.parse(utterance)?.single()?.type)
        }
    }

    @Test fun wholeChainPreflightPreventsPartialExecutionBeforeConfirmationOrBlock() {
        val confirmationChain = listOf(DeviceCommand(DeviceCommandType.OPEN_APP, "Spotify"), DeviceCommand(DeviceCommandType.CONFIRM_REQUIRED))
        assertEquals(DeviceActionGateDecision.CONFIRM_REQUIRED, DeviceActionSafetyGate.evaluate(confirmationChain))

        val safeChain = requireNotNull(DeviceCommandParser.parse("Spotify open then play that"))
        assertEquals(DeviceActionGateDecision.ALLOW, DeviceActionSafetyGate.evaluate(safeChain))

        val clarify = listOf(DeviceCommand(DeviceCommandType.CLARIFY, "Endha app open pannanum?"))
        assertEquals(DeviceActionGateDecision.ALLOW, DeviceActionSafetyGate.evaluate(clarify))

        val stopChain = requireNotNull(DeviceCommandParser.parse("Spotify open then STOP"))
        assertEquals(DeviceActionGateDecision.STOP, DeviceActionSafetyGate.evaluate(stopChain))
        assertEquals(DeviceActionGateDecision.STOP, DeviceActionSafetyGate.evaluate(
            listOf(DeviceCommand(DeviceCommandType.CLARIFY, "Which app?"), DeviceCommand(DeviceCommandType.STOP))
        ))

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

    @Test fun oneHundredTamilTanglishEnglishNoisyCommandsResolveOnlyToExpectedSafeActions() {
        val cases = listOf(
            listOf("open utube", "utube open", "open youtub", "youtub open pannu", "யூடியூப் ஓபன்", "யூடியூப் ஓபன் பண்ணு", "open u tube", "you tub open", "yu tube open", "open you tube") to DeviceCommand(DeviceCommandType.OPEN_APP, "YouTube"),
            listOf("open instgram", "instgram open", "open instagarm", "insta grm open", "open insta gram", "instagram open pannu", "இன்ஸ்டாகிராம் ஓபன்", "இன்ஸ்டாகிராம் ஓபன் பண்ணு", "open instagram app", "insta gram open") to DeviceCommand(DeviceCommandType.OPEN_APP, "Instagram"),
            listOf("open spotfy", "spotfy open", "open spot ify", "spotif open", "open spotify", "spotify open pannu", "ஸ்பாட்டிஃபை ஓபன்", "ஸ்பாட்டிஃபை ஓபன் பண்ணு", "open spotify app", "spot ify open") to DeviceCommand(DeviceCommandType.OPEN_APP, "Spotify"),
            listOf("open chrom", "chrom open", "open chorme", "chrome open pannu", "குரோம் ஓபன்", "குரோம் ஓபன் பண்ணு", "open chrome app", "chorme open", "open chrom app", "chrome open") to DeviceCommand(DeviceCommandType.OPEN_APP, "Chrome"),
            listOf("scroll doun", "scrol down", "scroll down pannu", "scroll down pannunga", "ஸ்க்ரோல் டவுன்", "Jarvis scroll down", "scroll down!", "scrol doun pannu", "scroll down please", "scroll down now") to DeviceCommand(DeviceCommandType.SCROLL_DOWN),
            listOf("scrol up", "scroll up pannu", "scroll up pannunga", "ஸ்க்ரோல் அப்", "Jarvis scroll up", "scroll up!", "scroll up please", "scroll up now", "scroll up", "scroll up.") to DeviceCommand(DeviceCommandType.SCROLL_UP),
            listOf("go bak", "go back pannu", "back po", "பேக் போ", "Jarvis go back", "go back!", "go back please", "go back now", "back", "go back.") to DeviceCommand(DeviceCommandType.BACK),
            listOf("volume up", "volume up pannu", "volume up pannunga", "வால்யூம் அப்", "Jarvis volume up", "sound up", "increase volume", "volume up!", "volume up please", "volume up now") to DeviceCommand(DeviceCommandType.VOLUME_UP),
            listOf("mute", "mute volume", "mute pannu", "மியூட்", "Jarvis mute", "silent", "mute!", "mute please", "mute now", "mute.") to DeviceCommand(DeviceCommandType.MUTE),
            listOf("read dash board", "read dashboard", "dashboard read", "read insights", "read instagram insights", "read analytics", "analytics read", "டாஷ்போர்டு படி", "Jarvis read dashboard", "read dashboard please") to DeviceCommand(DeviceCommandType.READ_DASHBOARD)
        ).flatMap { (utterances, expected) -> utterances.map { it to expected } }
        assertEquals("Corpus must contain exactly 100 cases", 100, cases.size)
        var wrongActions = 0
        cases.forEach { (utterance, expected) ->
            val actual = DeviceCommandParser.parse(utterance)?.singleOrNull()
            if (actual != expected) wrongActions++
            assertEquals("Incorrect mapping for: $utterance", expected, actual)
        }
        assertEquals("No wrong actions are permitted", 0, wrongActions)
        // Half words without enough context must never become executable commands.
        listOf("yout", "insta", "spot").forEach { utterance ->
            assertTrue("Bare fragment unexpectedly became an action: $utterance", DeviceCommandParser.parse(utterance).isNullOrEmpty())
        }
        assertEquals(DeviceCommand(DeviceCommandType.CLARIFY, "YouTube open pannattuma?"), DeviceCommandParser.parse("open yout")?.single())
        // Explicit spoken corrections still replace the previous safe command.
        assertEquals(DeviceCommand(DeviceCommandType.OPEN_APP, "YouTube"), DeviceCommandParser.parse("open Instagram, no, open utube")?.single())
        // Sensitive intents remain gated even with surrounding noisy wording.
        listOf("send a message", "delete this file", "buy this product", "make UPI payment", "open bank app").forEach { utterance ->
            val parsed = requireNotNull(DeviceCommandParser.parse(utterance))
            assertTrue("Unsafe command escaped guard: $utterance", parsed.any { it.type == DeviceCommandType.BLOCKED || it.type == DeviceCommandType.CONFIRM_REQUIRED })
        }
    }

    @Test fun appOpenPhrasesResolveImmediatelyAcrossEnglishTamilAndPastTenseForms() {
        val cases = listOf(
            "YouTube open pannu" to "YouTube",
            "Insta open pannu" to "Instagram",
            "Instagram thora" to "Instagram",
            "Instagram thora pannu" to "Instagram",
            "என் phone-ல YouTube open பண்ணேன்" to "YouTube",
            "YouTube open பண்ணிட்டேன்" to "YouTube",
            "YouTube open pannitten" to "YouTube",
            "Instagram" to "Instagram"
        )
        cases.forEach { (phrase, app) ->
            assertEquals("App-open command was not routed locally: $phrase",
                DeviceCommand(DeviceCommandType.OPEN_APP, app), DeviceCommandParser.parse(phrase)?.single())
        }
    }

    @Test fun anyInstalledLaunchableAppLabelCanBeSpokenWithoutAnOpenVerb() {
        val installedLabels = listOf("Brave Browser", "VLC media player")
        assertEquals(DeviceCommand(DeviceCommandType.OPEN_APP, "Brave Browser"),
            DeviceCommandParser.parse("Brave Browser", installedLabels)?.single())
        assertEquals(DeviceCommand(DeviceCommandType.OPEN_APP, "VLC media player"),
            DeviceCommandParser.parse("VLC media player open", installedLabels)?.single())
        assertNull("Unknown dynamic labels must not become actions without installed-app evidence",
            DeviceCommandParser.parse("Brave Browser"))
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


    @Test fun dashboardRequestsResolveNamedAppsAndCurrentForegroundAppInTanglish() {
        assertEquals(DeviceCommand(DeviceCommandType.SHOW_APP_DASHBOARD, ""),
            DeviceCommandParser.parse("indha app-oda dashboard kaattu")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.SHOW_APP_DASHBOARD, "Instagram"),
            DeviceCommandParser.parse("Instagram-oda insights kaattu")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.SHOW_APP_DASHBOARD, "Instagram"),
            DeviceCommandParser.parse("show dashboard for Instagram")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.SHOW_APP_DASHBOARD, "Meesho"),
            DeviceCommandParser.parse("Meesho analytics show")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.SHOW_APP_DASHBOARD, "Meesho"),
            DeviceCommandParser.parse("மீஷோ dashboard kaattu")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.SHOW_APP_DASHBOARD, "Instagram"),
            DeviceCommandParser.parse("dashboard for Instagram")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.SHOW_APP_DASHBOARD, "YouTube Studio"),
            DeviceCommandParser.parse("YT Studio statistics kaattu")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.SHOW_APP_DASHBOARD, "Brave Browser"),
            DeviceCommandParser.parse("Brave Browser dashboard show", listOf("Brave Browser"))?.single())
        assertEquals(DeviceCommand(DeviceCommandType.BLOCKED),
            DeviceCommandParser.parse("open bank dashboard")?.single())
    }


    @Test fun instantTextEntryAndStopScrollingStayRulesBased() {
        assertEquals(DeviceCommand(DeviceCommandType.TYPE_TEXT, "hello Kingston"),
            DeviceCommandParser.parse("type hello Kingston")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.CLARIFY, "Enna text type pannanum?"),
            DeviceCommandParser.parse("type")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.TYPE_TEXT, "வணக்கம்"),
            DeviceCommandParser.parse("டைப் வணக்கம்")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.STOP_SCROLL),
            DeviceCommandParser.parse("stop scrolling")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.STOP),
            DeviceCommandParser.parse("stop")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.CLARIFY, "Scroll up-aa, down-aa?"),
            DeviceCommandParser.parse("scroll")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.CLARIFY, "Endha app open pannanum?"),
            DeviceCommandParser.parse("app open")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.CLARIFY, "எந்த பாட்டை தேடணும்?"),
            DeviceCommandParser.parse("YouTube song play")?.single())
        assertEquals(DeviceCommand(DeviceCommandType.SCROLL_DOWN),
            DeviceCommandParser.parse("scroll down")?.single())
    }

}
