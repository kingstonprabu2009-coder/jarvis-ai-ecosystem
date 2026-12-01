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

/** Joins a resumed utterance to the request whose reply was interrupted by new speech. */
class LiveUtteranceJoiner {
    private var activeReplyCapture: TranscriptCapture? = null
    private var interruptedCapture: TranscriptCapture? = null

    @Synchronized fun beginReply(capture: TranscriptCapture) {
        activeReplyCapture = capture
    }

    @Synchronized fun onSpeechResumed(): Boolean {
        val active = activeReplyCapture ?: return false
        interruptedCapture = interruptedCapture?.let { merge(it, active) } ?: active
        activeReplyCapture = null
        return true
    }

    @Synchronized fun joinNext(capture: TranscriptCapture): TranscriptCapture {
        val previous = interruptedCapture
        interruptedCapture = null
        val joined = if (previous == null) capture else merge(previous, capture)
        activeReplyCapture = joined
        return joined
    }

    @Synchronized fun finishReply() {
        activeReplyCapture = null
    }

    @Synchronized fun clear() {
        activeReplyCapture = null
        interruptedCapture = null
    }

    private fun merge(first: TranscriptCapture, second: TranscriptCapture) = TranscriptCapture(
        text = (first.text + " " + second.text).trim(),
        audioSeconds = first.audioSeconds + second.audioSeconds,
        firstPartialMs = if (first.firstPartialMs >= 0L) first.firstPartialMs else second.firstPartialMs,
        captureMs = first.captureMs + second.captureMs,
        finalizationMs = first.finalizationMs + second.finalizationMs
    )
}

object VoiceActivityGate {
    const val DEFAULT_END_OF_SPEECH_SILENCE_MS = 1_500L
    const val INCOMPLETE_SENTENCE_SILENCE_MS = 2_500L
    const val SIMPLE_COMMAND_SILENCE_MS = 500L
    const val MIN_CONFIGURABLE_SILENCE_MS = 500L
    const val MAX_CONFIGURABLE_SILENCE_MS = 3_000L
    const val END_OF_SPEECH_SILENCE_MS = DEFAULT_END_OF_SPEECH_SILENCE_MS

    /** RMS level is normalized and amplified by the capture path; this rejects quiet room noise. */
    fun isSpeech(level: Float): Boolean = level >= 0.025f

    fun effectiveSilenceMs(transcript: String, configuredMs: Long): Long {
        val base = configuredMs.coerceIn(MIN_CONFIGURABLE_SILENCE_MS, MAX_CONFIGURABLE_SILENCE_MS)
        val normalized = transcript.trim().lowercase()
            .replace(Regex("[.!?,;:]+$"), "")
            .replace(Regex("\\s+"), " ")
        if (normalized.isBlank()) return base
        val incompleteSuffixes = listOf(
            "open panni", "open panni vittu", "panni", "pannitu", "apram", "appuram",
            "and", "then", "after", "because", "if", "when", "with", "to", "for", "but",
            "and then", "after that", "next"
        )
        if (incompleteSuffixes.any { normalized == it || normalized.endsWith(" $it") }) {
            return maxOf(base, INCOMPLETE_SENTENCE_SILENCE_MS)
        }
        if (isClearlyCompleteSimpleCommand(normalized)) return minOf(base, SIMPLE_COMMAND_SILENCE_MS)
        return base
    }

    fun isClearlyCompleteSimpleCommand(text: String): Boolean {
        val value = text.trim().lowercase().replace(Regex("[.!?,;:]+$"), "").replace(Regex("\\s+"), " ")
        return value in setOf(
            "stop", "jarvis stop", "pause", "resume", "go back", "back", "scroll down", "scroll up",
            "volume up", "volume down", "mute", "unmute", "read dashboard", "open settings",
            "open camera", "open gallery", "open youtube", "open instagram", "open spotify"
        )
    }

    /** A pause only ends an utterance after its text-sensitive silence threshold has elapsed. */
    class EndOfSpeechDetector(private val configuredSilenceMs: () -> Long = { DEFAULT_END_OF_SPEECH_SILENCE_MS }) {
        var hasSpeech: Boolean = false
            private set
        private var silenceStartedAt: Long? = null

        fun observe(level: Float, nowMs: Long, transcript: String = ""): Boolean {
            if (isSpeech(level)) {
                hasSpeech = true
                silenceStartedAt = null
                return false
            }
            if (!hasSpeech) return false
            val started = silenceStartedAt ?: nowMs.also { silenceStartedAt = it }
            val required = effectiveSilenceMs(transcript, configuredSilenceMs())
            return nowMs - started >= required
        }

        fun reset() {
            hasSpeech = false
            silenceStartedAt = null
        }
    }
}
