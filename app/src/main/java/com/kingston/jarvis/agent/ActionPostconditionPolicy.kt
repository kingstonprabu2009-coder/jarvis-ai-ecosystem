package com.kingston.jarvis.agent

/** Postconditions are evaluated against a fresh snapshot, never against the action's own success flag. */
data class ActionCheckpoint(
    val actionId: String,
    val packageName: String,
    val expectedAnyLabel: Set<String>,
    val beforeFingerprint: String,
    val attempts: Int = 0,
    val beforeRevision: Long = -1L,
    val beforeCapturedAtElapsedMs: Long = -1L
)
enum class PostconditionResult { VERIFIED, NO_CHANGE, WRONG_PACKAGE, STALE_OR_INVALID }

data class RecoveryDecision(val retry: Boolean, val checkpointRequired: Boolean, val reason: String)

object ActionPostconditionPolicy {
    const val MAX_RECOVERY_ATTEMPTS = 2
    fun verify(checkpoint: ActionCheckpoint, after: ScreenSnapshot): PostconditionResult = when {
        checkpoint.actionId.isBlank() || checkpoint.packageName.isBlank() || checkpoint.beforeFingerprint.isBlank() -> PostconditionResult.STALE_OR_INVALID
        !after.ref.isUsable() -> PostconditionResult.STALE_OR_INVALID
        after.ref.packageName != checkpoint.packageName -> PostconditionResult.WRONG_PACKAGE
        // An identical observation is a valid NO_CHANGE result, not a malformed fresh snapshot.
        after.ref.fingerprint == checkpoint.beforeFingerprint -> PostconditionResult.NO_CHANGE
        checkpoint.beforeRevision >= 0L && after.ref.revision <= checkpoint.beforeRevision -> PostconditionResult.STALE_OR_INVALID
        checkpoint.beforeCapturedAtElapsedMs >= 0L && after.ref.capturedAtElapsedMs < checkpoint.beforeCapturedAtElapsedMs -> PostconditionResult.STALE_OR_INVALID
        checkpoint.expectedAnyLabel.isNotEmpty() && after.visibleLabels.any { label -> checkpoint.expectedAnyLabel.any { it.equals(label, true) } } -> PostconditionResult.VERIFIED
        else -> PostconditionResult.NO_CHANGE
    }
    fun verifyTransition(before: ScreenSnapshot, after: ScreenSnapshot): PostconditionResult = when {
        !before.ref.isUsable() || !after.ref.isUsable() -> PostconditionResult.STALE_OR_INVALID
        // Same fingerprint means the UI did not change; revision freshness is irrelevant to that result.
        before.ref.fingerprint == after.ref.fingerprint -> PostconditionResult.NO_CHANGE
        after.ref.revision <= before.ref.revision || after.ref.capturedAtElapsedMs < before.ref.capturedAtElapsedMs -> PostconditionResult.STALE_OR_INVALID
        else -> PostconditionResult.VERIFIED
    }

    fun isActionComplete(result: PostconditionResult): Boolean = result == PostconditionResult.VERIFIED
    fun isActionComplete(outcome: AgentTapOutcome): Boolean = outcome == AgentTapOutcome.ACCEPTED_VISIBLE_CHANGE

    fun recover(result: PostconditionResult, attempts: Int): RecoveryDecision = when (result) {
        PostconditionResult.VERIFIED -> RecoveryDecision(false, false, "postcondition_verified")
        PostconditionResult.WRONG_PACKAGE, PostconditionResult.STALE_OR_INVALID -> RecoveryDecision(false, true, "screen_changed_refresh_and_replan")
        PostconditionResult.NO_CHANGE -> RecoveryDecision(false, true, if (attempts >= MAX_RECOVERY_ATTEMPTS) "retry_budget_exhausted_refresh_and_replan" else "refresh_and_replan_before_any_retry")
    }
}
