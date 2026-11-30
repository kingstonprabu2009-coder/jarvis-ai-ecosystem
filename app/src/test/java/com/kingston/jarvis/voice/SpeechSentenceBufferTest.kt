package com.kingston.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechSentenceBufferTest {
    @Test fun firstSentenceIsReleasedBeforeTheStreamFinishes() {
        val buffer = SpeechSentenceBuffer()
        assertEquals(emptyList<String>(), buffer.append("Hello, I am JARVIS"))
        assertEquals(listOf("Hello, I am JARVIS."), buffer.append(". The next sentence is still arriving"))
        assertEquals(listOf("The next sentence is still arriving."), buffer.append("."))
        assertEquals(emptyList<String>(), buffer.finish())
    }
    @Test fun finalUnpunctuatedTextIsFlushedOnStreamCompletion() {
        val buffer = SpeechSentenceBuffer()
        assertEquals(listOf("Vanakkam."), buffer.append("Vanakkam. This is the final part"))
        assertEquals(listOf("This is the final part"), buffer.finish())
    }
    @Test fun longUnpunctuatedOutputIsBoundedIntoSpeakableChunks() {
        val buffer = SpeechSentenceBuffer(20)
        val chunks = buffer.append("one two three four five six seven eight nine")
        assertEquals(listOf("one two three four", "five six seven eight"), chunks)
        assertEquals(listOf("nine"), buffer.finish())
    }
}
