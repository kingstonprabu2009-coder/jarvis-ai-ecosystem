package com.kingston.jarvis.voice

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import kotlin.system.measureNanoTime

class LocalCommandRouterTest {
    private val fixed = LocalDateTime.of(2026, 11, 30, 18, 5)

    @Test fun routesTimeAndDateWithoutCloud() {
        assertEquals("இப்போது நேரம் 18:05.", LocalCommandRouter.answer("What time is it?", fixed))
        assertEquals("இன்றைய தேதி 30 11 2026.", LocalCommandRouter.answer("today date", fixed))
        assertEquals("நாளைய தேதி 1 12 2026.", LocalCommandRouter.answer("naalaiku date", fixed))
    }

    @Test fun routesSafeArithmeticAndRejectsAmbiguousPrompts() {
        assertEquals("பதில் 4.", LocalCommandRouter.answer("2 + 2", fixed))
        assertEquals("பதில் 4.", LocalCommandRouter.answer("Jarvis, 2 + 2", fixed))
        assertEquals("பதில் 3.", LocalCommandRouter.answer("what is 9 / 3?", fixed))
        assertEquals("பூஜ்ஜியத்தால் வகுக்க முடியாது.", LocalCommandRouter.answer("5 / 0", fixed))
        assertNull(LocalCommandRouter.answer("Jarvis, tell me a story", fixed))
        assertNull(LocalCommandRouter.answer("send ₹500", fixed))
        assertNull(LocalCommandRouter.answer("today weather", fixed))
        assertNull(LocalCommandRouter.answer("time to go", fixed))
    }

    @Test fun twentyLocalCommandRunsStayBelowHalfSecond() {
        val samples = (1..20).map {
            var answer: String? = null
            val elapsed = measureNanoTime { answer = LocalCommandRouter.answer("what time is it?", fixed) }
            assertNotNull(answer)
            elapsed / 1_000_000L
        }.sorted()
        val p95 = samples[(kotlin.math.ceil(samples.size * 0.95).toInt() - 1).coerceIn(samples.indices)]
        assertTrue("local command p95=${p95}ms exceeded 500ms", p95 < 500L)
    }

    @Test fun jarvisAloneIsOrdinarySpeechNotAWakeWord() {
        assertNull(LocalCommandRouter.answer("Jarvis"))
        assertNull(LocalCommandRouter.answer("Jarvis, hello there"))
    }


    @Test fun commonTamilHearingChecksAreAnsweredLocallyWithoutCloud() {
        listOf("கேக்குதா?", "ஏக்குதா?", "செய்யுதா?", "கேட்குதா?", "kekkudhaa", "kekkudha", "Can you hear me?").forEach { phrase ->
            assertEquals("ஆமா, கேக்குது.", LocalCommandRouter.answer(phrase, fixed))
        }
    }
}
