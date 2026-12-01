package com.kingston.jarvis.voice

import android.content.Context
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.util.concurrent.Executors

/** Local streaming Tamil/Tanglish ASR. Model: Tiny Malaysian STT Transducer, Apache-2.0. */
data class SherpaAsrMetrics(
    val transcript: String,
    val firstPartialMs: Long,
    val finalizationMs: Long,
    val totalProcessingMs: Long,
    val endpointSegments: Int = 0,
)

class SherpaTamilAsr(context: Context) {
    private val appContext = context.applicationContext
    private val loader = Executors.newSingleThreadExecutor()
    @Volatile private var recognizer: OnlineRecognizer? = null
    @Volatile private var disposed = false
    @Volatile var isReady: Boolean = false
        private set

    fun prepare(callback: (Result<Unit>) -> Unit) {
        if (disposed) { callback(Result.failure(IllegalStateException("Tamil ASR has been released"))); return }
        if (isReady) { callback(Result.success(Unit)); return }
        loader.execute {
            try {
                val modelDir = "asr/tamil-streaming-320ms"
                val config = OnlineRecognizerConfig(
                    featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                    modelConfig = OnlineModelConfig(
                        transducer = OnlineTransducerModelConfig(
                            encoder = "$modelDir/encoder.int8.onnx",
                            decoder = "$modelDir/decoder.int8.onnx",
                            joiner = "$modelDir/joiner.int8.onnx",
                        ),
                        tokens = "$modelDir/tokens.txt",
                        numThreads = 1,
                        provider = "cpu",
                        // The pinned encoder metadata declares zipformer2r and exposes query_head_dims/value_head_dims.
                        // sherpa-onnx 2.0.3 routes this through its Zipformer2 transducer loader.
                        modelType = "zipformer2",
                    ),
                    endpointConfig = EndpointConfig(
                        rule1 = EndpointRule(false, 0.7f, 0.0f),
                        rule2 = EndpointRule(true, 0.7f, 0.0f),
                        rule3 = EndpointRule(false, 0.0f, 20.0f),
                    ),
                    enableEndpoint = true,
                    decodingMethod = "greedy_search",
                    maxActivePaths = 4,
                )
                android.util.Log.i("JarvisSherpaAsr", "Loading Tiny Malaysian streaming encoder as zipformer2 with sherpa-onnx 2.0.3")
                val loaded = OnlineRecognizer(assetManager = appContext.assets, config = config)
                // Exercise feature extraction + decoder once on silence while loading, so the first
                // real utterance does not pay the native runtime's lazy initialization cost.
                val warmStream = loaded.createStream()
                try {
                    warmStream.acceptWaveform(FloatArray(3200), 16000)
                    val warmDrain = SherpaDecodePolicy.drainReady(
                        isReady = { loaded.isReady(warmStream) },
                        decode = { loaded.decode(warmStream) },
                    )
                    if (warmDrain.limitReached) android.util.Log.w(
                        "JarvisSherpaAsr", "Warmup decode budget reached; remaining encoder frames deferred"
                    )
                } finally { warmStream.release() }
                android.util.Log.i("JarvisSherpaAsr", "Tiny Malaysian streaming ASR model loaded and decoder warmed successfully")
                if (disposed) {
                    loaded.release()
                    callback(Result.failure(IllegalStateException("Tamil ASR was released while loading")))
                } else {
                    recognizer = loaded
                    isReady = true
                    callback(Result.success(Unit))
                }
            } catch (error: Throwable) {
                isReady = false
                callback(Result.failure(error))
            }
        }
    }

    fun newStream(): OnlineStream = requireNotNull(recognizer) { "Tamil ASR is not ready" }.createStream()
    fun accept(stream: OnlineStream, samples: FloatArray, sampleRate: Int = 16000) = stream.acceptWaveform(samples, sampleRate)
    fun decodeReady(stream: OnlineStream) {
        val engine = requireNotNull(recognizer) { "Tamil ASR is not ready" }
        val result = SherpaDecodePolicy.drainReady(
            isReady = { engine.isReady(stream) },
            decode = { engine.decode(stream) },
        )
        if (result.limitReached) android.util.Log.w(
            "JarvisSherpaAsr", "Per-chunk decode budget reached; iterations=${result.iterations}"
        )
    }
    fun text(stream: OnlineStream): String = TamilSpeechText.normalizeAsrTranscript(requireNotNull(recognizer).getResult(stream).text)
    fun isEndpoint(stream: OnlineStream): Boolean = requireNotNull(recognizer).isEndpoint(stream)
    fun finish(stream: OnlineStream) {
        stream.acceptWaveform(FloatArray(1600), 16000) // 100 ms trailing silence for final phoneme stabilization
        stream.inputFinished()
        decodeReady(stream)
    }

    /**
     * Finalize at end silence, but never wait indefinitely for sherpa endpointing.
     * If endpoint/decode does not complete within the 3 s watchdog, retain the best
     * partial transcript already displayed in Live and reset the reusable stream.
     */
    fun finishAndReset(stream: OnlineStream, partialTranscript: String = ""): String {
        val engine = requireNotNull(recognizer) { "Tamil ASR is not ready" }
        val startedAt = android.os.SystemClock.elapsedRealtime()
        val partialFallback = partialTranscript.trim().ifBlank {
            runCatching { text(stream).trim() }.getOrDefault("")
        }
        var decodedText = ""
        var endpointReached = false
        var silenceFrames = 0
        try {
            val silenceFrame = FloatArray(320) // 20 ms at 16 kHz
            while (!endpointReached && silenceFrames < 150 && !SherpaDecodePolicy.watchdogExpired(
                    startedAt, android.os.SystemClock.elapsedRealtime()
                )) {
                val frameStartedAt = android.os.SystemClock.elapsedRealtime()
                stream.acceptWaveform(silenceFrame, 16000)
                decodeReady(stream)
                silenceFrames++
                endpointReached = engine.isEndpoint(stream)
                if (!endpointReached) {
                    val frameElapsed = android.os.SystemClock.elapsedRealtime() - frameStartedAt
                    if (frameElapsed < 20L) android.os.SystemClock.sleep(20L - frameElapsed)
                }
            }
            decodedText = runCatching { text(stream).trim() }.getOrDefault("")
        } catch (error: Exception) {
            android.util.Log.w("JarvisSherpaAsr", "Finalization stopped; retaining partial transcript", error)
        } finally {
            runCatching { engine.reset(stream) }.onFailure {
                android.util.Log.e("JarvisSherpaAsr", "Could not reset Live stream after finalization", it)
            }
        }
        val finalText = SherpaDecodePolicy.selectTranscript(decodedText, partialFallback)
        val elapsedMs = android.os.SystemClock.elapsedRealtime() - startedAt
        if (!endpointReached || elapsedMs >= SherpaDecodePolicy.FINALIZATION_WATCHDOG_MS) {
            android.util.Log.w(
                "JarvisSherpaAsr",
                "Finalization fallback; partial_used=${decodedText.isBlank()} endpoint=$endpointReached silence_frames=$silenceFrames elapsed_ms=$elapsedMs"
            )
        } else {
            android.util.Log.i("JarvisSherpaAsr", "Live endpoint reached; finalization_ms=$elapsedMs")
        }
        require(finalText.isNotBlank()) { "Local Tamil ASR produced no final or partial transcript" }
        return finalText
    }

    /** CI proof that multiple utterances can reuse one OnlineStream with decoder-only resets. */
    fun transcribeSegmentsOnPersistentStream(segments: List<FloatArray>, sampleRate: Int = 16000): List<String> {
        require(segments.isNotEmpty() && segments.all { it.isNotEmpty() }) { "No PCM utterance segments supplied" }
        val stream = newStream()
        try {
            return segments.map { samples ->
                var offset = 0
                while (offset < samples.size) {
                    val end = minOf(offset + 320, samples.size)
                    accept(stream, samples.copyOfRange(offset, end), sampleRate)
                    decodeReady(stream)
                    offset = end
                }
                finishAndReset(stream)
            }
        } finally {
            stream.release()
        }
    }

    /** CI benchmark: feed a WAV's PCM samples in 20 ms chunks and measure first partial/finalization. */
    fun transcribeSamples(samples: FloatArray, sampleRate: Int = 16000): SherpaAsrMetrics {
        require(samples.isNotEmpty()) { "No PCM samples supplied" }
        val stream = newStream()
        val started = System.nanoTime()
        var firstPartial = -1L
        var previousCombined = ""
        var segmentPartial = ""
        val completedSegments = mutableListOf<String>()
        var endpointSegments = 0
        val engine = requireNotNull(recognizer) { "Tamil ASR is not ready" }
        try {
            var offset = 0
            while (offset < samples.size) {
                val end = minOf(offset + 320, samples.size)
                accept(stream, samples.copyOfRange(offset, end), sampleRate)
                decodeReady(stream)
                segmentPartial = text(stream).trim()
                // The configured 20-second endpoint rule can end a long utterance even when
                // the input contains no silence. Preserve that segment and reset the decoder
                // before accepting more audio; otherwise the native stream is left past its
                // endpoint and long continuous input can stall inside OnlineRecognizer.decode().
                if (engine.isEndpoint(stream)) {
                    if (segmentPartial.isNotBlank()) completedSegments += segmentPartial
                    engine.reset(stream)
                    segmentPartial = ""
                    endpointSegments++
                }
                val combined = (completedSegments + segmentPartial).filter { it.isNotBlank() }.joinToString(" ")
                if (combined.isNotBlank() && combined != previousCombined) {
                    previousCombined = combined
                    if (firstPartial < 0L) firstPartial = (System.nanoTime() - started) / 1_000_000L
                }
                offset = end
            }
            val finalStart = System.nanoTime()
            finish(stream)
            val finalSegment = text(stream).trim().ifBlank { segmentPartial }
            val finalText = (completedSegments + finalSegment).filter { it.isNotBlank() }.joinToString(" ")
            val finalizationMs = (System.nanoTime() - finalStart) / 1_000_000L
            val totalMs = (System.nanoTime() - started) / 1_000_000L
            return SherpaAsrMetrics(finalText, firstPartial, finalizationMs, totalMs, endpointSegments)
        } finally {
            stream.release()
        }
    }

    fun release() {
        disposed = true
        isReady = false
        loader.shutdownNow()
        val current = recognizer
        recognizer = null
        try { current?.release() } catch (_: Exception) {}
    }
}
