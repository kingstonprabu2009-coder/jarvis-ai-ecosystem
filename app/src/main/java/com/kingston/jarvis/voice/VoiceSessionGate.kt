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
    const val END_OF_SPEECH_SILENCE_MS = 3000L

    /** RMS level is normalized and amplified by the capture path; this rejects quiet room noise. */
    fun isSpeech(level: Float): Boolean = level >= 0.025f

    /** Shared pause detector: silence before speech never ends a turn; pauses reset on speech. */
    class EndOfSpeechDetector {
        var hasSpeech: Boolean = false
            private set
        private var silenceStartedAt: Long? = null

        fun observe(level: Float, nowMs: Long): Boolean {
            if (isSpeech(level)) {
                hasSpeech = true
                silenceStartedAt = null
                return false
            }
            if (!hasSpeech) return false
            val started = silenceStartedAt ?: nowMs.also { silenceStartedAt = it }
            return nowMs - started >= END_OF_SPEECH_SILENCE_MS
        }
    }
}
