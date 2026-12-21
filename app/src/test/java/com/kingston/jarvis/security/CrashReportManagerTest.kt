package com.kingston.jarvis.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashReportManagerTest {
    @Test fun redactsCredentialsContactDetailsAndUrls() {
        val raw = "Authorization: Bearer abc123 password=topSecret email user@example.com phone +1 234 567 8901 https://example.com/path?token=hidden"
        val safe = CrashReportManager.redactForUpload(raw)
        assertFalse(safe.contains("abc123"))
        assertFalse(safe.contains("topSecret"))
        assertFalse(safe.contains("user@example.com"))
        assertFalse(safe.contains("https://example.com"))
        assertTrue(safe.contains("[REDACTED]"))
        assertTrue(safe.contains("[EMAIL]"))
        assertTrue(safe.contains("[PHONE]"))
        assertTrue(safe.contains("[URL]"))
    }

    @Test fun limitsReportSizeAfterRedactionExpansion() {
        assertTrue(CrashReportManager.redactForUpload("x".repeat(20000)).length <= 11000)
        val repeatedSecrets = (1..2000).joinToString(" ") { "Bearer secret-$it" }
        val redacted = CrashReportManager.redactForUpload(repeatedSecrets)
        assertTrue(redacted.length <= 11000)
        assertFalse(redacted.contains("secret-"))
    }
}
