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
                    while (loaded.isReady(warmStream)) loaded.decode(warmStream)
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
        while (engine.isReady(stream)) engine.decode(stream)
    }
    fun text(stream: OnlineStream): String = TamilSpeechText.normalizeAsrTranscript(requireNotNull(recognizer).getResult(stream).text)
    fun isEndpoint(stream: OnlineStream): Boolean = requireNotNull(recognizer).isEndpoint(stream)
    fun finish(stream: OnlineStream) {
        stream.acceptWaveform(FloatArray(1600), 16000) // 100 ms trailing silence for final phoneme stabilization
        stream.inputFinished()
        decodeReady(stream)
    }

    /** Finalize at an endpoint and reset the same OnlineStream for the next Live utterance. */
    fun finishAndReset(stream: OnlineStream): String {
        val engine = requireNotNull(recognizer) { "Tamil ASR is not ready" }
        val finalText = try {
            // InputFinished() permanently forbids further AcceptWaveform() calls on this
            // OnlineStream in sherpa-onnx 2.0.3. Live sessions reuse the stream, so feed
            // trailing silence in the same 20 ms frames as live audio, up to 2 s, and reset
            // only after the recognizer confirms its configured endpoint.
            val silenceFrame = FloatArray(320)
            var trailingSilenceSamples = 0
            while (!engine.isEndpoint(stream) && trailingSilenceSamples < 32_000) {
                stream.acceptWaveform(silenceFrame, 16000)
                decodeReady(stream)
                trailingSilenceSamples += silenceFrame.size
            }
            check(engine.isEndpoint(stream)) { "Local Tamil ASR did not reach an endpoint after 2 s of trailing silence" }
            text(stream).trim()
        } finally {
            engine.reset(stream)
        }
        require(finalText.isNotBlank()) { "Local Tamil ASR returned an empty transcript" }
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
        var previous = ""
        try {
            var offset = 0
            while (offset < samples.size) {
                val end = minOf(offset + 320, samples.size)
                accept(stream, samples.copyOfRange(offset, end), sampleRate)
                decodeReady(stream)
                val partial = text(stream).trim()
                if (partial.isNotBlank() && partial != previous) {
                    previous = partial
                    if (firstPartial < 0L) firstPartial = (System.nanoTime() - started) / 1_000_000L
                }
                offset = end
            }
            val finalStart = System.nanoTime()
            finish(stream)
            val finalText = text(stream).trim().ifBlank { previous }
            val finalizationMs = (System.nanoTime() - finalStart) / 1_000_000L
            val totalMs = (System.nanoTime() - started) / 1_000_000L
            return SherpaAsrMetrics(finalText, firstPartial, finalizationMs, totalMs)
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
