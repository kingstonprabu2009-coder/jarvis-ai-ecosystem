package com.kingston.jarvis.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceLearningStoreTest {
    @Test fun safeSpeechCanBeLearnedLocallyButSensitiveDataIsRejected() {
        assertEquals("open YouTube", VoiceLearningStore.sanitize("  open   YouTube  "))
        assertNull(VoiceLearningStore.sanitize("my password is secret"))
        assertNull(VoiceLearningStore.sanitize("send OTP 123456"))
        assertNull(VoiceLearningStore.sanitize("my phone is 9876543210"))
        assertNull(VoiceLearningStore.sanitize("check https://example.com"))
    }
}
