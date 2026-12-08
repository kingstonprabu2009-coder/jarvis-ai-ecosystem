package com.kingston.jarvis.voice

/** Normalizes Tamil ASR output before commands, history and the cloud brain receive it. */
object TamilSpeechText {
    fun normalizeAsrTranscript(input: String): String =
        com.kingston.jarvis.control.SpeechCommandNormalizer.correctAsrTranscript(input)
}
