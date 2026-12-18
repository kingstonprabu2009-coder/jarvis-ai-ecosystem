package com.kingston.jarvis

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** Installs signed-by-HTTPS, hash-verified DATA-ONLY packs; never loads executable code. */
class RemoteContentUpdateManager(private val context: Context) {
    companion object {
        private const val MAX_BUNDLE_BYTES = 32L * 1024L * 1024L
        private const val MAX_EXPANDED_BYTES = 64L * 1024L * 1024L
        private const val PREFS = "jarvis_remote_content_v1"
        private val ALLOWED = setOf("json", "txt", "md", "png", "webp")
    }

    init {
        val root = File(context.filesDir, "remote-content")
        val active = File(root, "active")
        val previous = File(root, "previous")
        if (!active.exists() && previous.exists()) previous.renameTo(active)
    }

    fun currentVersion(): Int = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("version", 0)

    fun downloadVerifyAndApply(url: String, expectedSha256: String, version: Int, callback: (Boolean, String) -> Unit) {
        Thread {
            var connection: HttpURLConnection? = null
            try {
                require(version > currentVersion()) { "Remote content version is not newer." }
                require(expectedSha256.matches(Regex("[a-fA-F0-9]{64}"))) { "Remote content checksum is invalid." }
                val parsed = URL(url)
                require(parsed.protocol == "https" && parsed.host in setOf("github.com", "objects.githubusercontent.com", "raw.githubusercontent.com", "release-assets.githubusercontent.com")) { "Remote content host is not approved." }
                val root = File(context.filesDir, "remote-content")
                require(root.exists() || root.mkdirs()) { "Cannot create remote content directory." }
                val archive = File(root, "content-$version.zip.part")
                connection = (parsed.openConnection() as HttpURLConnection).apply { connectTimeout = 15000; readTimeout = 60000; instanceFollowRedirects = true; useCaches = false }
                require(connection.responseCode in 200..299) { "Remote content download failed (HTTP ${connection.responseCode})." }
                require(connection.contentLengthLong <= 0L || connection.contentLengthLong <= MAX_BUNDLE_BYTES) { "Remote content bundle is too large." }
                connection.inputStream.use { input -> archive.outputStream().buffered().use { output ->
                    val buffer = ByteArray(32768); var total = 0L
                    while (true) { val n = input.read(buffer); if (n < 0) break; total += n; require(total <= MAX_BUNDLE_BYTES) { "Remote content bundle is too large." }; output.write(buffer, 0, n) }
                } }
                val digest = MessageDigest.getInstance("SHA-256")
                archive.inputStream().buffered().use { input -> val b = ByteArray(32768); while (true) { val n = input.read(b); if (n < 0) break; digest.update(b, 0, n) } }
                val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                require(actual.equals(expectedSha256, true)) { "Remote content SHA-256 mismatch." }

                val staging = File(root, "staging-$version").apply { deleteRecursively(); require(mkdirs()) }
                var expanded = 0L
                ZipInputStream(archive.inputStream().buffered()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val rawName = entry.name.replace('\\', '/')
                        val name = if (entry.isDirectory) rawName.trimEnd('/') else rawName
                        require(name.isNotBlank() && !name.startsWith("/") && name.split('/').all { it.isNotBlank() && it != "." && it != ".." }) { "Unsafe remote content path." }
                        require(name.count { it == '/' } <= 3) { "Remote content path is too deep." }
                        val target = File(staging, name)
                        require(target.canonicalPath.startsWith(staging.canonicalPath + File.separator)) { "Remote content path escaped staging directory." }
                        if (entry.isDirectory) {
                            require(target.exists() || target.mkdirs()) { "Cannot create remote content folder." }
                        } else {
                            val ext = name.substringAfterLast('.', "").lowercase()
                            require(ext in ALLOWED) { "Executable or unsupported remote file type rejected: .$ext" }
                            target.parentFile?.let { require(it.exists() || it.mkdirs()) { "Cannot create remote content folder." } }
                            target.outputStream().buffered().use { output -> val b = ByteArray(32768); while (true) { val n = zip.read(b); if (n < 0) break; expanded += n; require(expanded <= MAX_EXPANDED_BYTES) { "Expanded remote content exceeds limit." }; output.write(b, 0, n) } }
                        }
                        zip.closeEntry()
                    }
                }
                require(staging.listFiles()?.isNotEmpty() == true) { "Remote content bundle is empty." }
                val active = File(root, "active")
                val previous = File(root, "previous")
                previous.deleteRecursively()
                if (active.exists()) require(active.renameTo(previous)) { "Could not preserve previous remote content." }
                if (!staging.renameTo(active)) { if (previous.exists()) previous.renameTo(active); error("Could not activate remote content pack.") }
                check(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("version", version).commit()) { "Could not save remote content version." }
                previous.deleteRecursively(); archive.delete()
                callback(true, "Remote content v$version verified and applied. Restart JARVIS to reload data files.")
            } catch (error: Exception) {
                callback(false, error.message ?: "Remote content update failed.")
            } finally { connection?.disconnect() }
        }.start()
    }

    fun readText(relativePath: String): String? = runCatching {
        require(relativePath.split('/').all { it.isNotBlank() && it != "." && it != ".." })
        val root = File(context.filesDir, "remote-content/active")
        val file = File(root, relativePath)
        require(file.canonicalPath.startsWith(root.canonicalPath + File.separator))
        if (file.isFile && file.extension.lowercase() in setOf("json", "txt", "md")) file.readText() else null
    }.getOrNull()
}
