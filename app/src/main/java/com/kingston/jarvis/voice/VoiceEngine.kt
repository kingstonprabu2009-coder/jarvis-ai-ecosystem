package com.kingston.jarvis.voice

/** Text-to-audio provider contract used by the Live voice flow. */
interface VoiceEngine {
    /** Establishes the provider session before the first user reply; test fakes may keep the no-op default. */
    fun prepare() = Unit

    fun speak(
        text: String,
        onFirstAudio: (Long) -> Unit,
        onComplete: () -> Unit,
        onFallback: (String) -> Unit,
    )

    fun cancelTurn()
    fun stopSession()
    fun close()
}
