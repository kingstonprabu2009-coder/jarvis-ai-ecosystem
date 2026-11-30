package com.kingston.jarvis.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WorkspaceFileStoreTest {
    @Test fun fileNamesCannotEscapeWorkspaceFolder() {
        val safe = WorkspaceFileStore.safeFileName("../../private/secret.txt")
        assertFalse(safe.contains('/'))
        assertFalse(safe.contains('\\'))
        assertFalse(safe == "..")
        assertEquals("secret.txt", safe.substringAfterLast('_'))
    }

    @Test fun emptyAndDotOnlyNamesBecomeSafeDefaults() {
        assertEquals("workspace-file", WorkspaceFileStore.safeFileName("..."))
        assertEquals("workspace-file", WorkspaceFileStore.safeFileName(""))
    }
}
