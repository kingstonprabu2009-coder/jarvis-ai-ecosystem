package com.kingston.jarvis.voice

import android.content.Context
import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText

/** One process-wide, version-pinned Piper phonemizer shared by Tamil Rasa and English KittenTTS. */
object PiperPhonemizerRuntime {
    private val lock = Any()
    @Volatile private var initialized = false

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(lock) {
            if (!initialized) {
                val status = piperPhonemizeInitialize(context.applicationContext)
                check(status >= 0) { "Piper phonemizer initialization failed ($status)" }
                initialized = true
            }
        }
    }

    fun phonemize(text: String, language: String): Array<IntArray> {
        require(text.isNotBlank()) { "No text to phonemize" }
        return synchronized(lock) {
            val result = piperPhonemizeText(text, language)
                ?: error("Piper phonemizer could not process $language text")
            try {
                Array(result.numSentences) { index -> result.getPhonemes(index) }
                    .filter { it.isNotEmpty() }
                    .toTypedArray()
                    .also { check(it.isNotEmpty()) { "Piper phonemizer returned no $language phonemes" } }
            } finally {
                result.close()
            }
        }
    }
}
