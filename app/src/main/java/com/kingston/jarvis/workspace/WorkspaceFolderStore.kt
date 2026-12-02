package com.kingston.jarvis.workspace

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile

/** Restricts Workspace browsing to one user-selected SAF tree. */
object WorkspaceFolderStore {
    private const val PREFS = "jarvis_workspace_folder_v1"
    private const val ACTIVE_URI = "active_tree_uri"
    private const val PENDING_URI = "pending_tree_uri"

    enum class Status { NONE_CHOSEN, CHOSEN, PERMISSION_LOST, FOLDER_DELETED }

    fun classify(hasStoredUri: Boolean, hasPersistedPermission: Boolean, exists: Boolean): Status = when {
        !hasStoredUri -> Status.NONE_CHOSEN
        !hasPersistedPermission -> Status.PERMISSION_LOST
        !exists -> Status.FOLDER_DELETED
        else -> Status.CHOSEN
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun uri(context: Context, key: String): Uri? = prefs(context).getString(key, null)?.let(Uri::parse)

    fun acceptPickerResult(context: Context, picked: Uri?): String? {
        if (picked == null) return null
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(picked, flags) }
            .getOrElse { context.contentResolver.takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val oldPending = uri(context, PENDING_URI)
        prefs(context).edit().putString(PENDING_URI, picked.toString()).apply()
        if (oldPending != null && oldPending != picked && oldPending != uri(context, ACTIVE_URI)) {
            runCatching { context.contentResolver.releasePersistableUriPermission(oldPending, flags) }
        }
        return runCatching { DocumentFile.fromTreeUri(context, picked)?.name }.getOrNull() ?: "Selected folder"
    }

    fun pendingFolderName(context: Context): String? = uri(context, PENDING_URI)?.let {
        runCatching { DocumentFile.fromTreeUri(context, it)?.name }.getOrNull() ?: "Selected folder"
    }

    fun confirmPending(context: Context): Boolean {
        val pending = uri(context, PENDING_URI) ?: return false
        if (!hasPermission(context, pending)) return false
        val exists = runCatching { DocumentFile.fromTreeUri(context, pending)?.exists() == true }.getOrDefault(false)
        if (!exists) return false
        val previous = uri(context, ACTIVE_URI)
        prefs(context).edit().putString(ACTIVE_URI, pending.toString()).remove(PENDING_URI).apply()
        if (previous != null && previous != pending) {
            runCatching { context.contentResolver.releasePersistableUriPermission(previous, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        }
        return true
    }

    fun status(context: Context): Status {
        val active = uri(context, ACTIVE_URI) ?: return Status.NONE_CHOSEN
        val permitted = hasPermission(context, active)
        val exists = if (permitted) runCatching { DocumentFile.fromTreeUri(context, active)?.exists() == true }.getOrDefault(false) else false
        return classify(true, permitted, exists)
    }

    fun activeFolderName(context: Context): String? {
        if (status(context) != Status.CHOSEN) return null
        val active = uri(context, ACTIVE_URI) ?: return null
        return runCatching { DocumentFile.fromTreeUri(context, active)?.name }.getOrNull()
    }

    fun listFiles(context: Context): List<DocumentFile> {
        if (status(context) != Status.CHOSEN) return emptyList()
        val active = uri(context, ACTIVE_URI) ?: return emptyList()
        return runCatching {
            DocumentFile.fromTreeUri(context, active)?.listFiles()
                ?.filter { it.isFile }
                ?.sortedBy { it.name.orEmpty().lowercase() }
                ?: emptyList()
        }.getOrDefault(emptyList())
    }

    fun openFile(context: Context, file: DocumentFile): Boolean {
        if (status(context) != Status.CHOSEN || !file.isFile) return false
        return runCatching {
            val active = uri(context, ACTIVE_URI) ?: return false
            val root = DocumentFile.fromTreeUri(context, active) ?: return false
            if (root.listFiles().none { it.uri == file.uri && it.isFile }) return false
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(file.uri, context.contentResolver.getType(file.uri) ?: "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun deleteFile(context: Context, fileUri: Uri): Boolean {
        if (status(context) != Status.CHOSEN || !hasWritePermission(context, uri(context, ACTIVE_URI) ?: return false)) return false
        return runCatching {
            val active = uri(context, ACTIVE_URI) ?: return false
            val root = DocumentFile.fromTreeUri(context, active) ?: return false
            // Only permit direct children of the selected tree; never accept arbitrary phone URIs.
            val child = root.listFiles().firstOrNull { it.uri == fileUri && it.isFile } ?: return false
            child.delete()
        }.getOrDefault(false)
    }

    private fun hasPermission(context: Context, uri: Uri): Boolean =
        context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }

    private fun hasWritePermission(context: Context, uri: Uri): Boolean =
        context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
}
