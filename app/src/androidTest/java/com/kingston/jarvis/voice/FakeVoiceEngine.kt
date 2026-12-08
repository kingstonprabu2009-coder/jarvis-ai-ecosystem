package com.kingston.jarvis.voice

import java.util.concurrent.CopyOnWriteArrayList

/** Deterministic instrumentation voice provider; it never opens a socket or plays audio. */
class FakeVoiceEngine : VoiceEngine {
    val spokenTexts = CopyOnWriteArrayList<String>()
    val fallbackReasons = CopyOnWriteArrayList<String>()
    @Volatile var firstAudioCallbacks = 0
        private set
    @Volatile var completionCallbacks = 0
        private set
    @Volatile var cancelledTurns = 0
        private set
    @Volatile var stoppedSessions = 0
        private set
    @Volatile var closed = false
        private set
    @Volatile var nextFailure: String? = null

    override fun speak(text: String, onFirstAudio: (Long) -> Unit, onComplete: () -> Unit, onFallback: (String) -> Unit) {
        if (closed) { fallbackReasons += "voice_session_closed"; onFallback("voice_session_closed"); return }
        spokenTexts += text
        val failure = nextFailure.also { nextFailure = null }
        if (failure != null) {
            fallbackReasons += failure
            onFallback(failure)
        } else {
            firstAudioCallbacks++
            onFirstAudio(1L)
            completionCallbacks++
            onComplete()
        }
    }

    override fun cancelTurn() { cancelledTurns++ }
    override fun stopSession() { stoppedSessions++ }
    override fun close() { closed = true }
}
