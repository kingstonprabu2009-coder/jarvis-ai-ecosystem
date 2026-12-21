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
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.net.URLEncoder

internal const val LIVE_BARGE_IN_DISCARD_FAILSAFE_MS = 1_500L

/** Runs potentially blocking OkHttp disposal away from the Android main looper. */
internal fun dispatchGeminiCloseCleanup(cleanup: () -> Unit): Thread =
    Thread(cleanup, "JarvisGeminiLiveClose").apply { start() }

internal object AudioPlaybackDrainPolicy {
    fun hasDrained(targetFrames: Long, playbackHeadPosition: Int): Boolean =
        (playbackHeadPosition.toLong() and 0xFFFF_FFFFL) >= targetFrames
}

/**
 * Worker mints a short-lived Gemini token; phone audio then streams directly to Gemini.
 * PCM frames are written to AudioTrack as they arrive; no full-turn audio buffer is assembled.
 * A monotonically increasing epoch rejects stale callbacks and preserves warm-session barge-in.
 */
class GeminiLiveVoiceClient(
    private val context: Context,
    private val endpoint: () -> String,
    private val token: () -> String,
    reconnectDelayOverrideMs: Long? = null,
    httpClientOverride: OkHttpClient? = null,
    private val directWebSocketUrlOverride: ((String) -> String)? = null,
    private val onAuthenticationExpired: () -> Unit = {},
) : VoiceEngine {
    // Instrumentation-only speed-up; release APKs always use the production backoff schedule.
    private val testReconnectDelayOverrideMs = reconnectDelayOverrideMs?.takeIf {
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }
    private val main = Handler(Looper.getMainLooper())
    private val audioExecutor = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue())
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
    private var setupTimeout: Runnable? = null
    private var reconnectTask: Runnable? = null
    private val contextTurns = ArrayDeque<LiveContextTurn>()
    @Volatile private var inputTranscriptListener: (String) -> Unit = {}
    @Volatile private var connectionStatusListener: (String) -> Unit = {}
    @Volatile private var functionCallListener: (String, String, JSONObject) -> Unit = { _, _, _ -> }
    private var reconnectStartedAt = 0L
    private var socketConnectStartedAt = 0L
    private var tokenCall: Call? = null
    private var tokenRequestInFlight = false
    // Manual Gemini VAD brackets every PCM turn; automatic VAD failed the PCM preflight.
    private var pendingActivityStart = false
    private var latestSessionHandle: String? = null
    @Volatile private var discardAudioUntilInterrupted = false
    private var discardAudioFailsafe: Runnable? = null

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
        var audioFramesWritten: Long = 0L,
        var completionQueued: Boolean = false,
        var finished: Boolean = false,
        var timeout: Runnable? = null,
        var reconnectAttempts: Int = 0,
        var speechEndAt: Long? = null,
        var micEndedAt: Long? = null,
        var firstAudioReceivedAt: Long? = null,
        var lastAudioChunkReceivedAt: Long? = null,
        var inputTranscript: String = "",
    )

    override fun prepare() {
        synchronized(lock) {
            if (closed || ready || socket != null) return
            android.util.Log.i("JarvisGeminiLive", "preconnect_started before first voice reply")
            publishConnectionStatus("Gemini Live connecting · requesting secure session")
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
            val supersedingTurn = active?.let { !it.finished } == true
            // A turn still held in `pending` has not reached Gemini yet. There is no
            // server generation to interrupt, so do not wait forever for an interrupted event.
            val interruptingTurn = active?.let { !it.finished && pending !== it } == true
            active?.let { it.finished = true; it.timeout?.let(main::removeCallbacks) }
            discardAudioUntilInterrupted = interruptingTurn
            armDiscardAudioFailsafeLocked()
            if (supersedingTurn) clearQueuedAudioWrites("text_turn_superseded")
            active = turn
            pending = null
            reconnectStartedAt = 0L
            audioExecutor.execute { releaseTrack() }
            if (ready && socket?.send(geminiTextTurn(clean, "user")) == true) armTurnTimeout(turn)
            else {
                pending = turn
                if (socket == null) connectLocked() else if (!ready) armConnectTimeout(turn)
            }
        }
    }

    override fun setInputTranscriptListener(listener: (String) -> Unit) { inputTranscriptListener = listener }
    override fun setConnectionStatusListener(listener: (String) -> Unit) {
        connectionStatusListener = listener
        val status = synchronized(lock) {
            when {
                closed -> "Gemini Live stopped"
                ready -> "Gemini Live connected · authenticated"
                tokenRequestInFlight || socket != null -> "Gemini Live connecting · authentication pending"
                else -> "Gemini Live not connected"
            }
        }
        runCatching { listener(status) }
    }

    private fun publishConnectionStatus(status: String) {
        runCatching { connectionStatusListener(status) }
    }

    override fun setFunctionCallListener(listener: (String, String, JSONObject) -> Unit) { functionCallListener = listener }
    override fun sendFunctionResponse(id: String, name: String, result: String) {
        synchronized(lock) {
            if (!closed && ready) socket?.send(JSONObject().put("toolResponse", JSONObject().put("functionResponses", org.json.JSONArray().put(JSONObject().put("id", id).put("name", name).put("response", JSONObject().put("result", result))))).toString())
        }
    }

    override fun startAudioInput(onFirstAudio: (Long) -> Unit, onComplete: () -> Unit, onFallback: (String) -> Unit) {
        val turn = Turn(generation.incrementAndGet(), "", onFirstAudio, onComplete, onFallback)
        LiveDiagnosticsLog.record("live_mic_start", "socket_ready=$ready")
        synchronized(lock) {
            if (closed) { onFallback("voice_session_closed"); return }
            val supersedingTurn = active?.let { !it.finished } == true
            // A pending mic turn has not been sent to Gemini; only an already-dispatched
            // turn can produce late audio that needs the server interruption gate.
            val interruptingTurn = active?.let { !it.finished && pending !== it } == true
            active?.let { it.finished = true; it.timeout?.let(main::removeCallbacks) }
            discardAudioUntilInterrupted = interruptingTurn
            armDiscardAudioFailsafeLocked()
            if (supersedingTurn) clearQueuedAudioWrites("mic_barge_in")
            pending = null
            active = turn
            reconnectStartedAt = 0L
            audioExecutor.execute { releaseTrack() }
            if (ready) {
                if (socket?.send(JSONObject().put("realtimeInput", JSONObject().put("activityStart", JSONObject())).toString()) == true) {
                    pendingActivityStart = false
                    LiveDiagnosticsLog.record("activity_start_sent", "vad=manual transport=direct_gemini")
                } else {
                    pendingActivityStart = true
                    pending = turn
                    scheduleReconnectLocked(turn, "activity_start_send_failed")
                    return
                }
                armTurnTimeout(turn)
            } else {
                pendingActivityStart = true
                if (socket == null) connectLocked() else {
                    pending = turn
                    armConnectTimeout(turn)
                }
            }
        }
    }

    private fun armDiscardAudioFailsafeLocked() {
        discardAudioFailsafe?.let(main::removeCallbacks)
        discardAudioFailsafe = null
        if (!discardAudioUntilInterrupted) return
        val startedAt = android.os.SystemClock.elapsedRealtime()
        lateinit var task: Runnable
        task = Runnable {
            synchronized(lock) {
                if (discardAudioFailsafe !== task || !discardAudioUntilInterrupted) return@Runnable
                discardAudioUntilInterrupted = false
                discardAudioFailsafe = null
                LiveDiagnosticsLog.record("barge_in_discard_failsafe", "released_after_ms=${android.os.SystemClock.elapsedRealtime()-startedAt}")
            }
        }
        discardAudioFailsafe = task
        main.postDelayed(task, LIVE_BARGE_IN_DISCARD_FAILSAFE_MS)
    }

    private fun releaseDiscardAudioGateLocked(reason: String) {
        discardAudioFailsafe?.let(main::removeCallbacks)
        discardAudioFailsafe = null
        if (discardAudioUntilInterrupted) LiveDiagnosticsLog.record("barge_in_discard_gate_released", "reason=$reason")
        discardAudioUntilInterrupted = false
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

    override fun endAudioInput(speechEndAtMs: Long?) {
        synchronized(lock) {
            if (closed) return
            active?.let { turn ->
                if (turn.micEndedAt == null) {
                    turn.speechEndAt = speechEndAtMs
                    turn.micEndedAt = android.os.SystemClock.elapsedRealtime()
                    val vadWait = speechEndAtMs?.let { turn.micEndedAt!!-it }
                    LiveDiagnosticsLog.record("mic_end", "speech_end_to_mic_end_ms=${vadWait ?: -1} transport=direct_gemini")
                }
            }
            // Close the manually-signalled speech activity that began at mic-down.
            val endMessage = PendingMicMessage(null)
            if (ready && pendingMicMessages.isEmpty() && sendMicMessageLocked(endMessage)) return
            enqueueMicMessageLocked(endMessage)
            if (ready) flushPendingMicMessagesLocked() else if (socket == null) connectLocked()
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
        val payload = if (message.pcm == null) JSONObject().put("realtimeInput", JSONObject().put("activityEnd", JSONObject())).toString() else
            JSONObject().put("realtimeInput", JSONObject().put("audio", JSONObject()
                .put("mimeType", "audio/pcm;rate=16000")
                .put("data", Base64.encodeToString(message.pcm, Base64.NO_WRAP)))).toString()
        val sent = ws.send(payload)
        if (sent && message.pcm == null) LiveDiagnosticsLog.record("activity_end_sent", "vad=manual transport=direct_gemini")
        else if (sent && message.pcm != null) {
            val count = micPcmSentChunks.incrementAndGet()
            if (count == 1L || count % 50L == 0L) {
                android.util.Log.i("JarvisLiveMic", "direct_pcm_sent count=$count bytes=${message.pcm.size}")
                LiveDiagnosticsLog.record("pcm_sent", "count=$count bytes=${message.pcm.size} vad=manual")
            }
        }
        return sent
    }

    private fun flushPendingMicMessagesLocked() {
        if (!ready || (pendingMicMessages.isEmpty() && !pendingActivityStart)) return
        if (pendingActivityStart) {
            if (socket?.send(JSONObject().put("realtimeInput", JSONObject().put("activityStart", JSONObject())).toString()) != true) return
            pendingActivityStart = false
            LiveDiagnosticsLog.record("activity_start_sent", "vad=manual transport=direct_gemini buffered=true")
        }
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

    private fun workerTokenUrl(): String = endpoint().trimEnd('/') + "/v1/voice/gemini/token"

    private fun directGeminiWebSocketUrl(ephemeralToken: String): String {
        val encoded = URLEncoder.encode(ephemeralToken, "UTF-8")
        return directWebSocketUrlOverride?.invoke(ephemeralToken)
            ?: "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContentConstrained?access_token=$encoded"
    }

    private fun geminiTextTurn(text: String, role: String): String = JSONObject()
        .put("clientContent", JSONObject().put("turns", org.json.JSONArray().put(
            JSONObject().put("role", role).put("parts", org.json.JSONArray().put(JSONObject().put("text", text)))
        )).put("turnComplete", role == "user")).toString()

    private fun connectLocked() {
        if (closed || socket != null || tokenRequestInFlight) return
        val auth = token()
        if (auth.isBlank()) {
            publishConnectionStatus("Gemini Live needs sign-in · no account session")
            active?.let { finishFallbackLocked(it, "auth_required") }
            return
        }
        val request = try {
            Request.Builder().url(workerTokenUrl()).header("Authorization", "Bearer $auth")
                .post(JSONObject().put("session_resumption_handle", latestSessionHandle ?: "")
                    .toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        } catch (error: Exception) {
            active?.let { finishFallbackLocked(it, "invalid_worker_endpoint") }
            return
        }
        tokenRequestInFlight = true
        publishConnectionStatus("Gemini Live connecting · requesting temporary token")
        val tokenStartedAt = android.os.SystemClock.elapsedRealtime()
        val call = http.newCall(request)
        call.timeout().timeout(12, TimeUnit.SECONDS)
        tokenCall = call
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, error: java.io.IOException) {
                synchronized(lock) {
                    if (tokenCall !== call) return
                    tokenCall = null
                    tokenRequestInFlight = false
                    LiveDiagnosticsLog.record("token_mint_failed", "error=${error.javaClass.simpleName}")
                    publishConnectionStatus("Gemini Live token request failed · reconnecting")
                    active?.let { scheduleReconnectLocked(it, "token_mint_network_error") }
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val payload = response.use { it.body?.string().orEmpty() }
                val data = runCatching { JSONObject(payload) }.getOrNull()
                val ephemeral = data?.optString("token").orEmpty()
                val setup = data?.optJSONObject("setup")
                synchronized(lock) {
                    if (tokenCall !== call || closed) return
                    tokenCall = null
                    tokenRequestInFlight = false
                    if (!response.isSuccessful || ephemeral.isBlank() || setup == null) {
                        val stage = data?.optString("stage", "token_mint") ?: "token_mint"
                        val reason = data?.optString("reason", "token_response_invalid") ?: "token_response_invalid"
                        val serverMessage = data?.optString("error").orEmpty()
                        val sessionExpired = response.code == 401 ||
                            reason.equals("auth_required", true) ||
                            reason.equals("session_expired", true) ||
                            serverMessage.contains("login required", true) ||
                            serverMessage.contains("session expired", true)
                        LiveDiagnosticsLog.record(
                            if (sessionExpired) "gemini_auth_expired" else "token_mint_failed",
                            "http=${response.code} stage=$stage reason=$reason"
                        )
                        if (sessionExpired) {
                            publishConnectionStatus("Gemini Live sign-in expired · sign in again")
                            onAuthenticationExpired()
                            active?.let { finishFallbackLocked(it, "auth_required") }
                        } else {
                            publishConnectionStatus("Gemini Live authentication failed · $stage/$reason")
                            active?.let { scheduleReconnectLocked(it, "token_mint:$reason") }
                        }
                        return
                    }
                    val setupPayload = JSONObject(setup.toString())
                    latestSessionHandle?.takeIf { it.isNotBlank() }?.let { handle ->
                        setupPayload.optJSONObject("setup")?.put("sessionResumption", JSONObject().put("handle", handle))
                    }
                    socketConnectStartedAt = android.os.SystemClock.elapsedRealtime()
                    LiveDiagnosticsLog.record("token_mint", "duration_ms=${socketConnectStartedAt-tokenStartedAt} transport=direct_gemini")
                    val wsRequest = try { Request.Builder().url(directGeminiWebSocketUrl(ephemeral)).build() }
                    catch (error: Exception) {
                        active?.let { finishFallbackLocked(it, "invalid_gemini_websocket_url") }
                        return
                    }
                    val ws = http.newWebSocket(wsRequest, object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            synchronized(lock) {
                                if (closed || socket !== webSocket) { webSocket.close(1000, "stale session"); return }
                                ready = false
                                if (!webSocket.send(setupPayload.toString())) {
                                    active?.let { scheduleReconnectLocked(it, "gemini_setup_send_failed") }
                                    return
                                }
                                armSetupTimeout(webSocket)
                                active?.let(::armConnectTimeout)
                                LiveDiagnosticsLog.record("direct_ws_open", "connect_ms=${android.os.SystemClock.elapsedRealtime()-socketConnectStartedAt}")
                                publishConnectionStatus("Gemini Live socket open · authenticating setup")
                            }
                        }

                        override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
                            onMessage(webSocket, bytes.utf8())
                        }

                        override fun onMessage(webSocket: WebSocket, text: String) {
                            if (socket !== webSocket) return
                            val message = runCatching { JSONObject(text) }.getOrNull()
                            if (message == null) {
                                LiveDiagnosticsLog.record("gemini_frame_parse_failed", "frame_chars=${text.length.coerceAtMost(10000)}")
                                return
                            }
                            val protocolError = message.optJSONObject("error") ?: message.optJSONObject("serverError")
                            if (protocolError != null || message.has("error") || message.has("serverError")) {
                                setupTimeout?.let(main::removeCallbacks); setupTimeout = null
                                val errorObject = protocolError ?: JSONObject()
                                val status = errorObject.optString("status").ifBlank { errorObject.optString("code") }.ifBlank { "server_error" }
                                val detail = errorObject.optString("message").ifBlank { errorObject.optString("status") }.take(120)
                                val setupRejected = synchronized(lock) { !ready }
                                LiveDiagnosticsLog.record(if (setupRejected) "gemini_setup_rejected" else "gemini_server_error", "status=$status detail=$detail")
                                publishConnectionStatus("Gemini Live ${if (setupRejected) "setup rejected" else "server error"} · $status")
                                synchronized(lock) {
                                    if (socket === webSocket) {
                                        val turn = active
                                        if (turn != null) scheduleReconnectLocked(turn, "gemini_$status")
                                        else { ready = false; socket = null; webSocket.close(1011, "Gemini setup rejected") }
                                    }
                                }
                                return
                            }
                            if (message.has("setupComplete")) {
                                synchronized(lock) {
                                    if (closed || socket !== webSocket) return
                                    setupTimeout?.let(main::removeCallbacks); setupTimeout = null
                                    ready = true
                                    val reconnectingTurn = pending
                                    if (reconnectingTurn != null && active === reconnectingTurn &&
                                        reconnectingTurn.reconnectAttempts > 0 && latestSessionHandle.isNullOrBlank()) {
                                        LiveTranscriptContext.recentTurns(contextTurns.toList()).forEach { prior ->
                                            webSocket.send(geminiTextTurn(prior.text, prior.role))
                                        }
                                        LiveDiagnosticsLog.record("voice_context_replayed", "turns=${contextTurns.size.coerceAtMost(12)} mic_turn=${reconnectingTurn.text.isBlank()}")
                                    }
                                    // Replay prior context before flushing buffered mic PCM for the active audio turn.
                                    flushPendingMicMessagesLocked()
                                    active?.takeIf { pending !== it }?.let(::armTurnTimeout)
                                    val setupMs = android.os.SystemClock.elapsedRealtime()-socketConnectStartedAt
                                    android.util.Log.i("JarvisGeminiLive", "direct_gemini_ready setup_ms=$setupMs")
                                    LiveDiagnosticsLog.record("socket_ready", "setup_ms=$setupMs transport=direct_gemini")
                                    publishConnectionStatus("Gemini Live connected · authenticated")
                                    connectTimeout?.let(main::removeCallbacks); connectTimeout = null
                                    val turn = pending
                                    pending = null
                                    if (turn != null && active === turn) {
                                        if (turn.text.isBlank()) armTurnTimeout(turn)
                                        else if (webSocket.send(geminiTextTurn(turn.text, "user"))) armTurnTimeout(turn)
                                        else scheduleReconnectLocked(turn, "send_failed")
                                    }
                                }
                                return
                            }
                            val serverContent = message.optJSONObject("serverContent")
                            val serverInterrupted = serverContent?.optBoolean("interrupted", false) == true
                            if (serverInterrupted) {
                                synchronized(lock) { releaseDiscardAudioGateLocked("gemini_interrupted") }
                                LiveDiagnosticsLog.record("gemini_interrupted", "manual_vad=true old_audio_discarded=true")
                            }
                            serverContent?.optJSONObject("inputTranscription")?.optString("text")
                                ?.takeIf { it.isNotBlank() }?.let { transcript ->
                                    synchronized(lock) {
                                        active?.takeIf { !it.finished }?.let { turn ->
                                            turn.inputTranscript = LiveTranscriptContext.merge(turn.inputTranscript, transcript)
                                        }
                                    }
                                    LiveDiagnosticsLog.record("gemini_input_transcribed", "characters=${transcript.length} transcript_context_updated=true")
                                    inputTranscriptListener(transcript)
                                }
                            val toolCalls = message.optJSONObject("toolCall")?.optJSONArray("functionCalls")
                            if (toolCalls != null) for (index in 0 until toolCalls.length()) {
                                val call = toolCalls.optJSONObject(index) ?: continue
                                functionCallListener(call.optString("id"), call.optString("name"), call.optJSONObject("args") ?: JSONObject())
                            }
                            val parts = serverContent?.optJSONObject("modelTurn")?.optJSONArray("parts")
                            if (parts != null) for (index in 0 until parts.length()) {
                                val part = parts.optJSONObject(index) ?: continue
                                val call = part.optJSONObject("functionCall")
                                if (call != null) functionCallListener(call.optString("id"), call.optString("name"), call.optJSONObject("args") ?: JSONObject())
                                val audio = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data")
                                val encoded = audio?.optString("data").orEmpty()
                                if (encoded.isNotBlank()) {
                                    if (discardAudioUntilInterrupted) {
                                        LiveDiagnosticsLog.record("barge_in_audio_discard", "reason=awaiting_gemini_interrupted")
                                        continue
                                    }
                                    val pcm = runCatching { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull()
                                    if (pcm == null || pcm.isEmpty() || pcm.size % 2 != 0) { failActive("invalid_gemini_audio_chunk"); continue }
                                    val turn = synchronized(lock) { active?.takeIf { !it.finished } }
                                    if (turn != null) {
                                        val receivedAt = android.os.SystemClock.elapsedRealtime()
                                        if (turn.firstAudioReceivedAt == null) {
                                            turn.firstAudioReceivedAt = receivedAt
                                            val sinceEnd = turn.micEndedAt?.let { receivedAt-it }
                                            LiveDiagnosticsLog.record("first_audio_received", "mic_end_to_received_ms=${sinceEnd ?: -1} bytes=${pcm.size}")
                                        }
                                        turn.lastAudioChunkReceivedAt?.let { previous ->
                                            val gap = receivedAt-previous
                                            if (gap > 120L) LiveDiagnosticsLog.record("audio_stream_gap", "between_chunks_ms=$gap")
                                        }
                                        turn.lastAudioChunkReceivedAt = receivedAt
                                    }
                                    audioReplyChunks.incrementAndGet()
                                    writeChunk(pcm)
                                }
                            }
                            val resumption = message.optJSONObject("sessionResumptionUpdate")
                            resumption?.optString("newHandle")?.takeIf { it.isNotBlank() }?.let { latestSessionHandle = it }
                            if (message.has("goAway")) {
                                LiveDiagnosticsLog.record("gemini_go_away", "reconnect_required=true")
                                synchronized(lock) { active?.let { scheduleReconnectLocked(it, "gemini_go_away") } }
                            }
                            if (serverContent?.optBoolean("turnComplete", false) == true) {
                                val staleTurnComplete = serverInterrupted || synchronized(lock) {
                                    if (discardAudioUntilInterrupted) {
                                        releaseDiscardAudioGateLocked("stale_turn_complete")
                                        true
                                    } else false
                                }
                                if (staleTurnComplete) LiveDiagnosticsLog.record("stale_turn_complete", "discard_gate_released=true new_turn_not_completed=true")
                                else completeAfterQueuedAudio()
                            }
                            if (message.has("error")) {
                                val error = message.optJSONObject("error")
                                retryActive("gemini:${error?.optString("status", "server_error") ?: "server_error"}")
                            }
                        }

                        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                            synchronized(lock) {
                                if (socket !== webSocket) return
                                setupTimeout?.let(main::removeCallbacks); setupTimeout = null
                                socket = null; ready = false
                                val code = response?.code
                                val responseMessage = response?.message?.replace(Regex("[^A-Za-z0-9 _.-]"), "")?.take(80).orEmpty()
                                LiveDiagnosticsLog.record("direct_ws_failure", "http=${code ?: 0} response=$responseMessage error=${t.javaClass.simpleName}")
                                publishConnectionStatus("Gemini Live connection failed · reconnecting")
                                active?.let { scheduleReconnectLocked(it, "direct_websocket_failure") }
                            }
                        }

                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                            synchronized(lock) {
                                if (socket !== webSocket || closed) return
                                webSocket.close(code, reason)
                            }
                        }

                        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                            synchronized(lock) {
                                if (socket !== webSocket) return
                                setupTimeout?.let(main::removeCallbacks); setupTimeout = null
                                socket = null; ready = false
                                val safeReason = reason.replace(Regex("[^A-Za-z0-9 _.-]"), "").take(100)
                                LiveDiagnosticsLog.record("direct_ws_closed", "code=$code reason=$safeReason")
                                publishConnectionStatus("Gemini Live disconnected · reconnecting")
                                active?.let { scheduleReconnectLocked(it, "websocket_closed_$code") }
                            }
                        }
                    })
                    socket = ws
                    active?.let(::armConnectTimeout)
                }
            }
        })
    }

    private fun retryActive(reason: String) {
        synchronized(lock) { active?.let { scheduleReconnectLocked(it, reason) } }
    }

    /** Preserve the in-flight turn and recent user context while the Worker/Gemini socket recovers. */
    private fun scheduleReconnectLocked(turn: Turn, reason: String) {
        if (closed || active !== turn || turn.finished || reconnectTask != null) return
        if (reconnectStartedAt == 0L) reconnectStartedAt = android.os.SystemClock.elapsedRealtime()
        publishConnectionStatus("Gemini Live reconnecting · attempt " + (turn.reconnectAttempts + 1))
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

    private fun armSetupTimeout(webSocket: WebSocket) {
        setupTimeout?.let(main::removeCallbacks)
        val timeout = Runnable {
            synchronized(lock) {
                if (socket !== webSocket || ready || closed) return@synchronized
                setupTimeout = null
                LiveDiagnosticsLog.record("gemini_setup_timeout", "elapsed_ms=12000 active_turn=${active != null}")
                publishConnectionStatus("Gemini Live setup timed out · retrying")
                socket = null
                ready = false
                webSocket.close(1011, "Gemini setup timeout")
                val turn = active?.takeIf { !it.finished }
                if (turn != null) scheduleReconnectLocked(turn, "setup_timeout")
                else main.postDelayed({ synchronized(lock) { if (!closed && socket == null && !tokenRequestInFlight) connectLocked() } }, 1_000L)
            }
        }
        setupTimeout = timeout
        main.postDelayed(timeout, 12_000L)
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
                    // AudioTrack.write() only queues PCM; it does not mean the speaker played it.
                    turn.audioFramesWritten += offset / 2L
                    android.util.Log.i("JarvisGeminiAudio", "audio_chunk_written bytes=$offset queued_frames=${turn.audioFramesWritten} playback_head=${(output.playbackHeadPosition.toLong() and 0xFFFF_FFFFL)} state=${output.state} playState=${output.playState} configured_volume=${AudioTrack.getMaxVolume()}")
                    val first = synchronized(lock) {
                        if (active !== turn || turn.finished || turn.gotAudio) false
                        else { turn.gotAudio = true; true }
                    }
                    synchronized(lock) { if (active === turn && !turn.finished) { turn.gotAudio = true; armTurnTimeout(turn) } }
                    if (first) {
                        val firstPlayedAt = android.os.SystemClock.elapsedRealtime()
                        val latency = firstPlayedAt - (turn.micEndedAt ?: turn.startedAt)
                        val speechEndLatency = turn.speechEndAt?.let { firstPlayedAt-it } ?: -1L
                        LiveDiagnosticsLog.record("first_audio_written", "mic_end_to_first_audio_write_ms=$latency target_ms=1500 target_met=${latency in 0L..1500L} speech_end_to_first_audio_write_ms=$speechEndLatency mic_start_to_audio_write_ms=${firstPlayedAt-turn.startedAt}")
                        main.post { if (isCurrent(turn)) turn.onFirstAudio(latency) }
                    }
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
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(24_000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            // Keep roughly 100 ms of PCM headroom on OEM audio HALs that underrun
            // with the minimum buffer during bursty WebSocket chunk delivery.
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
        val turn = synchronized(lock) {
            val current = active?.takeIf { !it.finished && !it.completionQueued } ?: return
            // Gemini can repeat terminal metadata; enqueue exactly one drain and prevent
            // the ordinary reply timeout from racing a long, already-complete playback.
            current.completionQueued = true
            current.timeout?.let(main::removeCallbacks)
            current.timeout = null
            current
        }
        audioExecutor.execute {
            if (!isCurrent(turn)) return@execute
            val gotAudio = synchronized(lock) { turn.gotAudio }
            if (!gotAudio) {
                main.post { failActive("empty_audio") }
                return@execute
            }

            // Server turnComplete means all chunks arrived, not that Android finished playing them.
            // Wait for AudioTrack's playback head before releasing/flushing the stream, otherwise
            // the final buffered syllables are cut off on devices with a non-trivial HAL buffer.
            val output = track
            val targetFrames = turn.audioFramesWritten
            val drained = output != null && awaitPlaybackDrain(turn, output, targetFrames)
            if (!isCurrent(turn)) return@execute
            if (!drained) {
                LiveDiagnosticsLog.record("audio_playback_drain_timeout", "target_frames=$targetFrames")
                main.post { failActive("audio_playback_drain_timeout") }
                return@execute
            }
            LiveDiagnosticsLog.record("audio_playback_drained", "frames=$targetFrames")
            releaseTrack()
            main.post {
                synchronized(lock) {
                    if (active !== turn || turn.finished) return@post
                    turn.finished = true
                    turn.timeout?.let(main::removeCallbacks)
                    active = null
                    val isMicTurn = turn.text.isBlank()
                    val contextText = turn.text.ifBlank { turn.inputTranscript }.trim()
                    if (contextText.isNotBlank()) contextTurns.addLast(LiveContextTurn(contextText, if (isMicTurn) "user" else "model"))
                    while (contextTurns.size > 12) contextTurns.removeFirst()
                    reconnectStartedAt = 0L
                }
                turn.onComplete()
            }
        }
    }

    private fun awaitPlaybackDrain(turn: Turn, output: AudioTrack, targetFrames: Long): Boolean {
        val startedAt = android.os.SystemClock.elapsedRealtime()
        val expectedPlaybackMs = targetFrames * 1_000L / 24_000L
        val deadline = startedAt + maxOf(5_000L, expectedPlaybackMs + 5_000L)
        while (isCurrent(turn)) {
            val playedFrames = (output.playbackHeadPosition.toLong() and 0xFFFF_FFFFL)
            if (AudioPlaybackDrainPolicy.hasDrained(targetFrames, output.playbackHeadPosition)) {
                LiveDiagnosticsLog.record("audio_playback_head_reached", "frames=$playedFrames elapsed_ms=${android.os.SystemClock.elapsedRealtime()-startedAt}")
                return true
            }
            if (output.state != AudioTrack.STATE_INITIALIZED || android.os.SystemClock.elapsedRealtime() >= deadline) {
                LiveDiagnosticsLog.record("audio_playback_drain_incomplete", "target_frames=$targetFrames played_frames=$playedFrames play_state=${output.playState}")
                return false
            }
            try {
                Thread.sleep(8L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }
        return false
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

    private fun clearQueuedAudioWrites(reason: String) {
        val removed = audioExecutor.queue.size
        audioExecutor.queue.clear()
        if (removed > 0) LiveDiagnosticsLog.record("audio_queue_cleared", "reason=$reason removed_tasks=$removed")
    }

    @Synchronized
    private fun releaseTrack() {
        track?.let { runCatching { it.pause() }; runCatching { it.flush() }; runCatching { it.stop() }; runCatching { it.release() } }
        track = null
    }

    /** Stops local playback without tearing down the warm socket; new mic PCM triggers Gemini VAD interruption. */
    override fun cancelTurn() {
        synchronized(lock) {
            if (closed) return
            generation.incrementAndGet()
            active?.let { it.finished = true; it.timeout?.let(main::removeCallbacks) }
            active = null; pending = null
            releaseDiscardAudioGateLocked("cancel_turn")
            pendingMicMessages.clear()
            connectTimeout?.let(main::removeCallbacks); connectTimeout = null
            LiveDiagnosticsLog.record("turn_cancelled", "socket_kept_warm=true")
        }
        clearQueuedAudioWrites("cancel_turn")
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
            releaseDiscardAudioGateLocked("stop_session")
            latestSessionHandle = null
            pendingMicMessages.clear()
            tokenCall?.cancel(); tokenCall = null; tokenRequestInFlight = false
            socket?.close(1000, "Live session ended"); socket = null
            publishConnectionStatus("Gemini Live stopped")
        }
        clearQueuedAudioWrites("stop_session")
        audioExecutor.execute { releaseTrack() }
    }

    /** Final disposal when the owning UI is destroyed. */
    override fun close() {
        var callToCancel: Call? = null
        var socketToClose: WebSocket? = null
        synchronized(lock) {
            if (closed) return
            closed = true
            generation.incrementAndGet()
            connectTimeout?.let(main::removeCallbacks); connectTimeout = null
            reconnectTask?.let(main::removeCallbacks); reconnectTask = null
            active?.let { it.finished = true; it.timeout?.let(main::removeCallbacks) }
            active = null; pending = null; ready = false
            releaseDiscardAudioGateLocked("dispose")
            contextTurns.clear()
            pendingMicMessages.clear()
            callToCancel = tokenCall; tokenCall = null; tokenRequestInFlight = false
            socketToClose = socket; socket = null
            publishConnectionStatus("Gemini Live disposed")
        }
        clearQueuedAudioWrites("dispose")
        audioExecutor.execute { releaseTrack() }
        audioExecutor.shutdown()
        // OkHttp cancellation and connection-pool eviction can close network sockets.
        // Keep all such teardown off the main thread because close() runs from UI disposal.
        dispatchGeminiCloseCleanup {
            runCatching { callToCancel?.cancel() }
            runCatching { socketToClose?.close(1000, "voice client disposed") }
            runCatching { http.dispatcher.executorService.shutdown() }
            runCatching { http.connectionPool.evictAll() }
        }
    }
}
