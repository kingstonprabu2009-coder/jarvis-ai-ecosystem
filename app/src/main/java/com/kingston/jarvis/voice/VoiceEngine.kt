package com.kingston.jarvis.voice

/** Text-to-audio provider contract used by the Live voice flow. */
interface VoiceEngine {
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
