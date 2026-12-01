package com.kingston.jarvis

import android.app.Application
import com.kingston.jarvis.voice.VoiceLexiconData

class JarvisApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        assets.open("voice_lexicon.json").bufferedReader(Charsets.UTF_8).use {
            VoiceLexiconData.loadJson(it.readText())
        }
    }
}
