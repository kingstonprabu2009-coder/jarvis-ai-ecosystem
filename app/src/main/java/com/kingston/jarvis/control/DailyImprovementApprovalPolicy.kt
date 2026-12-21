package com.kingston.jarvis.control

/** User approval is mandatory before a learned phrase can enter the active correction memory. */
object DailyImprovementApprovalPolicy {
    fun canPromote(stagedCount: Int, privateMode: Boolean, explicitlyApproved: Boolean): Boolean =
        stagedCount > 0 && !privateMode && explicitlyApproved

    fun canApply(heard: String, intended: String, privateMode: Boolean): Boolean {
        if (privateMode) return false
        val safeHeard = VoiceLearningStore.sanitize(heard) ?: return false
        val safeIntended = VoiceLearningStore.sanitize(intended) ?: return false
        return safeHeard.isNotBlank() && safeIntended.isNotBlank() &&
            !safeHeard.equals(safeIntended, ignoreCase = true)
    }
}
