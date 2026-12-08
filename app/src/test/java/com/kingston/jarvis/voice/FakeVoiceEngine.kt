package com.kingston.jarvis.voice

/** Deterministic voice provider for tests; never opens a socket or plays audio. */
class FakeVoiceEngine : VoiceEngine {
    val spokenTexts = mutableListOf<String>()
    var nextFailure: String? = null
    var cancelledTurns = 0
        private set
    var stoppedSessions = 0
        private set
    var closed = false
        private set

    override fun speak(text: String, onFirstAudio: (Long) -> Unit, onComplete: () -> Unit, onFallback: (String) -> Unit) {
        if (closed) { onFallback("voice_session_closed"); return }
        spokenTexts += text
        val failure = nextFailure
        nextFailure = null
        if (failure != null) onFallback(failure) else {
            onFirstAudio(1L)
            onComplete()
        }
    }

    override fun cancelTurn() { cancelledTurns++ }
    override fun stopSession() { stoppedSessions++ }
    override fun close() { closed = true }
}
