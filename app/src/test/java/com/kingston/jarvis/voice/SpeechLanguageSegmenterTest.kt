package com.kingston.jarvis.voice

import org.junit.Assert.*
import org.junit.Test

class SpeechLanguageSegmenterTest {
    @Test fun separatesTamilEnglishNumbersAndUrlsWithoutChangingTokens() {
        val segments = SpeechLanguageSegmenter.segment("உனக்கு JARVIS 25% ready https://example.com")
        assertEquals("உனக்கு", segments.first { it.kind == SpeechLanguageSegmenter.Kind.TAMIL }.text)
        assertTrue(segments.any { it.kind == SpeechLanguageSegmenter.Kind.LATIN && it.text == "JARVIS" })
        assertTrue(segments.any { it.kind == SpeechLanguageSegmenter.Kind.NUMBER && it.text == "25%" })
        assertTrue(segments.any { it.kind == SpeechLanguageSegmenter.Kind.URL && it.text == "https://example.com" })
    }

    @Test fun emptyAndTamilOnlyTextRemainStable() {
        assertTrue(SpeechLanguageSegmenter.segment("   ").isEmpty())
        assertEquals("கேக்குதா", SpeechLanguageSegmenter.segment("கேக்குதா").single().text)
    }
}
