package com.kingston.jarvis.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommonAnswerCacheTest {
    @Test fun onlyGenericNonPersonalQuestionsAreCachedInMemory() {
        CommonAnswerCache.clearForTests()
        CommonAnswerCache.put("What is AI?", "AI is a field of computer science.", nowMs = 10_000L)
        assertEquals("AI is a field of computer science.", CommonAnswerCache.get("what is ai", nowMs = 10_001L))
        CommonAnswerCache.put("What is my account balance?", "private answer", nowMs = 10_000L)
        assertNull(CommonAnswerCache.get("What is my account balance?", nowMs = 10_001L))
        CommonAnswerCache.put("What is the weather today?", "Sunny", nowMs = 10_000L)
        assertNull(CommonAnswerCache.get("What is the weather today?", nowMs = 10_001L))
        CommonAnswerCache.put("AI என்றால் என்ன?", "AI என்பது கணினி அறிவியலின் ஒரு துறை.", nowMs = 10_000L)
        assertEquals("AI என்பது கணினி அறிவியலின் ஒரு துறை.", CommonAnswerCache.get("AI என்றால் என்ன?", nowMs = 10_001L))
    }

    @Test fun cacheExpiresAndNeverAcceptsAttachments() {
        CommonAnswerCache.clearForTests()
        CommonAnswerCache.put("Explain neural networks", "A model inspired by connected units.", nowMs = 10_000L)
        assertNull(CommonAnswerCache.get("Explain neural networks", nowMs = 10_000L + 15 * 60 * 1000L + 1L))
        CommonAnswerCache.put("What is AI?", "Answer", hasAttachments = true, nowMs = 20_000L)
        assertNull(CommonAnswerCache.get("What is AI?", nowMs = 20_001L))
    }
}
