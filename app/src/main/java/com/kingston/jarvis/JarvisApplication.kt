package com.kingston.jarvis

import android.app.Application
import com.kingston.jarvis.voice.VoiceLexiconData

class JarvisApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching {
            assets.open("voice_lexicon.json").bufferedReader(Charsets.UTF_8).use {
                VoiceLexiconData.loadJson(it.readText())
            }
        }.onSuccess {
            android.util.Log.i("JarvisStartup", "voice_lexicon_loaded=true")
        }.onFailure { error ->
            // Optional correction data must never prevent the launcher Activity opening.
            android.util.Log.e("JarvisStartup", "voice_lexicon_load_failed; continuing with empty correction data", error)
            runCatching { VoiceLexiconData.ensureLoaded() }
                .onFailure { fallback -> android.util.Log.e("JarvisStartup", "voice_lexicon_fallback_failed", fallback) }
        }
    }
}
