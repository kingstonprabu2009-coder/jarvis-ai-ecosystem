package com.kingston.jarvis.workspace

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File

/** App-private Workspace files. Imported files are never uploaded automatically. */
object WorkspaceFileStore {
    const val MAX_FILE_BYTES = 25L * 1024L * 1024L

    fun directory(context: Context): File = File(context.filesDir, "workspace").apply { mkdirs() }

    internal fun safeFileName(name: String): String {
        val cleaned = name.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().trim('.')
            .take(80)
        return cleaned.ifBlank { "workspace-file" }.takeUnless { it == "." || it == ".." } ?: "workspace-file"
    }

    fun importFiles(context: Context, uris: List<Uri>): List<File> {
        val folder = directory(context).canonicalFile
        uris.forEachIndexed { index, uri ->
            val displayName = DocumentFile.fromSingleUri(context, uri)?.name ?: "workspace-file-${index + 1}"
            val baseName = safeFileName(displayName)
            val target = File(folder, baseName).let { candidate ->
                if (candidate.exists()) File(folder, "${candidate.nameWithoutExtension}-${System.currentTimeMillis()}.${candidate.extension}") else candidate
            }.canonicalFile
            require(target.parentFile == folder) { "Invalid Workspace file name." }
            val input = context.contentResolver.openInputStream(uri) ?: throw IllegalArgumentException("Could not open selected file.")
            var copied = 0L
            try {
                input.use { source ->
                    target.outputStream().buffered().use { sink ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = source.read(buffer)
                            if (count < 0) break
                            copied += count
                            require(copied <= MAX_FILE_BYTES) { "Workspace files are limited to 25 MB each." }
                            sink.write(buffer, 0, count)
                        }
                    }
                }
            } catch (error: Exception) {
                target.delete()
                throw error
            }
        }
        return list(context)
    }

    fun list(context: Context): List<File> = directory(context).listFiles()
        ?.filter { it.isFile }
        ?.sortedBy { it.name.lowercase() }
        ?: emptyList()

    fun delete(context: Context, name: String): Boolean {
        val folder = directory(context).canonicalFile
        val target = File(folder, safeFileName(name)).canonicalFile
        return target.parentFile == folder && target.isFile && target.delete()
    }
}
