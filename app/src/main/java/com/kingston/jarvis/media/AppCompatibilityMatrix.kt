package com.kingston.jarvis.media

data class AppCompatibilityEntry(val packageName: String, val appVersion: String, val workflow: String, val expectedPostcondition: String, val verifiedAtMs: Long?, val status: CompatibilityStatus)
enum class CompatibilityStatus { SUPPORTED, PARTIAL, NOT_VERIFIED, UNSUPPORTED }

object AppCompatibilityPolicy {
    fun verifyPostcondition(entry: AppCompatibilityEntry, installedVersion: String, before: com.kingston.jarvis.agent.ScreenSnapshot, after: com.kingston.jarvis.agent.ScreenSnapshot, expectedAnyLabels: Set<String>): Boolean =
        entry.packageName.isNotBlank() && installedVersion.isNotBlank() && entry.expectedPostcondition.isNotBlank() &&
            after.ref.packageName == entry.packageName && before.ref.isUsable() && after.ref.isUsable() &&
            before.ref.fingerprint != after.ref.fingerprint && expectedAnyLabels.isNotEmpty() &&
            after.visibleLabels.any { label -> expectedAnyLabels.any { expected -> label.equals(expected, true) } }

    fun recordVerification(entry: AppCompatibilityEntry, installedVersion: String, nowMs: Long, before: com.kingston.jarvis.agent.ScreenSnapshot, after: com.kingston.jarvis.agent.ScreenSnapshot, expectedAnyLabels: Set<String>): AppCompatibilityEntry? =
        if (nowMs > 0L && verifyPostcondition(entry, installedVersion, before, after, expectedAnyLabels)) entry.copy(appVersion = installedVersion, verifiedAtMs = nowMs, status = CompatibilityStatus.SUPPORTED) else null

    fun verified(entry: AppCompatibilityEntry, installedVersion: String, nowMs: Long): Boolean = entry.status == CompatibilityStatus.SUPPORTED && entry.packageName.isNotBlank() && entry.workflow.isNotBlank() && entry.expectedPostcondition.isNotBlank() && entry.appVersion == installedVersion && entry.verifiedAtMs != null && entry.verifiedAtMs in 1L..nowMs
    fun defaultMatrix(): List<AppCompatibilityEntry> = listOf(
        AppCompatibilityEntry("com.lemon.lvoverseas", "", "open_project_split_trim_export", "project timeline visible and selected clip duration changed", null, CompatibilityStatus.NOT_VERIFIED),
        AppCompatibilityEntry("com.google.android.youtube", "", "open_video_upload", "upload editor screen visible; publish requires confirmation", null, CompatibilityStatus.NOT_VERIFIED),
        AppCompatibilityEntry("com.instagram.android", "", "open_reel_draft", "reel editor screen visible; share requires confirmation", null, CompatibilityStatus.NOT_VERIFIED)
    )
}
