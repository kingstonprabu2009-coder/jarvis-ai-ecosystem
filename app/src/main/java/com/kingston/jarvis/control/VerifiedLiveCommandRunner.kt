package com.kingston.jarvis.control

import android.content.Context
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import com.kingston.jarvis.security.SafetyPolicy

/** Executes the explicit YouTube chain only; each step must be confirmed by live Accessibility state. */
object VerifiedLiveCommandRunner {
    private const val YOUTUBE = "com.google.android.youtube"
    @Volatile private var undoPackage: String? = null
    @Volatile private var chainGeneration: Long = 0L

    fun cancel() { chainGeneration++ }

    suspend fun execute(context: Context, plan: ChainedVoiceCommandPlan): DeviceActionResult {
        val generation = ++chainGeneration
        val service = JarvisAccessibilityService.active
            ?: return DeviceActionResult("Enable JARVIS Accessibility before running this multi-step command.")
        if (!service.canControlCurrentWindow()) return DeviceActionResult("Blocked: this screen is protected.")
        if (SafetyPolicy.isBlockedPackage(YOUTUBE)) return DeviceActionResult("Blocked by JARVIS safety policy.")
        if (context.packageManager.getLaunchIntentForPackage(YOUTUBE) == null)
            return DeviceActionResult("Failed at step: open app. YouTube is not installed.")
        val previous = service.activePackageName()
        undoPackage = previous
        val steps = listOf("open app", "search", "type", "play")
        for ((index, step) in steps.withIndex()) {
            var passed = false
            for (attempt in 0..1) {
                if (generation != chainGeneration) return DeviceActionResult("Command chain cancelled.")
                if (verify(service, index, plan.query)) { passed = true; break }
                perform(context, service, index, plan.query)
                if (waitForVerification(service, index, plan.query, generation)) { passed = true; break }
            }
            if (!passed) {
                undoPackage = previous
                return DeviceActionResult("Failed at step: $step after one retry. Say 'undo' to return to the previous app.")
            }
        }
        undoPackage = previous
        return DeviceActionResult("Done: YouTube opened, searched '${plan.query}', entered the query, and opened the first result. All four steps verified on screen.")
    }

    suspend fun undo(): DeviceActionResult {
        cancel()
        val service = JarvisAccessibilityService.active
            ?: return DeviceActionResult("Undo unavailable: JARVIS Accessibility is not enabled.")
        val target = undoPackage ?: return DeviceActionResult("Undo unavailable: there is no verified JARVIS command to reverse.")
        if (SafetyPolicy.isBlockedPackage(target)) return DeviceActionResult("Undo blocked by JARVIS safety policy.")
        if (service.activePackageName() == target) { undoPackage = null; return DeviceActionResult("Undo complete: already back in the previous app.") }
        val opened = service.safeOpenApp(target)
        if (!opened) return DeviceActionResult("Undo failed: could not restore the previous app.")
        val restored = withTimeoutOrNull(5_000L) {
            while (service.activePackageName() != target) delay(150L)
            true
        } == true
        if (restored) { undoPackage = null; return DeviceActionResult("Undo complete: returned to the previous app and verified it on screen.") }
        return DeviceActionResult("Undo failed: previous app did not return; no further action taken.")
    }

    private suspend fun waitForVerification(service: JarvisAccessibilityService, step: Int, query: String, generation: Long): Boolean =
        withTimeoutOrNull(7_000L) {
            while (generation == chainGeneration) {
                if (verify(service, step, query)) return@withTimeoutOrNull true
                delay(180L)
            }
            false
        } == true

    private fun verify(service: JarvisAccessibilityService, step: Int, query: String): Boolean {
        if (!service.canControlCurrentWindow()) return false
        return when (step) {
            0 -> service.activePackageName() == YOUTUBE
            1 -> service.activePackageName() == YOUTUBE && service.hasEditableSearchField()
            2 -> service.activePackageName() == YOUTUBE && service.searchResultsVisible(query)
            3 -> service.activePackageName() == YOUTUBE && service.isPlaybackScreen()
            else -> false
        }
    }

    private fun perform(context: Context, service: JarvisAccessibilityService, step: Int, query: String) {
        if (!service.canControlCurrentWindow()) return
        when (step) {
            0 -> service.safeOpenApp(YOUTUBE)
            1 -> service.tapVisibleLabel("Search", "Search YouTube", "Search YouTube videos")
            2 -> {
                if (service.safeType(query) && service.focusedEditableText()?.trim() == query) {
                    service.submitFocusedSearch()
                }
            }
            3 -> service.tapFirstVideoResult(query)
        }
    }
}
