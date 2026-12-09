package com.kingston.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceReplyChunkerTest {
    @Test fun emitsOnlyFirstCompleteSentenceFromTanglishStream() {
        assertEquals("Seri, naan help pannuren.", VoiceReplyChunker.firstCompleteSentence("Seri, naan help pannuren. Innum details solren"))
    }

    @Test fun supportsTamilSentencePunctuationAndKeepsEnglishWords() {
        assertEquals("சரி, naan help pannuren!", VoiceReplyChunker.firstCompleteSentence("சரி, naan help pannuren! App open pannunga."))
    }

    @Test fun waitsWhenNoSentenceBoundaryHasArrived() {
        assertNull(VoiceReplyChunker.firstCompleteSentence("Naan ippo help pannuren"))
    }

    @Test fun returnsOnlyUnspokenRemainder() {
        assertEquals("App open pannunga.", VoiceReplyChunker.remainder("Seri. App open pannunga.", "Seri."))
    }
}
