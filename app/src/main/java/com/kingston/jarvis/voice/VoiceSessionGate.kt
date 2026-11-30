package com.kingston.jarvis.voice

/** Small, synchronized session gate shared by capture, cloud, playback and STOP callbacks. */
enum class VoiceStage { STOPPED, LISTENING, THINKING, SPEAKING, RECOVERING }

class VoiceSessionGate {
    private var generation = 0
    private var stage = VoiceStage.STOPPED

    @Synchronized fun start(): Int {
        generation += 1
        stage = VoiceStage.LISTENING
        return generation
    }

    @Synchronized fun transition(sessionId: Int, next: VoiceStage): Boolean {
        if (sessionId != generation || stage == VoiceStage.STOPPED) return false
        stage = next
        return true
    }

    @Synchronized fun isActive(sessionId: Int): Boolean = sessionId == generation && stage != VoiceStage.STOPPED
    @Synchronized fun currentStage(): VoiceStage = stage

    @Synchronized fun stop() {
        generation += 1
        stage = VoiceStage.STOPPED
    }
}

object VoiceActivityGate {
    /** RMS level is normalized and amplified by the capture path; this rejects quiet room noise. */
    fun isSpeech(level: Float): Boolean = level >= 0.025f
}
