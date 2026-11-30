package com.kingston.jarvis.brain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LinkSafetyPolicyTest {
    @Test fun blocksLocalAndPrivateTargets() {
        listOf("http://localhost", "http://printer.local", "http://127.0.0.1", "http://10.0.0.8", "http://172.16.0.1", "http://192.168.1.1", "http://169.254.1.2", "http://[::1]", "http://[fc00::1]").forEach {
            assertNotNull("Should block $it", LinkSafetyPolicy.unsafeUrlIn("Please read $it"))
        }
    }

    @Test fun allowsOrdinaryPublicHttpsUrls() {
        assertNull(LinkSafetyPolicy.unsafeUrlIn("Summarize https://example.com/article?id=4"))
        assertNull(LinkSafetyPolicy.unsafeUrlIn("Check https://8.8.8.8/"))
    }

    @Test fun rejectsUnsupportedSchemesCredentialsAndUnusualPorts() {
        assertFalse(LinkSafetyPolicy.isUnsafe("https://example.com/path"))
        assertNotNull(LinkSafetyPolicy.unsafeUrlIn("file://example.com/private"))
        assertNotNull(LinkSafetyPolicy.unsafeUrlIn("https://user:pass@example.com/"))
        assertNotNull(LinkSafetyPolicy.unsafeUrlIn("http://example.com:8080/"))
    }
}
