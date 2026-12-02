package com.kingston.jarvis.voice

/** Blocks ASR fragments that are too short to be a reliable request, except parsed commands. */
object TinyUtterancePolicy {
    fun shouldIgnore(text: String, knownCommand: Boolean): Boolean = text.trim().length < 3 && !knownCommand
}
