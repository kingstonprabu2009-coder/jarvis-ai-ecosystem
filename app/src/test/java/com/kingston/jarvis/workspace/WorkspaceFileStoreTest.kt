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

class WorkspaceFolderStateTest {
    @Test fun noneChosenIsDistinct() {
        assertEquals(WorkspaceFolderStore.Status.NONE_CHOSEN, WorkspaceFolderStore.classify(false, false, false))
    }

    @Test fun chosenFolderRequiresPersistedPermissionAndExistingTree() {
        assertEquals(WorkspaceFolderStore.Status.CHOSEN, WorkspaceFolderStore.classify(true, true, true))
    }

    @Test fun missingPersistedPermissionIsReported() {
        assertEquals(WorkspaceFolderStore.Status.PERMISSION_LOST, WorkspaceFolderStore.classify(true, false, false))
    }

    @Test fun missingTreeWithPermissionIsReportedAsDeleted() {
        assertEquals(WorkspaceFolderStore.Status.FOLDER_DELETED, WorkspaceFolderStore.classify(true, true, false))
    }
}
