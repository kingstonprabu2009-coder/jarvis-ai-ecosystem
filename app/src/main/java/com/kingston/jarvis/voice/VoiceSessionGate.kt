package com.kingston.jarvis.voice

import kotlin.math.roundToInt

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

/** Tracks interruption without ever merging separate user utterances. */
class LiveUtteranceJoiner {
    private var replyActive = false
    @Synchronized fun beginReply(capture: TranscriptCapture) { replyActive = true }
    @Synchronized fun onSpeechResumed(): Boolean {
        if (!replyActive) return false
        replyActive = false
        return true
    }
    @Synchronized fun joinNext(capture: TranscriptCapture): TranscriptCapture = capture
    @Synchronized fun finishReply() { replyActive = false }
    @Synchronized fun clear() { replyActive = false }
}

object VoiceActivityGate {
    const val DEFAULT_END_OF_SPEECH_SILENCE_MS = 800L
    const val INCOMPLETE_SENTENCE_SILENCE_MS = 2_500L
    const val SIMPLE_COMMAND_SILENCE_MS = 500L
    const val MIN_CONFIGURABLE_SILENCE_MS = 500L
    const val MAX_CONFIGURABLE_SILENCE_MS = 3_000L
    const val END_OF_SPEECH_SILENCE_MS = DEFAULT_END_OF_SPEECH_SILENCE_MS

    /** Migrate the previous forced 2.5 s default to the 0.8 s quick default once. */
    fun migratePauseSeconds(storedSeconds: Float?, alreadyMigrated: Boolean): Float {
        val stored = storedSeconds?.coerceIn(0.5f, 3.0f)
        return if (!alreadyMigrated && (stored == null || stored == 2.5f)) 0.8f else (stored ?: 0.8f)
    }

    /** Snap the Settings slider to quarter-second increments. */
    fun quantizePauseSeconds(value: Float): Float =
        ((value.coerceIn(0.5f, 3.0f) * 4f).roundToInt() / 4f).coerceIn(0.5f, 3.0f)

    /** RMS level is normalized and amplified by the capture path; this rejects quiet room noise. */
    fun isSpeech(level: Float): Boolean = level >= 0.025f

    /** Once speech has started, retain quieter consonants and unstressed syllables. */
    fun isSpeechContinuation(level: Float): Boolean = level >= 0.0125f

    /** A cold first request or a request after five idle minutes gets a longer first-delta window. */
    fun firstDeltaDeadlineMs(nowMs: Long, previousRequestMs: Long): Long =
        if (previousRequestMs <= 0L || nowMs - previousRequestMs > 300_000L) 20_000L else 8_000L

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
            "stop", "jarvis stop", "stop scroll", "stop scrolling", "scroll stop", "pause", "resume", "go back", "back", "home", "recents", "recent apps", "type", "open app", "app open",
            "scroll", "scroll down", "scroll up", "swipe left", "swipe right", "swipe up", "swipe down", "move left", "move right", "move up", "move down",
            "volume up", "volume down", "mute", "unmute", "read dashboard", "open settings", "open camera", "open gallery",
            "open youtube", "open youtube studio", "open instagram", "open spotify", "open meesho", "open whatsapp", "open chrome", "open capcut",
            "open telegram", "open facebook", "open gmail", "open maps", "play song", "song play", "youtube song play", "youtube la song play", "play song on youtube"
        ) || Regex("(?i)^play .+ song$").matches(value) || value.startsWith("open ") || value.startsWith("type ")
    }

    /** A pause only ends an utterance after its text-sensitive silence threshold has elapsed. */
    class EndOfSpeechDetector(private val configuredSilenceMs: () -> Long = { DEFAULT_END_OF_SPEECH_SILENCE_MS }) {
        var hasSpeech: Boolean = false
            private set
        private var silenceStartedAt: Long? = null
        /** First quiet-frame timestamp, immediately after the final voiced frame. */
        val speechEndAtMs: Long? get() = silenceStartedAt

        fun observe(level: Float, nowMs: Long, transcript: String = ""): Boolean {
            if (if (hasSpeech) isSpeechContinuation(level) else isSpeech(level)) {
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


internal data class LiveContextTurn(val text: String, val role: String)

/** Keeps mic-turn transcripts available as bounded context after reconnect. */
internal object LiveTranscriptContext {
    fun merge(current: String, incoming: String): String {
        val next = incoming.trim()
        val previous = current.trim()
        if (next.isBlank()) return previous
        if (previous.isBlank() || next.startsWith(previous)) return next
        if (previous.endsWith(next)) return previous
        return if (previous.last().isLetterOrDigit() && next.first().isLetterOrDigit()) "$previous $next" else previous + next
    }

    fun recentTurns(turns: List<LiveContextTurn>): List<LiveContextTurn> =
        turns.filter { it.text.isNotBlank() && it.role in setOf("user", "model") }.takeLast(12)
}

object LiveThinkingRecoveryPolicy {
    const val DEADLINE_MS = 20_000L
    fun shouldRecover(elapsedMs: Long, stage: VoiceStage, responseInFlight: Boolean): Boolean =
        elapsedMs >= DEADLINE_MS && stage == VoiceStage.THINKING && responseInFlight
}
