package com.kingston.jarvis.voice

enum class LiveReplyFailureKind { AUTH_REQUIRED, RATE_LIMIT, SERVER_ERROR, TIMEOUT, EMPTY_REPLY, MALFORMED_SSE, TTS_NOT_STARTED, REQUEST_BLOCKED, UNKNOWN }

data class LiveReplyFailure(val kind: LiveReplyFailureKind, val message: String, val requiresSignIn: Boolean = false, val nextStage: VoiceStage = VoiceStage.LISTENING)

object LiveReplyFailurePolicy {
    fun fromHttp(code: Int, detail: String = ""): LiveReplyFailure = when (code) {
        401 -> LiveReplyFailure(LiveReplyFailureKind.AUTH_REQUIRED, "Login expired or missing. Please sign in again.", true)
        429 -> LiveReplyFailure(LiveReplyFailureKind.RATE_LIMIT, detail.ifBlank { "Daily limit reached. Please try again after the usage reset." })
        in 500..599 -> LiveReplyFailure(LiveReplyFailureKind.SERVER_ERROR, "Server unavailable or slow (HTTP $code). Please try again.")
        403 -> LiveReplyFailure(LiveReplyFailureKind.REQUEST_BLOCKED, detail.ifBlank { "This request was blocked. Listening again." })
        else -> LiveReplyFailure(LiveReplyFailureKind.UNKNOWN, detail.ifBlank { "Cloud request failed (HTTP $code). Listening again." })
    }

    fun fromError(error: String): LiveReplyFailure {
        val value = error.trim()
        val lower = value.lowercase()
        return when {
            lower.contains("auth_required") || lower.contains("session_expired") || lower.contains("login required") || lower.contains("sign in") || lower.contains("http 401") -> LiveReplyFailure(LiveReplyFailureKind.AUTH_REQUIRED, "Login expired or missing. Please sign in again.", true)
            lower.contains("http 429") || lower.contains("daily") && (lower.contains("limit") || lower.contains("budget")) || lower.contains("neuron") && lower.contains("limit") -> LiveReplyFailure(LiveReplyFailureKind.RATE_LIMIT, if (value.contains("daily", true) || value.contains("reset", true)) value else "Daily limit reached. Please try again after the usage reset.")
            lower.contains("timeout") || lower.contains("timed out") || lower.contains("no sse first delta") || lower.contains("ended before the first") -> LiveReplyFailure(LiveReplyFailureKind.TIMEOUT, "Server slow; no reply arrived before the deadline. Listening again.")
            lower.contains("empty_model_response") || lower.contains("empty response") || lower.contains("non-empty done") || lower.contains("reply empty") -> LiveReplyFailure(LiveReplyFailureKind.EMPTY_REPLY, "Reply empty. Please repeat your request.")
            lower.contains("malformed_sse") || lower.contains("malformed sse") || lower.contains("jsonexception") || lower.contains("sse parse") -> LiveReplyFailure(LiveReplyFailureKind.MALFORMED_SSE, "Reply stream was malformed. Listening again.")
            lower.contains("tts") || lower.contains("speech output") || lower.contains("audio track") -> LiveReplyFailure(LiveReplyFailureKind.TTS_NOT_STARTED, "Speech output did not start. Listening again.")
            lower.contains("http 503") || lower.contains("temporarily unavailable") -> LiveReplyFailure(LiveReplyFailureKind.SERVER_ERROR, "Cloud AI temporarily unavailable (HTTP 503). I retried once. Offline commands still work; please repeat your question to retry.")
            lower.contains("http 502") || lower.contains("http 504") || lower.contains("http 5") -> LiveReplyFailure(LiveReplyFailureKind.SERVER_ERROR, "Cloud server is temporarily unavailable. I retried once; offline commands still work. Please repeat your question to retry.")
            else -> LiveReplyFailure(LiveReplyFailureKind.UNKNOWN, value.ifBlank { "Cloud reply failed. Listening again." })
        }
    }
}
