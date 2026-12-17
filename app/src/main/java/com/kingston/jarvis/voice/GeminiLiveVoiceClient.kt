package com.kingston.jarvis.voice

import android.content.Context
import android.content.pm.ApplicationInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Reuses one authenticated Worker WebSocket for the lifetime of a Live session.
 * PCM frames are decoded and written to AudioTrack as each frame arrives; no full-turn
 * audio buffer is assembled. A monotonically increasing epoch rejects stale callbacks.
 */
class GeminiLiveVoiceClient(
    private val context: Context,
    private val endpoint: () -> String,
    private val token: () -> String,
    reconnectDelayOverrideMs: Long? = null,
    httpClientOverride: OkHttpClient? = null,
) : VoiceEngine {
    // Instrumentation-only speed-up; release APKs always use the production backoff schedule.
    private val testReconnectDelayOverrideMs = reconnectDelayOverrideMs?.takeIf {
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }
    private val main = Handler(Looper.getMainLooper())
    private val audioExecutor = Executors.newSingleThreadExecutor()
    private val http = httpClientOverride ?: OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private val generation = AtomicLong(0L)
    private val micPcmInputChunks = AtomicLong(0L)
    private val micPcmSentChunks = AtomicLong(0L)
    private val micPcmDroppedChunks = AtomicLong(0L)
    private val audioReplyChunks = AtomicLong(0L)
    private val lock = Any()
    @Volatile private var socket: WebSocket? = null
    @Volatile private var ready = false
    @Volatile private var closed = false
    @Volatile private var track: AudioTrack? = null
    private var pending: Turn? = null
    private var active: Turn? = null
    private var connectTimeout: Runnable? = null
    private var reconnectTask: Runnable? = null
    private val contextTurns = ArrayDeque<String>()
    @Volatile private var inputTranscriptListener: (String) -> Unit = {}
    @Volatile private var functionCallListener: (String, String, JSONObject) -> Unit = { _, _, _ -> }
    private var reconnectStartedAt = 0L
    private var socketConnectStartedAt = 0L

    private data class PendingMicMessage(val pcm: ByteArray?)
    private val pendingMicMessages = ArrayDeque<PendingMicMessage>()
    private val maxPendingMicMessages = 250

    private data class Turn(
        val epoch: Long,
        val text: String,
        val onFirstAudio: (Long) -> Unit,
        val onComplete: () -> Unit,
        val onFallback: (String) -> Unit,
        val startedAt: Long = android.os.SystemClock.elapsedRealtime(),
        var gotAudio: Boolean = false,
        var finished: Boolean = false,
        var timeout: Runnable? = null,
        var reconnectAttempts: Int = 0,
    )

    override fun prepare() {
        synchronized(lock) {
            if (closed || ready || socket != null) return
            android.util.Log.i("JarvisGeminiLive", "preconnect_started before first voice reply")
            connectLocked()
        }
    }

    override fun speak(
        text: String,
        onFirstAudio: (Long) -> Unit,
        onComplete: () -> Unit,
        onFallback: (String) -> Unit,
    ) {
        val clean = text.trim()
        if (clean.isBlank()) { onFallback("empty_reply_text"); return }
        val turn = Turn(generation.incrementAndGet(), clean, onFirstAudio, onComplete, onFallback)
        synchronized(lock) {
            if (closed) { onFallback("voice_session_closed"); return }
            active?.let { finishFallbackLocked(it, "superseded") }
            active = turn
            reconnectStartedAt = 0L
            if (ready && socket?.send(JSONObject().put("type", "text").put("text", clean).toString()) == true) {
                armTurnTimeout(turn)
            } else {
                pending = turn
                if (socket == null) connectLocked()
                else if (!ready) armConnectTimeout(turn)
            }
        }
    }

    override fun setInputTranscriptListener(listener: (String) -> Unit) { inputTranscriptListener = listener }
    override fun setFunctionCallListener(listener: (String, String, JSONObject) -> Unit) { functionCallListener = listener }
    override fun sendFunctionResponse(id: String, name: String, result: String) {
        synchronized(lock) { if (!closed && ready) socket?.send(JSONObject().put("type", "function_response").put("id", id).put("name", name).put("result", result).toString()) }
    }

    override fun startAudioInput(onFirstAudio: (Long) -> Unit, onComplete: () -> Unit, onFallback: (String) -> Unit) {
        val turn = Turn(generation.incrementAndGet(), "", onFirstAudio, onComplete, onFallback)
        LiveDiagnosticsLog.record("live_mic_start", "socket_ready=$ready")
        synchronized(lock) {
            if (closed) { onFallback("voice_session_closed"); return }
            active?.let { finishFallbackLocked(it, "superseded") }
            active = turn
            reconnectStartedAt = 0L
            if (ready) armTurnTimeout(turn)
            else if (socket == null) connectLocked()
            else armConnectTimeout(turn)
        }
    }

    override fun sendAudioPcm16k(pcm: ByteArray) {
        if (pcm.isEmpty() || pcm.size > 60_000 || pcm.size % 2 != 0) return
        val inputCount = micPcmInputChunks.incrementAndGet()
        if (inputCount == 1L || inputCount % 50L == 0L) {
            android.util.Log.i("JarvisLiveMic", "pcm_chunk count=$inputCount bytes=${pcm.size} sample_rate=16000")
            LiveDiagnosticsLog.record("pcm_chunks", "input=$inputCount bytes=${pcm.size} rate=16000")
        }
        synchronized(lock) {
            if (closed) return
            if (ready && pendingMicMessages.isEmpty() && sendMicMessageLocked(PendingMicMessage(pcm))) return
            enqueueMicMessageLocked(PendingMicMessage(pcm.copyOf()))
            flushPendingMicMessagesLocked()
        }
    }

    override fun endAudioInput() {
        synchronized(lock) {
            if (closed) return
            if (ready && pendingMicMessages.isEmpty() && sendMicMessageLocked(PendingMicMessage(null))) return
            enqueueMicMessageLocked(PendingMicMessage(null))
            flushPendingMicMessagesLocked()
        }
    }

    private fun enqueueMicMessageLocked(message: PendingMicMessage) {
        while (pendingMicMessages.size >= maxPendingMicMessages) {
            val dropped = pendingMicMessages.removeFirst()
            if (dropped.pcm != null) {
                val count = micPcmDroppedChunks.incrementAndGet()
                if (count == 1L || count % 25L == 0L) android.util.Log.w("JarvisLiveMic", "pcm_queue_overflow dropped_chunks=$count")
            }
        }
        pendingMicMessages.addLast(message)
    }

    private fun sendMicMessageLocked(message: PendingMicMessage): Boolean {
        val ws = socket ?: return false
        val payload = if (message.pcm == null) JSONObject().put("type", "audio_end").toString()
        else JSONObject().put("type", "audio_chunk").put("sample_rate_hz", 16000)
            .put("encoding", "pcm_s16le").put("data", Base64.encodeToString(message.pcm, Base64.NO_WRAP)).toString()
        val sent = ws.send(payload)
        if (sent && message.pcm != null) {
            val count = micPcmSentChunks.incrementAndGet()
            if (count == 1L || count % 50L == 0L) {
                android.util.Log.i("JarvisLiveMic", "pcm_chunk_sent count=$count bytes=${message.pcm.size}")
                LiveDiagnosticsLog.record("pcm_sent", "count=$count bytes=${message.pcm.size}")
            }
        }
        return sent
    }

    private fun flushPendingMicMessagesLocked() {
        if (!ready || pendingMicMessages.isEmpty()) return
        var flushed = 0
        while (pendingMicMessages.isNotEmpty()) {
            val message = pendingMicMessages.removeFirst()
            if (!sendMicMessageLocked(message)) {
                pendingMicMessages.addFirst(message)
                break
            }
            flushed++
        }
        if (flushed > 0) android.util.Log.i("JarvisLiveMic", "pcm_queue_flushed messages=$flushed remaining=${pendingMicMessages.size}")
    }

    private fun workerWebSocketUrl(): String {
        val base = endpoint().trimEnd('/')
        val scheme = when {
            base.startsWith("https://", true) -> "wss://" + base.substring(8)
            base.startsWith("http://", true) -> "ws://" + base.substring(7)
            else -> throw IllegalArgumentException("Invalid Worker endpoint")
        }
        return "$scheme/v1/voice/gemini/live"
    }

    private fun connectLocked() {
        if (closed || socket != null) return
        val auth = token()
        if (auth.isBlank()) {
            active?.let { finishFallbackLocked(it, "auth_required") }
            return
        }
        val request = try {
            Request.Builder().url(workerWebSocketUrl()).header("Authorization", "Bearer $auth").build()
        } catch (error: Exception) {
            active?.let { finishFallbackLocked(it, "invalid_worker_endpoint") }
            return
        }
        socketConnectStartedAt = android.os.SystemClock.elapsedRealtime()
        val ws = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                synchronized(lock) {
                    if (closed || socket !== webSocket) { webSocket.close(1000, "stale session"); return }
                    // Worker sends its ready frame only after the upstream Gemini setupComplete.
                    // Do not race the initial text turn against the Worker↔Gemini handshake.
                    ready = false
                    active?.let(::armConnectTimeout)
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (socket !== webSocket) return
                val message = runCatching { JSONObject(text) }.getOrNull() ?: return
                when (message.optString("type")) {
                    "input_transcription" -> message.optString("text").takeIf { it.isNotBlank() }?.let { inputTranscriptListener(it) }
                    "function_call" -> functionCallListener(message.optString("id"), message.optString("name"), runCatching { message.optJSONObject("args") ?: JSONObject() }.getOrDefault(JSONObject()))
                    "ready" -> synchronized(lock) {
                        if (closed || socket !== webSocket) return@synchronized
                        ready = true
                        flushPendingMicMessagesLocked()
                        active?.takeIf { pending !== it }?.let(::armTurnTimeout)
                        val readyMs=(android.os.SystemClock.elapsedRealtime()-socketConnectStartedAt).coerceAtLeast(0L)
                        android.util.Log.i("JarvisGeminiLive", "worker_socket_ready handshake_ms=$readyMs")
                        LiveDiagnosticsLog.record("socket_ready", "handshake_ms=$readyMs")
                        connectTimeout?.let(main::removeCallbacks); connectTimeout = null
                        val turn = pending
                        pending = null
                        if (turn != null && active === turn) {
                            if (turn.reconnectAttempts > 0 && turn.text.isNotBlank()) {
                                contextTurns.takeLast(12).forEach { prior ->
                                    webSocket.send(JSONObject().put("type", "context").put("text", prior).toString())
                                }
                                android.util.Log.i("JarvisGeminiLive", "reconnected context_turns=${contextTurns.size} reconnect_ms=${android.os.SystemClock.elapsedRealtime()-reconnectStartedAt} attempts=${turn.reconnectAttempts}")
                            }
                            if (turn.text.isBlank()) armTurnTimeout(turn)
                            else if (webSocket.send(JSONObject().put("type", "text").put("text", turn.text).toString())) armTurnTimeout(turn)
                            else scheduleReconnectLocked(turn, "send_failed")
                        }
                    }
                    "audio_chunk" -> {
                        if (message.optInt("sample_rate_hz", 24000) != 24000 ||
                            message.optInt("channels", 1) != 1 ||
                            message.optString("encoding", "pcm_s16le") != "pcm_s16le") {
                            failActive("unsupported_audio_format"); return
                        }
                        val pcm = runCatching { Base64.decode(message.optString("data"), Base64.DEFAULT) }.getOrNull()
                        if (pcm == null || pcm.size == 0) { failActive("empty_audio_chunk"); return }
                        if (pcm.size % 2 != 0) { failActive("invalid_pcm_chunk"); return }
                        android.util.Log.i("JarvisGeminiAudio", "audio_chunk_received bytes=${pcm.size} sample_rate=24000 turn=${generation.get()}")
                        val receivedAudioChunks=audioReplyChunks.incrementAndGet()
                        if (receivedAudioChunks == 1L || receivedAudioChunks % 50L == 0L) {
                            LiveDiagnosticsLog.record("audio_chunks", "received=$receivedAudioChunks bytes=${pcm.size} rate=24000")
                        }
                        writeChunk(pcm)
                    }
                    "turn_complete" -> completeAfterQueuedAudio()
                    "fallback", "error" -> {
                        val reason=message.optString("reason", message.optString("code", "gemini_error"))
                        val stage=message.optString("stage", "live_proxy")
                        LiveDiagnosticsLog.record("worker_error", "stage=$stage reason=$reason")
                        retryActive("$stage:$reason")
                    }
                    "connection_go_away" -> android.util.Log.w("JarvisGeminiLive", "Worker upstream requested session resumption; keeping client Live")
                    "session_resumed" -> android.util.Log.i("JarvisGeminiLive", "Worker resumed Gemini Live session")
                    "interrupted" -> android.util.Log.w("JarvisGeminiLive", "Gemini Live reported an interrupted turn")
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                synchronized(lock) {
                    if (socket !== webSocket) return
                    socket = null; ready = false
                    val httpCode=response?.code
                    val body=runCatching { response?.peekBody(2048L)?.string().orEmpty() }.getOrDefault("")
                    val stage=response?.header("x-jarvis-error-stage") ?: runCatching { JSONObject(body).optString("stage") }.getOrDefault("")
                    val reason=response?.header("x-jarvis-error-reason") ?: runCatching { JSONObject(body).optString("reason") }.getOrDefault("")
                    android.util.Log.w("JarvisGeminiLive", "websocket_failure http=${httpCode ?: "none"} stage=$stage reason=$reason error=${t.javaClass.simpleName}")
                    if(httpCode==503 || stage.isNotBlank() || reason.isNotBlank()) LiveDiagnosticsLog.record("http_503", "stage=${stage.ifBlank{"unknown"}} reason=${reason.ifBlank{"unknown"}} code=${httpCode ?: 0}")
                    active?.let { scheduleReconnectLocked(it, if(httpCode==503) "http_503:${stage.ifBlank{"unknown"}}:${reason.ifBlank{"unknown"}}" else "websocket_failure") }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                synchronized(lock) {
                    // Complete the peer-initiated close handshake. OkHttp does not invoke
                    // onClosed until this side replies; without the echo, reconnect never starts.
                    if (socket !== webSocket || closed || active == null) return
                    android.util.Log.w("JarvisGeminiLive", "websocket_closing code=$code reason=${reason.take(100)}")
                    webSocket.close(code, reason)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                synchronized(lock) {
                    if (socket !== webSocket) return
                    socket = null; ready = false
                    android.util.Log.w("JarvisGeminiLive", "websocket_closed code=$code reason=${reason.take(100)}")
                    active?.let { scheduleReconnectLocked(it, "websocket_closed_$code") }
                }
            }
        })
        socket = ws
        active?.let(::armConnectTimeout)
    }

    private fun retryActive(reason: String) {
        synchronized(lock) { active?.let { scheduleReconnectLocked(it, reason) } }
    }

    /** Preserve the in-flight turn and recent user context while the Worker/Gemini socket recovers. */
    private fun scheduleReconnectLocked(turn: Turn, reason: String) {
        if (closed || active !== turn || turn.finished || reconnectTask != null) return
        if (reconnectStartedAt == 0L) reconnectStartedAt = android.os.SystemClock.elapsedRealtime()
        turn.reconnectAttempts += 1
        pending = turn
        ready = false
        socket?.let { runCatching { it.close(1011, "automatic reconnect") } }
        socket = null
        val exponentialStep = 1L shl (turn.reconnectAttempts - 1).coerceAtMost(4)
        val delayMs = testReconnectDelayOverrideMs?.coerceIn(0L, 30_000L) ?: minOf(500L * exponentialStep, 5_000L)
        android.util.Log.w("JarvisGeminiLive", "reconnect_scheduled attempt=${turn.reconnectAttempts} delay_ms=$delayMs reason=$reason until=STOP")
        val task = Runnable {
            synchronized(lock) {
                reconnectTask = null
                if (!closed && active === turn && !turn.finished) connectLocked()
            }
        }
        reconnectTask = task
        main.postDelayed(task, delayMs)
    }

    private fun armConnectTimeout(turn: Turn) {
        connectTimeout?.let(main::removeCallbacks)
        val timeout = Runnable {
            synchronized(lock) {
                if (active === turn && !ready) scheduleReconnectLocked(turn, "connect_timeout")
            }
        }
        connectTimeout = timeout
        main.postDelayed(timeout, 10_000L)
    }

    private fun armTurnTimeout(turn: Turn) {
        turn.timeout?.let(main::removeCallbacks)
        val timeout = Runnable {
            synchronized(lock) {
                if (active === turn && !turn.finished) {
                    val reason=if (turn.gotAudio) "reply_timeout" else "audio_timeout"
                    if(reason=="audio_timeout") LiveDiagnosticsLog.record("audio_timeout", "turn_epoch=${turn.epoch}")
                    scheduleReconnectLocked(turn, reason)
                }
            }
        }
        turn.timeout = timeout
        main.postDelayed(timeout, 30_000L)
    }

    private fun writeChunk(pcm: ByteArray) {
        val turn = synchronized(lock) { active?.takeIf { !it.finished } } ?: return
        audioExecutor.execute {
            if (!isCurrent(turn)) return@execute
            try {
                val output = ensureTrack()
                var offset = 0
                while (offset < pcm.size && isCurrent(turn)) {
                    val written = output.write(pcm, offset, pcm.size - offset, AudioTrack.WRITE_BLOCKING)
                    if (written <= 0) {
                        android.util.Log.e("JarvisGeminiAudio", "AudioTrack write failed=$written state=${output.state} playState=${output.playState}")
                        throw IllegalStateException("AudioTrack write failed: $written")
                    }
                    offset += written
                }
                if (offset == pcm.size && isCurrent(turn)) {
                    android.util.Log.i("JarvisGeminiAudio", "audio_chunk_written bytes=$offset state=${output.state} playState=${output.playState} configured_volume=${AudioTrack.getMaxVolume()}")
                    val first = synchronized(lock) {
                        if (active !== turn || turn.finished || turn.gotAudio) false
                        else { turn.gotAudio = true; true }
                    }
                    synchronized(lock) { if (active === turn && !turn.finished) { turn.gotAudio = true; armTurnTimeout(turn) } }
                    if (first) main.post { if (isCurrent(turn)) turn.onFirstAudio(android.os.SystemClock.elapsedRealtime() - turn.startedAt) }
                }
            } catch (failure: Exception) {
                android.util.Log.e("JarvisGeminiAudio", "Gemini PCM AudioTrack playback failed", failure)
                main.post { failActive("audio_track_error") }
            }
        }
    }

    @Synchronized
    private fun ensureTrack(): AudioTrack {
        track?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }?.let { return it }
        val minimum = AudioTrack.getMinBufferSize(24_000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(minimum > 0) { "24 kHz AudioTrack unavailable" }
        return AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(24_000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(maxOf(minimum, 4_800))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build().also {
                check(it.state == AudioTrack.STATE_INITIALIZED) { "Gemini AudioTrack initialization failed (state=${it.state}, minBuffer=$minimum)" }
                it.setVolume(AudioTrack.getMaxVolume())
                it.play()
                track = it
                val audioManager=context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                android.util.Log.i("JarvisGeminiAudio", "AudioTrack started state=${it.state} playState=${it.playState} sampleRate=24000 buffer=${maxOf(minimum, 4_800)} trackVolume=${AudioTrack.getMaxVolume()} mediaVolume=${audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)}/${audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)} mode=${audioManager.mode} outputs=${audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).joinToString { device -> "${device.type}:${device.productName}" }}")
            }
    }

    private fun completeAfterQueuedAudio() {
        val turn = synchronized(lock) { active?.takeIf { !it.finished } } ?: return
        audioExecutor.execute {
            if (!isCurrent(turn)) return@execute
            val gotAudio = synchronized(lock) { turn.gotAudio }
            if (!gotAudio) main.post { failActive("empty_audio") }
            else main.post {
                synchronized(lock) {
                    if (active !== turn || turn.finished) return@post
                    turn.finished = true
                    turn.timeout?.let(main::removeCallbacks)
                    active = null
                    if (turn.text.isNotBlank()) contextTurns.addLast(turn.text)
                    while (contextTurns.size > 12) contextTurns.removeFirst()
                    reconnectStartedAt = 0L
                    releaseTrack()
                }
                turn.onComplete()
            }
        }
    }

    private fun failActive(reason: String) {
        synchronized(lock) { active?.let { finishFallbackLocked(it, reason) } }
    }

    private fun finishFallbackLocked(turn: Turn, reason: String) {
        if (active !== turn || turn.finished) return
        turn.finished = true
        turn.timeout?.let(main::removeCallbacks)
        connectTimeout?.let(main::removeCallbacks); connectTimeout = null
        reconnectTask?.let(main::removeCallbacks); reconnectTask = null
        pending = null
        active = null
        ready = false
        socket?.close(1011, "Gemini fallback")
        socket = null
        audioExecutor.execute {
            releaseTrack()
            if (reason == "superseded") {
                android.util.Log.i("JarvisGeminiLive", "previous turn superseded by a newer reply; no user-visible error")
            } else {
                main.post { turn.onFallback(reason) }
            }
        }
    }

    private fun isCurrent(turn: Turn): Boolean =
        synchronized(lock) { !closed && active === turn && !turn.finished && generation.get() == turn.epoch }

    @Synchronized
    private fun releaseTrack() {
        track?.let { runCatching { it.pause() }; runCatching { it.flush() }; runCatching { it.stop() }; runCatching { it.release() } }
        track = null
    }

    /** Cancels the current provider turn (for barge-in/watchdog) without delivering fallback. */
    override fun cancelTurn() {
        synchronized(lock) {
            if (closed) return
            generation.incrementAndGet()
            active?.let { it.finished = true; it.timeout?.let(main::removeCallbacks) }
            active = null; pending = null; ready = false
            pendingMicMessages.clear()
            socket?.close(1000, "turn cancelled"); socket = null
            connectTimeout?.let(main::removeCallbacks); connectTimeout = null
        }
        audioExecutor.execute { releaseTrack() }
    }

    /** Ends the current Live session but leaves this client reusable for a later START. */
    override fun stopSession() {
        synchronized(lock) {
            if (closed) return
            generation.incrementAndGet()
            connectTimeout?.let(main::removeCallbacks); connectTimeout = null
            reconnectTask?.let(main::removeCallbacks); reconnectTask = null
            active?.let { it.finished = true; it.timeout?.let(main::removeCallbacks) }
            active = null; pending = null; ready = false
            pendingMicMessages.clear()
            socket?.close(1000, "Live session ended"); socket = null
        }
        audioExecutor.execute { releaseTrack() }
    }

    /** Final disposal when the owning UI is destroyed. */
    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            generation.incrementAndGet()
            connectTimeout?.let(main::removeCallbacks); connectTimeout = null
            reconnectTask?.let(main::removeCallbacks); reconnectTask = null
            active?.let { it.finished = true; it.timeout?.let(main::removeCallbacks) }
            active = null; pending = null; ready = false
            contextTurns.clear()
            pendingMicMessages.clear()
            socket?.close(1000, "voice client disposed"); socket = null
        }
        audioExecutor.execute { releaseTrack() }
        audioExecutor.shutdown()
        http.dispatcher.executorService.shutdown()
        http.connectionPool.evictAll()
    }
}
