package com.kingston.jarvis

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Downloads a signed JARVIS APK, verifies its bytes, package, version and signing
 * certificate, then hands installation to Android's trusted package installer.
 */
class AppUpdateManager(private val context: Context) {
    companion object {
        const val EXPECTED_SIGNER_SHA256 = "2c4916a820317c8612198239970d2fc8a7c20eb80d6cdb4bef3f905bda3575cf"
        private const val MAX_APK_BYTES = 220L * 1024L * 1024L
    }

    fun downloadAndVerify(url: String, expectedSha256: String, callback: (File?, String) -> Unit) {
        Thread {
            var connection: HttpURLConnection? = null
            try {
                val parsed = URL(url)
                require(parsed.protocol == "https") { "Update URL must use HTTPS." }
                require(parsed.host in setOf("github.com", "objects.githubusercontent.com", "releases.githubusercontent.com")) {
                    "Update host is not approved."
                }
                require(expectedSha256.matches(Regex("[a-fA-F0-9]{64}"))) { "Update checksum is invalid." }
                val directory = File(context.cacheDir, "verified-updates")
                if (!directory.exists() && !directory.mkdirs()) error("Cannot create update cache.")
                val partial = File(directory, "jarvis-update.apk.part")
                val apk = File(directory, "jarvis-update.apk")
                connection = (parsed.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 60000
                    instanceFollowRedirects = true
                    useCaches = false
                    setRequestProperty("Accept", "application/vnd.android.package-archive")
                }
                val code = connection.responseCode
                require(code in 200..299) { "APK download failed (HTTP $code)." }
                val length = connection.contentLengthLong
                require(length <= 0L || length <= MAX_APK_BYTES) { "Update APK exceeds the size limit." }
                connection.inputStream.use { input ->
                    partial.outputStream().buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= MAX_APK_BYTES) { "Update APK exceeds the size limit." }
                            output.write(buffer, 0, count)
                        }
                    }
                }
                val digest = MessageDigest.getInstance("SHA-256")
                partial.inputStream().buffered().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        digest.update(buffer, 0, count)
                    }
                }
                val actualHash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                require(actualHash.equals(expectedSha256, true)) { "Downloaded APK checksum does not match." }

                val flags = if (Build.VERSION.SDK_INT >= 28) {
                    android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
                } else {
                    @Suppress("DEPRECATION")
                    android.content.pm.PackageManager.GET_SIGNATURES
                }
                val archive = context.packageManager.getPackageArchiveInfo(partial.absolutePath, flags)
                    ?: error("Downloaded file is not a valid Android APK.")
                require(archive.packageName == context.packageName) { "Update belongs to a different app." }
                val current = context.packageManager.getPackageInfo(context.packageName, 0)
                val newVersion = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
                val currentVersion = if (Build.VERSION.SDK_INT >= 28) current.longVersionCode else current.versionCode.toLong()
                require(newVersion > currentVersion) { "This update is not newer than the installed app." }
                val signatures = if (Build.VERSION.SDK_INT >= 28) {
                    archive.signingInfo?.apkContentsSigners
                } else {
                    @Suppress("DEPRECATION")
                    archive.signatures
                }
                require(!signatures.isNullOrEmpty()) { "APK signing certificate is missing." }
                val signer = MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray())
                    .joinToString("") { "%02x".format(it.toInt() and 0xff) }
                require(signer.equals(EXPECTED_SIGNER_SHA256, true)) { "APK signing certificate does not match JARVIS." }
                if (apk.exists()) apk.delete()
                require(partial.renameTo(apk)) { "Could not finalize the verified update file." }
                callback(apk, "Update downloaded and verified.")
            } catch (error: Exception) {
                callback(null, error.message ?: "Update download failed.")
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    fun installOrRequestPermission(apk: File): String {
        require(apk.isFile && apk.length() > 0L) { "Verified update file is missing." }
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            val settings = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settings)
            return "Android permission open aachu. Allow JARVIS to install updates; app-kku thirumbi vandhu Install Update tap pannunga."
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val install = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(install)
        return "Android installer open aachu. Confirm pannina JARVIS same app-ah update aagum."
    }
}
