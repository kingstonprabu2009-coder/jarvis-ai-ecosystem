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

    private fun isVideoFile(file: DocumentFile): Boolean {
        val mime = file.type.orEmpty().lowercase()
        val extension = file.name.orEmpty().substringAfterLast('.', "").lowercase()
        return mime.startsWith("video/") || extension in setOf("mp4", "mov", "mkv", "webm", "m4v", "3gp", "avi")
    }

    /** Videos inside the explicitly named reference videos folder (or the selected folder itself). */
    fun listReferenceVideos(context: Context): List<DocumentFile> {
        if (status(context) != Status.CHOSEN) return emptyList()
        val active = uri(context, ACTIVE_URI) ?: return emptyList()
        return runCatching {
            val root = DocumentFile.fromTreeUri(context, active) ?: return emptyList()
            val referenceFolder = if (root.name.equals("reference videos", true)) root
                else root.listFiles().firstOrNull { it.isDirectory && it.name.equals("reference videos", true) }
                ?: return emptyList()
            referenceFolder.listFiles().filter { it.isFile && isVideoFile(it) }.sortedWith(compareByDescending<DocumentFile> { it.lastModified() }.thenBy { it.name.orEmpty().lowercase() })
        }.getOrDefault(emptyList())
    }

    /** User source clips in Workspace, excluding the reference videos folder. */
    fun listWorkspaceVideos(context: Context): List<DocumentFile> {
        if (status(context) != Status.CHOSEN) return emptyList()
        val active = uri(context, ACTIVE_URI) ?: return emptyList()
        return runCatching {
            val root = DocumentFile.fromTreeUri(context, active) ?: return emptyList()
            if (root.name.equals("reference videos", true)) return emptyList()
            val found = linkedMapOf<String, DocumentFile>()
            fun visit(folder: DocumentFile, depth: Int) {
                if (depth > 2) return
                folder.listFiles().forEach { child ->
                    if (child.isFile && isVideoFile(child)) found[child.uri.toString()] = child
                    else if (child.isDirectory && !child.name.equals("reference videos", true)) visit(child, depth + 1)
                }
            }
            visit(root, 0)
            found.values.sortedBy { it.name.orEmpty().lowercase() }
        }.getOrDefault(emptyList())
    }

    /** Copies a user-selected reference into the existing Workspace/Reference Videos folder. */
    fun saveReferenceVideo(context: Context, source: Uri, displayName: String): Uri? {
        if (status(context) != Status.CHOSEN) return null
        val active = uri(context, ACTIVE_URI) ?: return null
        if (!hasWritePermission(context, active)) return null
        return runCatching {
            val root = DocumentFile.fromTreeUri(context, active) ?: return null
            val folder = if (root.name.equals("reference videos", true)) root
                else root.findFile("Reference Videos")?.takeIf { it.isDirectory }
                    ?: root.createDirectory("Reference Videos") ?: return null
            val rawName = displayName.substringAfterLast('/').substringAfterLast('\\').take(120)
            val extension = rawName.substringAfterLast('.', "mp4").lowercase().takeIf { it.matches(Regex("[a-z0-9]{2,5}")) } ?: "mp4"
            val base = safeReferenceName(displayName.substringBeforeLast('.', displayName))
            val fileName = "$base-${System.currentTimeMillis()}.$extension"
            val mime = context.contentResolver.getType(source)?.takeIf { it.startsWith("video/") } ?: "video/mp4"
            val target = folder.createFile(mime, fileName) ?: return null
            try {
                val input = context.contentResolver.openInputStream(source) ?: error("Reference source cannot be opened.")
                input.use { from -> context.contentResolver.openOutputStream(target.uri, "w")?.use { to ->
                    val buffer = ByteArray(64 * 1024); var total = 0L
                    while (true) { val count = from.read(buffer); if (count < 0) break; total += count
                        require(total <= 1024L * 1024L * 1024L) { "Reference video exceeds the 1 GB library limit." }
                        to.write(buffer, 0, count)
                    }
                } ?: error("Workspace reference folder is not writable.") }
                target.uri
            } catch (error: Exception) { runCatching { target.delete() }; throw error }
        }.getOrNull()
    }

    private fun safeReferenceName(value: String): String = value
        .replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().trim('.')
        .take(72).ifBlank { "Reference" }

    fun saveTextFile(context: Context, fileName: String, mimeType: String, content: String): String? {
        if (status(context) != Status.CHOSEN) return null
        val active = uri(context, ACTIVE_URI) ?: return null
        if (!hasWritePermission(context, active)) return null
        return runCatching {
            val root = DocumentFile.fromTreeUri(context, active) ?: return null
            val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100).ifBlank { "jarvis-export.json" }
            val file = root.createFile(mimeType, safeName) ?: return null
            try {
                context.contentResolver.openOutputStream(file.uri, "w")?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                    ?: throw IllegalStateException("Workspace output stream is unavailable.")
                file.uri.toString()
            } catch (error: Exception) {
                runCatching { file.delete() }
                throw error
            }
        }.getOrNull()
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
