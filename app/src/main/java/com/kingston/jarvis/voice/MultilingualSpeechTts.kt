package com.kingston.jarvis.voice

import java.io.File
import java.util.ArrayDeque

/** One selected offline voice for every language; English/Tanglish is normalized before Piper Rasa. */
class MultilingualSpeechTts(private val voice: PiperRasaTamilTts) {
    @Volatile private var activeStreamingSession: StreamingSession? = null
    fun setSpeechSpeed(value: Float) = voice.setSpeechSpeed(value)
    fun setSpeechGain(value: Float) = voice.setSpeechGain(value)
    fun prepare(callback: (Boolean, String) -> Unit) { voice.prepare { ready, _, error -> callback(ready, error) } }

    /** Speaks a pre-generated short acknowledgement before a streamed cloud answer is queued. */
    fun speakAcknowledgement(onAmplitude: (Float) -> Unit = {}, onFirstAudio: (Long) -> Unit = {}, callback: (String) -> Unit = {}) {
        voice.speakTamil("ஓகே", onAmplitude, onFirstAudio, callback)
    }

    fun speak(text: String, onAmplitude: (Float) -> Unit = {}, onFirstAudio: (Long) -> Unit = {}, callback: (String) -> Unit) {
        activeStreamingSession?.cancel(); activeStreamingSession = null
        val speechText = SpeechLanguageSegmenter.segment(text).joinToString(" ") { segment -> TamilSpeechText.forSpeech(segment.text) }
        if (speechText.isBlank()) { callback("No readable speech text."); return }
        voice.speakTamil(speechText, onAmplitude, onFirstAudio) { status ->
            callback(SpeechStatusPolicy.userFacing(status))
        }
    }

    fun beginStreaming(onAmplitude: (Float) -> Unit = {}, onFirstAudio: (Long) -> Unit = {}, onSpeechText: (String) -> Unit = {}, onComplete: () -> Unit, onError: (String) -> Unit, isCurrent: () -> Boolean = { true }): StreamingSession {
        activeStreamingSession?.cancel()
        return StreamingSession(onAmplitude, onFirstAudio, onSpeechText, onComplete, onError, isCurrent).also { activeStreamingSession = it }
    }

    inner class StreamingSession internal constructor(
        private val onAmplitude: (Float) -> Unit,
        private val onFirstAudio: (Long) -> Unit,
        private val onSpeechText: (String) -> Unit,
        private val onComplete: () -> Unit,
        private val onError: (String) -> Unit,
        private val isCurrent: () -> Boolean,
    ) {
        private val lock = Any()
        private val sentenceBuffer = SpeechSentenceBuffer()
        private val queued = ArrayDeque<String>()
        private var speaking = false
        private var finished = false
        private var cancelled = false
        private var completed = false
        private var firstAudioReported = false
        private var readableSentenceCount = 0
        @Volatile private var currentSentence = ""
        val isCancelled: Boolean get() = synchronized(lock) { cancelled }
        fun currentSpeechText(): String = currentSentence

        fun append(delta: String) {
            if (!isCurrent()) { cancel(); return }
            synchronized(lock) { if (cancelled || finished || completed) return; sentenceBuffer.append(delta).forEach(queued::addLast) }
            pump()
        }
        fun finish() {
            finishIfCurrent(isCurrent)
        }
        /** Flushes the final buffered sentence only while its originating Live reply epoch is current. */
        fun finishIfCurrent(epochIsCurrent: () -> Boolean) {
            if (!epochIsCurrent() || !isCurrent()) { cancel(); return }
            synchronized(lock) { if (cancelled || finished || completed || !epochIsCurrent()) return; sentenceBuffer.finish().forEach(queued::addLast); finished = true }
            pump()
        }
        fun cancel() {
            synchronized(lock) { if (cancelled || completed) return; cancelled = true; queued.clear() }
            if (activeStreamingSession === this) activeStreamingSession = null
            voice.stopSpeaking()
        }
        private fun pump() {
            if (!isCurrent()) { cancel(); return }
            var next: String? = null
            var notifyComplete = false
            synchronized(lock) {
                if (cancelled || speaking || completed) return
                if (queued.isNotEmpty()) { next = queued.removeFirst(); speaking = true }
                else if (finished) { completed = true; notifyComplete = true }
            }
            if (notifyComplete) { if (!isCurrent()) { cancel(); return }; currentSentence = ""; onSpeechText(""); if (activeStreamingSession === this) activeStreamingSession = null; if (readableSentenceCount == 0) onError("TTS produced no readable speech text.") else onComplete(); return }
            val sentence = next ?: return
            currentSentence = sentence
            onSpeechText(sentence)
            val speechText = SpeechLanguageSegmenter.segment(sentence).joinToString(" ") { segment -> TamilSpeechText.forSpeech(segment.text) }
            if (speechText.isBlank()) { synchronized(lock) { speaking = false }; pump(); return }
            synchronized(lock) { readableSentenceCount++ }
            voice.speakTamil(speechText, onAmplitude, { latency ->
                val report = synchronized(lock) { if (firstAudioReported || cancelled) false else { firstAudioReported = true; true } }
                if (report && isCurrent()) onFirstAudio(latency)
            }) { status ->
                val failed = status.startsWith("Piper Rasa TTS failed", ignoreCase = true)
                if (failed) android.util.Log.e("JarvisTTS", "Offline speech engine failed: $status")
                synchronized(lock) { speaking = false; if (failed || !isCurrent()) cancelled = true }
                if (!isCurrent()) { if (activeStreamingSession === this) activeStreamingSession = null; return@speakTamil }
                if (failed) { if (activeStreamingSession === this) activeStreamingSession = null; onError("Speech output unavailable.") } else pump()
            }
        }
    }

    fun stopSpeaking() { activeStreamingSession?.cancel(); activeStreamingSession = null; voice.stopSpeaking() }
    fun release() { stopSpeaking(); voice.release() }
    fun synthesizeWavBlocking(text: String, output: File): PiperRasaTamilTts.SampleMetrics = voice.synthesizeWavBlocking(TamilSpeechText.forSpeech(text), output)
}
