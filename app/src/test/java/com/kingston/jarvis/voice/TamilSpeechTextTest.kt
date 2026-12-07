package com.kingston.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TamilSpeechTextTest {
    @Test fun unakkuTamilTtsLexiconAndNativeTamilSpellingArePreserved() {
        assertEquals("உனக்கு", TamilSpeechText.forSpeech("unakku"))
        assertEquals("உனக்கு", TamilSpeechText.forSpeech("உனக்கு"))
    }

    @Test fun tanglishTamilWordsBecomeTamilScript() {
        val speech = TamilSpeechText.forSpeech("Naan epdi irukken? Enakku help venum.")
        assertTrue(speech.contains("நான்"))
        assertTrue(speech.contains("எப்படி"))
        assertTrue(speech.contains("இருக்கேன்"))
        assertTrue(speech.contains("எனக்கு"))
        assertTrue(speech.contains("வேணும்"))
    }

    @Test fun EnglishTermsHaveExplicitTamilVoiceReadings() {
        assertEquals("ஹலோ. ஹவ் ஆர் யூ?", TamilSpeechText.forSpeech("Hello. How are you?"))
        assertEquals("யூடியூப் டாஷ்போர்டு அனலிட்டிக்ஸ்", TamilSpeechText.forSpeech("YouTube dashboard analytics"))
    }

    @Test fun pricesTimesAndAbbreviationsAreSpokenWithoutSymbols() {
        val speech = TamilSpeechText.forSpeech("AI update at 7:30 costs ₹500")
        assertTrue(speech.contains("ஏ ஐ"))
        assertTrue(speech.contains("ஏழு மணி முப்பது"))
        assertTrue(speech.contains("ஐநூறு ரூபாய்"))
        val decimal = TamilSpeechText.forSpeech("₹12.50 and 15%")
        assertTrue(decimal.contains("பன்னிரண்டு ரூபாய் ஐம்பது பைசா"))
        assertTrue(decimal.contains("பதினைந்து சதவீதம்"))
        assertFalse(speech.contains("₹"))
        assertFalse(speech.contains(":"))
    }

    @Test fun properNamesAndTechnicalTermsUseReviewedRasaReadings() {
        val speech = TamilSpeechText.forSpeech("Kingston uses ChatGPT with Cloudflare on POCO.")
        assertTrue(speech.contains("கிங்ஸ்டன்"))
        assertTrue(speech.contains("சாட்ஜிபிடி"))
        assertTrue(speech.contains("கிளவுட்ஃப்ளேர்"))
        assertTrue(speech.contains("போகோ"))
        assertFalse(speech.contains("POCO"))
        assertFalse(speech.contains("Kingston"))
        assertFalse(speech.contains("ChatGPT"))
    }

    @Test fun englishNetworkPhraseUsesReviewedTamilScriptPronunciation(){
        assertEquals("தி நெட்வொர்க் கனெக்ஷன் இஸ் வொர்க்கிங்.",TamilSpeechText.forSpeech("The network connection is working."))
    }

    @Test fun asrCorrectsCommonJarvisTamilTranscriptVariant(){
        assertEquals("ஜார்விஸ், வணக்கம்",TamilSpeechText.normalizeAsrTranscript("ஜார்வே, வணக்கம்"))
        assertEquals("ஜார்விஸ் பேசு",TamilSpeechText.normalizeAsrTranscript("ஜார்வி பேசு"))
        assertEquals("ஜார்விஸ்",TamilSpeechText.normalizeAsrTranscript("ஜார்வஸ்"))
        assertEquals("JARVIS பேசு",TamilSpeechText.normalizeAsrTranscript("சார்வீஸ் பேசு"))
        assertEquals("JARVIS பேசு",TamilSpeechText.normalizeAsrTranscript("ஆர்வீஸ் பேசு"))
        assertEquals("JARVIS பேசு",TamilSpeechText.normalizeAsrTranscript("சேர்வீஸ் பேசு"))
        assertEquals("நான் ஜார்வி சொன்னேன்", TamilSpeechText.normalizeAsrTranscript("நான் ஜார்வி சொன்னேன்"))
        assertEquals("ஹலோ, ஜார்விஸ் பேசு", TamilSpeechText.normalizeAsrTranscript("ஹலோ, ஜார்வி பேசு"))
    }

    @Test fun reviewedAlphanumericEnglishTokensAreMappedBeforeNumberExpansion() {
        val input = "ready reply request rupees see send settings sha256 sherpa speak"
        val spoken = TamilSpeechText.forSpeech(input)
        assertFalse("Reviewed alphanumeric token leaked Latin text: $spoken", spoken.any { it in 'A'..'Z' || it in 'a'..'z' })
        assertTrue(spoken.contains(VoiceLexiconData.englishPronunciations().getValue("sha256")))
    }

    @Test fun sharedJsonLexiconProvidesAtLeastOneHundredEnglishReadingsAndAppNames() {
        val lexicon = VoiceLexiconData.englishPronunciations() + VoiceLexiconData.appNames()
        assertTrue("Shared JSON must provide at least 100 reviewed English/app readings", lexicon.size >= 100)
        assertTrue(VoiceLexiconData.englishPronunciations().size >= 100)
        assertEquals(25, VoiceLexiconData.appNames().size)
        lexicon.forEach { (word, tamil) ->
            assertEquals("Missing Tamil-script reading for $word", tamil, TamilSpeechText.forSpeech(word))
        }
    }

    @Test fun sharedJsonThunglishWordsFeedTheSameTamilSpeechConverter() {
        val words = VoiceLexiconData.thunglishWords()
        assertTrue(words.size >= 90)
        assertEquals("கேக்குதா", words["kekudha"])
        assertEquals("கேக்குதா", TamilSpeechText.forSpeech("kekudha"))
    }

    @Test fun bracketedTranslationsAndEmojiAreNotSpoken() {
        val speech = TamilSpeechText.forSpeech("வணக்கம் (hello translation) 😊 Jarvis!")
        assertFalse(speech.contains("hello"))
        assertFalse(speech.contains("translation"))
        assertFalse(speech.contains("😊"))
        assertTrue(speech.contains("ஜார்விஸ்"))
    }
}
