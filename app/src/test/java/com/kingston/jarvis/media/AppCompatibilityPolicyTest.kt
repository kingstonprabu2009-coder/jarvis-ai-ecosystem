package com.kingston.jarvis.media

import org.junit.Assert.*
import org.junit.Test

class AppCompatibilityPolicyTest {
    @Test fun defaultAppsAreNotClaimedVerified() {
        assertEquals(3, AppCompatibilityPolicy.defaultMatrix().size)
        assertTrue(AppCompatibilityPolicy.defaultMatrix().none { it.status == CompatibilityStatus.SUPPORTED })
    }
    @Test fun workflowCanOnlyBeMarkedSupportedAfterFreshPackageAndLabelEvidence() {
        val entry = AppCompatibilityPolicy.defaultMatrix().first()
        val beforeRef = com.kingston.jarvis.agent.ScreenSnapshotRef("com.lemon.lvoverseas", 1, 1L, "before", 100L)
        val afterRef = beforeRef.copy(fingerprint="after")
        val before = com.kingston.jarvis.agent.ScreenSnapshot(beforeRef, listOf("Home"), listOf("Home"))
        val after = com.kingston.jarvis.agent.ScreenSnapshot(afterRef, listOf("Timeline", "Split"), listOf("Split"))
        val marked = AppCompatibilityPolicy.recordVerification(entry, "5.2.1", 200L, before, after, setOf("Timeline"))
        assertEquals(CompatibilityStatus.SUPPORTED, marked?.status)
        assertTrue(AppCompatibilityPolicy.verified(marked!!, "5.2.1", 201L))
        assertNull(AppCompatibilityPolicy.recordVerification(entry, "5.2.1", 200L, before, after.copy(ref=afterRef.copy(packageName="com.instagram.android")), setOf("Timeline")))
        assertNull(AppCompatibilityPolicy.recordVerification(entry, "5.2.1", 200L, before, after, emptySet()))
    }

    @Test fun versionAndFreshPostconditionEvidenceAreRequired() {
        val entry = AppCompatibilityEntry("com.instagram.android", "1.2", "reel", "editor visible", 100L, CompatibilityStatus.SUPPORTED)
        assertTrue(AppCompatibilityPolicy.verified(entry, "1.2", 200L))
        assertFalse(AppCompatibilityPolicy.verified(entry, "1.3", 200L))
        assertFalse(AppCompatibilityPolicy.verified(entry.copy(verifiedAtMs = null), "1.2", 200L))
    }
}
