package com.kingston.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TamilSpeechTextTest {
    @Test fun asrCorrectsCommonJarvisTamilTranscriptVariants() {
        assertEquals("ஜார்விஸ், வணக்கம்", TamilSpeechText.normalizeAsrTranscript("ஜார்வே, வணக்கம்"))
        assertEquals("ஜார்விஸ் பேசு", TamilSpeechText.normalizeAsrTranscript("ஜார்வி பேசு"))
        assertEquals("ஜார்விஸ்", TamilSpeechText.normalizeAsrTranscript("ஜார்வஸ்"))
        assertEquals("JARVIS பேசு", TamilSpeechText.normalizeAsrTranscript("சார்வீஸ் பேசு"))
        assertEquals("JARVIS பேசு", TamilSpeechText.normalizeAsrTranscript("ஆர்வீஸ் பேசு"))
        assertEquals("JARVIS பேசு", TamilSpeechText.normalizeAsrTranscript("சேர்வீஸ் பேசு"))
        assertEquals("நான் ஜார்வி சொன்னேன்", TamilSpeechText.normalizeAsrTranscript("நான் ஜார்வி சொன்னேன்"))
        assertEquals("ஹலோ, ஜார்விஸ் பேசு", TamilSpeechText.normalizeAsrTranscript("ஹலோ, ஜார்வி பேசு"))
    }

    @Test fun correctKekudhaPhraseIsPreservedExactly() {
        assertEquals("கேக்குதா?", TamilSpeechText.normalizeAsrTranscript("கேக்குதா?"))
        assertEquals("இது கேக்குதா?", TamilSpeechText.normalizeAsrTranscript("இது கேக்குதா?"))
    }

    @Test fun reviewedLexiconRemainsAvailableForSherpaAsrBiasing() {
        assertTrue(VoiceLexiconData.englishPronunciations().size >= 100)
        assertEquals(25, VoiceLexiconData.appNames().size)
        assertTrue(VoiceLexiconData.thunglishWords().size >= 90)
        assertEquals("கேக்குதா", VoiceLexiconData.thunglishWords()["kekudha"])
        val hotwords = VoiceLexiconData.sherpaHotwordPhrases()
        assertTrue(hotwords.contains("கேக்குதா"))
        assertTrue(hotwords.contains("ஜார்விஸ்"))
    }
}
