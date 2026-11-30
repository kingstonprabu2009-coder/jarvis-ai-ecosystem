package com.kingston.jarvis.voice

import java.io.File

/** One selected offline voice for every language; English/Tanglish is normalized before Piper Rasa. */
class MultilingualSpeechTts(private val voice: PiperRasaTamilTts) {
    fun setSpeechSpeed(value: Float) = voice.setSpeechSpeed(value)

    fun prepare(callback: (Boolean, String) -> Unit) {
        voice.prepare { ready, _, error -> callback(ready, error) }
    }

    fun speak(
        text: String,
        onAmplitude: (Float) -> Unit = {},
        onFirstAudio: (Long) -> Unit = {},
        callback: (String) -> Unit
    ) {
        val speechText = TamilSpeechText.forSpeech(text)
        if (speechText.isBlank()) {
            callback("No readable speech text.")
            return
        }
        voice.speakTamil(speechText, onAmplitude, onFirstAudio) { status ->
            callback(if (status.startsWith("Speaking")) {
                "Speaking with Piper Rasa Male · one offline voice for Tamil, Tanglish and English."
            } else status)
        }
    }

    fun stopSpeaking() = voice.stopSpeaking()
    fun release() = voice.release()

    /** CI proof uses this same single voice for Tamil, English and mixed-language samples. */
    fun synthesizeWavBlocking(text: String, output: File): PiperRasaTamilTts.SampleMetrics =
        voice.synthesizeWavBlocking(TamilSpeechText.forSpeech(text), output)
}
