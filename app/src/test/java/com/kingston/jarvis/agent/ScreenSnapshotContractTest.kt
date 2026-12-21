package com.kingston.jarvis.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ScreenSnapshotContractTest {
    @Test fun fingerprintIsStableForSameObservation() {
        val first = ScreenSnapshotFingerprint.create("com.example.app", 4, listOf("Home", "Search"), listOf("Search"))
        val second = ScreenSnapshotFingerprint.create("com.example.app", 4, listOf("Home", "Search"), listOf("Search"))
        assertEquals(first, second)
        assertEquals(64, first.length)
    }

    @Test fun fingerprintChangesWhenWindowOrVisibleContentChanges() {
        val baseline = ScreenSnapshotFingerprint.create("com.example.app", 4, listOf("Home"), listOf("Home"))
        val changedText = ScreenSnapshotFingerprint.create("com.example.app", 4, listOf("Payment"), listOf("Payment"))
        val changedWindow = ScreenSnapshotFingerprint.create("com.example.app", 5, listOf("Home"), listOf("Home"))
        assertNotEquals(baseline, changedText)
        assertNotEquals(baseline, changedWindow)
    }

    @Test fun fingerprintUsesUnambiguousFieldBoundaries() {
        val first = ScreenSnapshotFingerprint.create("com.example", 1, listOf("a|b"), listOf("c"))
        val second = ScreenSnapshotFingerprint.create("com.example", 1, listOf("a", "b|c"), emptyList())
        assertNotEquals(first, second)
    }

    @Test fun fingerprintChangesWhenSemanticRoleOrLabelChanges(){
        val baseline=ScreenSnapshotFingerprint.create("com.example",1,listOf("Home"),listOf("Save"),listOf(ScreenSemanticElement(ScreenSemanticKind.ACTION,"Save")))
        val changedRole=ScreenSnapshotFingerprint.create("com.example",1,listOf("Home"),listOf("Save"),listOf(ScreenSemanticElement(ScreenSemanticKind.HEADING,"Save")))
        val changedLabel=ScreenSnapshotFingerprint.create("com.example",1,listOf("Home"),listOf("Save"),listOf(ScreenSemanticElement(ScreenSemanticKind.ACTION,"Submit")))
        assertNotEquals(baseline,changedRole)
        assertNotEquals(baseline,changedLabel)
    }

    @Test fun snapshotReferenceRejectsInvalidIdentity() {
        assertEquals(false, ScreenSnapshotRef("", 1, 0, "abc", 1).isUsable())
        assertEquals(false, ScreenSnapshotRef("com.example", 1, -1, "abc", 1).isUsable())
        assertEquals(true, ScreenSnapshotRef("com.example", 1, 1, "abc", 10).isUsable())
    }
}
