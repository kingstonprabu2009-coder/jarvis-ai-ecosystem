package com.kingston.jarvis.voice

data class LiveTurnTimingSnapshot(
    val endSpeechToSendMs: Long?,
    val sendToFirstDeltaMs: Long?,
    val firstDeltaToFirstAudioMs: Long?,
    val endSpeechToFirstAudioMs: Long?,
    val micEndToTranscriptMs: Long?,
    val transcriptToFirstAudioMs: Long?,
)

/** Captures monotonic, per-turn app-side timings without making extra network or AI calls. */
class LiveTurnTiming {
    private var speechEndAtMs: Long? = null
    private var sendAtMs: Long? = null
    private var firstDeltaAtMs: Long? = null
    private var firstAudioAtMs: Long? = null
    private var transcriptAtMs: Long? = null

    @Synchronized fun markSpeechEnd(atMs: Long) {
        if (atMs >= 0L && speechEndAtMs == null) speechEndAtMs = atMs
    }

    @Synchronized fun markSend(atMs: Long) {
        if (atMs >= 0L && sendAtMs == null) sendAtMs = atMs
    }

    @Synchronized fun markFirstDelta(atMs: Long) {
        if (atMs >= 0L && firstDeltaAtMs == null) firstDeltaAtMs = atMs
    }

    @Synchronized fun markTranscript(atMs: Long) {
        if (atMs >= 0L && transcriptAtMs == null) transcriptAtMs = atMs
    }

    @Synchronized fun markFirstAudio(atMs: Long) {
        if (atMs >= 0L && firstAudioAtMs == null) firstAudioAtMs = atMs
    }

    @Synchronized fun snapshot(): LiveTurnTimingSnapshot = LiveTurnTimingSnapshot(
        endSpeechToSendMs = elapsed(speechEndAtMs, sendAtMs),
        sendToFirstDeltaMs = elapsed(sendAtMs, firstDeltaAtMs),
        firstDeltaToFirstAudioMs = elapsed(firstDeltaAtMs, firstAudioAtMs),
        endSpeechToFirstAudioMs = elapsed(speechEndAtMs, firstAudioAtMs),
        micEndToTranscriptMs = elapsed(speechEndAtMs, transcriptAtMs),
        transcriptToFirstAudioMs = elapsed(transcriptAtMs, firstAudioAtMs),
    )

    private fun elapsed(start: Long?, end: Long?): Long? =
        if (start != null && end != null && end >= start) end - start else null
}
