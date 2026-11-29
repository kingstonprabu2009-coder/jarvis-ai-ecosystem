package com.kingston.jarvis.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

data class TtsEngineOption(val packageName: String, val label: String)

class SelectableTtsEngine(private val context: Context) {
    private var engine: TextToSpeech? = null
    private var ready = false
    private var languageAvailable = false
    private var selectedPackage: String? = null

    @Synchronized
    fun select(packageName: String, callback: (String) -> Unit) {
        release()
        selectedPackage = packageName
        callback("Connecting to selected engine: $packageName")
        engine = TextToSpeech(context, { status ->
            synchronized(this) {
                val active = engine
                if (status != TextToSpeech.SUCCESS || active == null || selectedPackage != packageName) {
                    ready = false
                    languageAvailable = false
                    callback("UNAVAILABLE: selected engine failed to initialize. No fallback was used.")
                    return@synchronized
                }
                ready = true
                val result = active.setLanguage(Locale("ta", "IN"))
                languageAvailable = result != TextToSpeech.LANG_MISSING_DATA &&
                    result != TextToSpeech.LANG_NOT_SUPPORTED
                callback(
                    if (languageAvailable) "READY: Tamil (India) is supported by $packageName."
                    else "CONNECTED, BUT TAMIL IS NOT SUPPORTED by $packageName. No other voice will be substituted."
                )
            }
        }, packageName)
    }

    @Synchronized
    fun speakTamilSample(callback: (String) -> Unit) {
        val active = engine
        if (!ready || active == null) {
            callback("Select and connect an engine first.")
            return
        }
        if (!languageAvailable) {
            callback("BLOCKED: selected engine has no confirmed Tamil (India) voice.")
            return
        }
        val result = active.speak(
            "வணக்கம். நான் ஜார்விஸ். தமிழ் குரல் சோதனை.",
            TextToSpeech.QUEUE_FLUSH,
            null,
            "jarvis-tamil-engine-test"
        )
        callback(if (result == TextToSpeech.SUCCESS) "Tamil sample sent to the selected engine." else "Selected engine could not start speech.")
    }

    @Synchronized
    fun speakTamil(text: String, callback: (String) -> Unit) {
        val active = engine
        if (!ready || active == null) { callback("TTS unavailable: selected engine is not ready."); return }
        if (!languageAvailable) { callback("TTS unavailable: selected engine does not support Tamil (India)."); return }
        val result = active.speak(text.take(500), TextToSpeech.QUEUE_FLUSH, null, "jarvis-live-reply")
        callback(if (result == TextToSpeech.SUCCESS) "Speaking with selected engine: ${selectedPackage}" else "Selected engine rejected speech.")
    }

    @Synchronized
    fun stopSpeaking() {
        try { engine?.stop() } catch (_: Exception) {}
    }

    @Synchronized
    fun release() {
        ready = false
        languageAvailable = false
        engine?.stop()
        engine?.shutdown()
        engine = null
        selectedPackage = null
    }
}
