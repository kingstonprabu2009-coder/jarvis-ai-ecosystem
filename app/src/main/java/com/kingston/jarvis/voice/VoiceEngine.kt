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

    fun startAudioInput(onFirstAudio: (Long) -> Unit = {}, onComplete: () -> Unit = {}, onFallback: (String) -> Unit = {}) = Unit
    fun sendAudioPcm16k(pcm: ByteArray) = Unit
    fun endAudioInput(speechEndAtMs: Long? = null) = Unit
    fun setInputTranscriptListener(listener: (String) -> Unit) = Unit
    /** Reports the authenticated provider-session state; implementations may update asynchronously. */
    fun setConnectionStatusListener(listener: (String) -> Unit) = Unit
    fun setFunctionCallListener(listener: (String, String, org.json.JSONObject) -> Unit) = Unit
    fun sendFunctionResponse(id: String, name: String, result: String) = Unit

    fun cancelTurn()
    fun stopSession()
    fun close()
}
