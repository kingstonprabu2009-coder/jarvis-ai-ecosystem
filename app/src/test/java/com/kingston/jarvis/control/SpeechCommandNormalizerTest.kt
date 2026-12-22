package com.kingston.jarvis.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechCommandNormalizerTest {
    @Test fun thirtyCorrectTamilAndMixedSentencesRemainExactlyUnchanged() {
        val correct = listOf(
            "கேக்குதா?", "இது கேக்குதா?", "நான் நல்லா இருக்கேன்.", "நீங்கள் எப்படி இருக்கீங்க?",
            "எனக்கு இது புரியுது.", "இப்போ என்ன செய்யலாம்?", "நாளைக்கு பேசலாம்.", "ரொம்ப நன்றி!",
            "சரி, அப்படியே செய்.", "இது சரியான பதில்.", "யூடியூப் ஓபன் பண்ணு.", "இன்ஸ்டாகிராம் ஓபன் பண்ணு.",
            "ஸ்பாட்டிஃபை ஓபன் பண்ணு.", "குரோம் ஓபன் பண்ணு.", "ஸ்க்ரோல் டவுன் பண்ணு.",
            "வால்யூம் அப் பண்ணு.", "பேக் போ.", "டாஷ்போர்டு படி.", "ஜார்விஸ் பேசு.", "அந்த சேவை நல்லா இருக்கு.",
            "நான் YouTube-ல் பாடல் தேடுகிறேன்.", "Can you hear me?", "Hello, how are you?",
            "இன்று weather எப்படி இருக்கு?", "எனக்கு help வேணும்.", "அந்த video நல்லா இருக்கு.",
            "நான் இப்போ வீட்டில் இருக்கேன்.", "இது என் புதிய phone.", "சத்தம் கொஞ்சம் குறை.", "மீண்டும் ஒருமுறை சொல்லு."
        )
        assertEquals(30, correct.size)
        correct.forEach { sentence -> assertEquals("Correct sentence changed: $sentence", sentence, SpeechCommandNormalizer.correctForDisplay(sentence)) }
    }

    @Test fun thirtyWrongWordFormsAreCorrectedOnlyAtLexicalBoundaries() {
        val rules = com.kingston.jarvis.voice.VoiceLexiconData.correctionRules()
        assertEquals(32, rules.size)
        rules.forEach { rule ->
            if (rule.wakeWordOnly) {
                assertEquals("Wrong ASR correction for ${rule.wrong}", rule.correct, com.kingston.jarvis.voice.TamilSpeechText.normalizeAsrTranscript(rule.wrong))
                assertEquals("Wake alias not canonicalized for ${rule.wrong}", "JARVIS", SpeechCommandNormalizer.correctForDisplay(rule.wrong))
            } else {
                assertEquals("Wrong correction for ${rule.wrong}", rule.correct, SpeechCommandNormalizer.correctForDisplay(rule.wrong))
            }
        }
        assertEquals("JARVIS, கேக்குதா?", SpeechCommandNormalizer.correctForDisplay("சார்வீஸ், கேக்குதா?"))
        assertEquals("கேக்குதா?", SpeechCommandNormalizer.correctForDisplay("கேக்குதா?"))
        assertTrue(SpeechCommandNormalizer.correctForDisplay("சார்வீஸ்க்கு") == "சார்வீஸ்க்கு")
    }

    @Test fun wakeWordAliasesAreFuzzyAndRestrictedToTheFirstTwoWords() {
        val wrongWakeWords = listOf("Tarvis", "Darvis", "Dari", "Zaris", "Kami", "டார்விஸ்", "ஜாரி", "சார்வீஸ்", "ஆர்வீஸ்", "சேர்வீஸ்", "சேதாவி", "ஜார்வி", "Jarvi", "Jarvy")
        assertEquals("Every requested wake alias must have a regression case", 14, wrongWakeWords.size)
        wrongWakeWords.forEach { alias ->
            assertEquals("JARVIS கேக்குதா?", SpeechCommandNormalizer.correctForDisplay("$alias கேக்குதா?"))
        }
        assertEquals("Hey JARVIS கேக்குதா?", SpeechCommandNormalizer.correctForDisplay("Hey சேதாவி கேக்குதா?"))
        assertEquals("Hey JARVIS கேக்குதா?", SpeechCommandNormalizer.correctForDisplay("Hey Jarvi கேக்குதா?"))
        assertEquals("Hello JARVIS கேக்குதா?", SpeechCommandNormalizer.correctForDisplay("Hello Jarvy கேக்குதா?"))
        assertEquals("Hello, JARVIS கேக்குதா?", SpeechCommandNormalizer.correctForDisplay("Hello, Jarvy கேக்குதா?"))
        assertEquals("நான் Dari சொன்னேன்", SpeechCommandNormalizer.correctForDisplay("நான் Dari சொன்னேன்"))
        assertEquals("நான் சார்வீஸ் சொன்னேன்", SpeechCommandNormalizer.correctForDisplay("நான் சார்வீஸ் சொன்னேன்"))
        assertEquals("நான் ஜார்வி சொன்னேன்", SpeechCommandNormalizer.correctForDisplay("நான் ஜார்வி சொன்னேன்"))
        assertEquals("நான் Jarvi சொன்னேன்", SpeechCommandNormalizer.correctForDisplay("நான் Jarvi சொன்னேன்"))
        assertEquals("நான் Tarvis சொன்னேன்", SpeechCommandNormalizer.correctForDisplay("நான் Tarvis சொன்னேன்"))
        assertEquals("நான் டார்விஸ் சொன்னேன்", SpeechCommandNormalizer.correctForDisplay("நான் டார்விஸ் சொன்னேன்"))
        assertEquals("Hey, JARVIS கேக்குதா?", SpeechCommandNormalizer.correctForDisplay("Hey, டார்விஸ் கேக்குதா?"))
        assertEquals("ஜார்விஸ் பேசு", SpeechCommandNormalizer.correctForDisplay("ஜார்விஸ் பேசு"))
        assertEquals("ஜார்விஸ்", SpeechCommandNormalizer.correctForDisplay("ஜார்விஸ்"))
        assertEquals("கேக்குதா?", SpeechCommandNormalizer.correctForDisplay("கேக்குதா?"))
        assertEquals("JARVIS கேக்குதா?", SpeechCommandNormalizer.correctForDisplay("JarviS கேக்குதா?"))
    }


    @Test fun sherpaHotwordsComeFromTheSingleLexiconAndKeepCommonTamilWords() {
        val phrases = com.kingston.jarvis.voice.VoiceLexiconData.sherpaHotwordPhrases()
        assertTrue("JARVIS Tamil pronunciation missing", phrases.contains("ஜார்விஸ்"))
        assertTrue("YouTube Tamil pronunciation missing", phrases.contains("யூடியூப்"))
        assertTrue("Instagram Tamil pronunciation missing", phrases.contains("இன்ஸ்டாகிராம்"))
        assertTrue("WhatsApp Tamil pronunciation missing", phrases.contains("வாட்ஸ்அப்"))
        assertEquals("Reviewed app-name corpus must remain unchanged", 25, com.kingston.jarvis.voice.VoiceLexiconData.appNames().size)
        assertTrue("User's exact common word missing", phrases.contains("கேக்குதா"))
        assertTrue("Hotword list unexpectedly empty", phrases.size >= 50)
        assertTrue("Hotwords must stay in Tamil script", phrases.all { phrase -> phrase.any { it in '\u0B80'..'\u0BFF' } })
        val encoded = com.kingston.jarvis.voice.SherpaHotwordText.forStreamingRecognizer(phrases)
        assertTrue("Sherpa hotword phrases were not separated", encoded.contains("/"))
        assertTrue("Tamil grapheme input was not token separated", encoded.contains("ஜ ா ர ் வ ி ஸ ்"))
    }

    @Test fun correctAsrTranscriptLeavesKekuthaaUnchanged() {
        assertEquals("கேக்குதா?", com.kingston.jarvis.voice.TamilSpeechText.normalizeAsrTranscript("கேக்குதா?"))
        assertEquals("இது கேக்குதா?", com.kingston.jarvis.voice.TamilSpeechText.normalizeAsrTranscript("இது கேக்குதா?"))
    }

    @Test fun asrTranscriptPathPreservesMixedTamilEnglishContentAndDoesNotRewriteEmbeddedWakeAliases() {
        assertEquals("ரதிமா songs", SpeechCommandNormalizer.correctAsrTranscript("ரதிமா songs"))
        assertEquals("நான் Jarvi songs கேட்டேன்", SpeechCommandNormalizer.correctAsrTranscript("நான் Jarvi songs கேட்டேன்"))
        assertEquals("Jarvi songs", SpeechCommandNormalizer.correctAsrTranscript("Jarvi songs"))
    }

    @Test fun commandModeTamilPhoneticsCorrectOnlyHighConfidenceCandidates() {
        assertEquals("கீழப்போ", SpeechCommandNormalizer.normalizeCommand("கீழப்பம்"))
        assertEquals("YouTube open", SpeechCommandNormalizer.normalizeCommand("YouTube open பண்ணேன்"))
        assertEquals("YouTube open", SpeechCommandNormalizer.normalizeCommand("YouTube open pannen"))
        assertEquals("YouTube open", SpeechCommandNormalizer.normalizeCommand("YouTube open பண்ணிட்டேன்"))
        assertEquals("YouTube open", SpeechCommandNormalizer.normalizeCommand("YouTube open pannitten"))
        assertEquals("Instagram open", SpeechCommandNormalizer.normalizeCommand("Instagram thora"))
        assertEquals("கேக்குதா?", SpeechCommandNormalizer.correctForDisplay("கேக்குதா?"))
        assertEquals("நாளைக்கு பள்ளிக்கு போகணும்", SpeechCommandNormalizer.normalizeCommand("நாளைக்கு பள்ளிக்கு போகணும்"))
        assertEquals("play Nenjukkul Peidhidum song", SpeechCommandNormalizer.normalizeCommand("play Nenjukkul Peidhidum song"))
        assertEquals("நான் நல்லா இருக்கேன்.", SpeechCommandNormalizer.correctForDisplay("நான் நல்லா இருக்கேன்."))
    }


    @Test fun tamilDeviceAndCursorCommandsKeepCombiningMarksDuringNormalization() {
        val phrases = mapOf(
            "குரோம் திற" to "Chrome open",
            "ஜார்விஸ் மூடு" to "close jarvis",
            "தேடு பூனைகள்" to "search பூனைகள்",
            "வீடியோ தேடு தமிழ் சமையல்" to "video search தமிழ் சமையல்",
            "பின்னால் போ" to "go back",
            "முகப்புக்கு போ" to "home",
            "கீழே உருட்டு" to "scroll down",
            "மேலே உருட்டு" to "scroll up",
            "வீடியோ" to "video",
            "தேடு" to "search",
            "திற" to "open",
            "நிறுத்து" to "stop",
            "மூடு" to "close jarvis",
            "பின்னால்" to "back",
            "முகப்பு" to "home",
            "ஹோலோகிராம்" to "hologram",
            "ஹோலோகிராம் திற" to "hologram open",
            "இடப்பக்கம் நகர்த்து" to "move left",
            "வலப்பக்கம் நகர்த்து" to "move right",
            "மேலே நகர்த்து" to "move up",
            "கீழே நகர்த்து" to "move down"
        )
        phrases.forEach { (input, expected) ->
            assertEquals("Tamil command normalization changed for: $input", expected, SpeechCommandNormalizer.normalizeCommand(input))
        }
    }

    @Test fun ambiguousTamilSongTargetRequiresConfirmationInsteadOfExecuting() {
        assertEquals(
            DeviceCommand(DeviceCommandType.CLARIFY, "YouTube-ல் இந்த song-ஐ தேடட்டுமா?"),
            DeviceCommandParser.parse("Unifi-ஐ சாங்க")?.single()
        )
    }

    @Test fun commandCanonicalizationDoesNotChangeTheVisibleTranscript() {
        val original = "யூடியூப் ஓபன் பண்ணு"
        assertEquals(original, SpeechCommandNormalizer.correctForDisplay(original))
        assertEquals("YouTube open", SpeechCommandNormalizer.normalizeCommand(original))
        assertEquals(DeviceCommandType.OPEN_APP, DeviceCommandParser.parse(original)?.single()?.type)
    }

    @Test fun phoneAndConversationalFillersAreStrippedBeforeAppCommandParsing() {
        val examples = listOf(
            "என் போன்ல YouTube open பண்ணு",
            "என் phone-ல YouTube open பண்ணேன்",
            "போன்ல இப்போ YouTube open பண்ணு",
            "phone-la konjam YouTube open பண்ணு",
            "மொபைல்ல pls YouTube open பண்ணு",
            "என் மொபைல்ல YouTube open பண்ணு"
        )
        examples.forEach { phrase ->
            assertEquals("YouTube open", SpeechCommandNormalizer.normalizeCommand(phrase))
            assertEquals(DeviceCommandType.OPEN_APP, DeviceCommandParser.parse(phrase)?.single()?.type)
        }
    }

    @Test fun requestedTamilAppAndIntentPhrasesResolveToSafeLocalIntents() {
        assertEquals(DeviceCommandType.CLARIFY, DeviceCommandParser.parse("YouTube search பண்ணேன்")?.single()?.type)
        assertEquals("YouTube-ல் என்ன தேடணும்?", DeviceCommandParser.parse("YouTube search பண்ணேன்")?.single()?.value)
        assertEquals("CapCut open pannattuma?", DeviceCommandParser.parse("எடிட்டிங் பண்ணேன்")?.single()?.value)
        assertEquals(DeviceCommandType.OPEN_APP, DeviceCommandParser.parse("கேப்கட் ஓபன் பண்ணு")?.single()?.type)
        assertEquals(DeviceCommandType.CLARIFY, DeviceCommandParser.parse("பாட்டு போடு")?.single()?.type)
        assertEquals(DeviceCommandType.SHOW_APP_DASHBOARD, DeviceCommandParser.parse("இன்ஸ்டா டேஷ்போர்டு காட்டு")?.single()?.type)
        assertEquals("Gallery", DeviceCommandParser.parse("open Gallery")?.single()?.value)
        assertEquals("Phone", DeviceCommandParser.parse("open Phone")?.single()?.value)
        assertEquals("Messages", DeviceCommandParser.parse("open Messages")?.single()?.value)
    }

    @Test fun udAsrTokenCorrectsToYoutubeWithoutChangingEmbeddedWords() {
        assertEquals("YouTube", SpeechCommandNormalizer.correctAsrTranscript("UD"))
        assertEquals("open YouTube now", SpeechCommandNormalizer.correctAsrTranscript("open UD now"))
        assertEquals("student", SpeechCommandNormalizer.correctAsrTranscript("student"))
    }

}
