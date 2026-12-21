package com.kingston.jarvis.security

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.concurrent.atomic.AtomicBoolean

/** Keeps one redacted crash report in app-private storage until the user explicitly sends it. */
class CrashReportManager(context: Context) {
    private val reportFile = File(context.filesDir, "pending-crash-report.txt")

    fun install() {
        if (!installed.compareAndSet(false, true)) return
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val writer = StringWriter()
                error.printStackTrace(PrintWriter(writer))
                reportFile.writeText(redactForUpload(writer.toString()).take(MAX_REPORT_CHARS))
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun readPending(): String? = runCatching {
        reportFile.takeIf { it.isFile && it.length() in 1..MAX_REPORT_BYTES.toLong() }?.readText()?.take(MAX_REPORT_CHARS)
    }.getOrNull()?.takeIf { it.isNotBlank() }

    fun clear() { runCatching { reportFile.delete() } }

    companion object {
        private const val MAX_REPORT_CHARS = 11000
        private const val MAX_REPORT_BYTES = MAX_REPORT_CHARS * 4
        private val installed = AtomicBoolean(false)

        internal fun redactForUpload(raw: String): String = raw.take(MAX_REPORT_CHARS)
            .replace(Regex("(?i)Bearer\\s+[^\\s\\\"'`]+"), "Bearer [REDACTED]")
            .replace(Regex("(?i)(password|passcode|otp|api[_-]?key|secret|token|authorization)(\\s*[:=]\\s*)[^\\s,;]+"), "$1$2[REDACTED]")
            .replace(Regex("(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b"), "[EMAIL]")
            .replace(Regex("\\b(?:\\+?\\d[\\d ()-]{8,}\\d)\\b"), "[PHONE]")
            .replace(Regex("https?://[^\\s)]+", RegexOption.IGNORE_CASE), "[URL]")
            .take(MAX_REPORT_CHARS)
    }
}
