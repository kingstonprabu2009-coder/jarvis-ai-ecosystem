package com.kingston.jarvis.voice

import android.content.Context
import java.io.File

data class VoiceStatus(val available: Boolean, val message: String)

class VoiceAvailability(private val context: Context) {
    fun tamilStt() = check("models/shruti-tamil", "Shruti Tamil STT")
    private fun check(path: String, name: String): VoiceStatus {
        val file = File(context.filesDir, path)
        return if (file.exists() && file.walkTopDown().any { it.isFile }) {
            VoiceStatus(true, "$name model files found")
        } else {
            VoiceStatus(false, "$name is not installed yet.")
        }
    }
}
