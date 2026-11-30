package com.kingston.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechLanguageRouterTest {
    @Test fun routesEnglishOnlyToEnglishVoice() {
        val segments = SpeechLanguageRouter.split("Hello, please update my app.")
        assertTrue(segments.isNotEmpty())
        assertTrue(segments.all { !it.tamil })
    }

    @Test fun routesTanglishAndAppKuAcrossBothVoices() {
        val segments = SpeechLanguageRouter.split("Naan nalla irukken, app-ku help pannu.")
        assertEquals(listOf(true, false, true, false, true), segments.map { it.tamil })
        assertTrue(segments.any { it.text.contains("க்கு") })
        assertTrue(segments.any { it.text.contains("app") })
    }

    @Test fun keepsTamilScriptAndEnglishNamesSeparate() {
        val segments = SpeechLanguageRouter.split("வணக்கம் Kingston, your app is ready.")
        assertTrue(segments.first().tamil)
        assertTrue(segments.drop(1).any { !it.tamil && it.text.contains("Kingston") })
    }

    @Test fun expandsAbbreviationsAndKeepsTimeReadable() {
        val text = SpeechLanguageRouter.split("Open the JARVIS API at 10:30").joinToString(" ") { it.text }
        assertTrue(text.contains("A P I"))
        assertTrue(text.contains("ten"))
        assertTrue(text.contains("thirty"))
    }

    @Test fun stripsBracketsUrlsAndEmoji() {
        val text = SpeechLanguageRouter.split("Hello 😊 (private note) https://example.com world").joinToString(" ") { it.text }
        assertEquals("Hello world", text)
    }
}
