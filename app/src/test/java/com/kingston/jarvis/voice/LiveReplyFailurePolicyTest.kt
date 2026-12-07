package com.kingston.jarvis.voice

import org.junit.Assert.*
import org.junit.Test

class LiveReplyFailurePolicyTest {
    private class FakeBackend(private val failure: LiveReplyFailure) {
        fun send(): LiveReplyFailure = failure
    }

    private fun assertRecovers(failure: LiveReplyFailure, expected: LiveReplyFailureKind) {
        val gate = VoiceSessionGate()
        val session = gate.start()
        assertTrue(gate.transition(session, VoiceStage.THINKING))
        val response = FakeBackend(failure).send()
        assertEquals(expected, response.kind)
        assertEquals(VoiceStage.LISTENING, response.nextStage)
        assertTrue(response.message.isNotBlank())
        assertTrue(gate.transition(session, response.nextStage))
        assertEquals(VoiceStage.LISTENING, gate.currentStage())
    }

    @Test fun missingOrExpiredBearerShowsSignInAgainAndRecovers() {
        val missing = LiveReplyFailurePolicy.fromError("AUTH_REQUIRED")
        val expired = LiveReplyFailurePolicy.fromHttp(401, "Session expired")
        assertRecovers(missing, LiveReplyFailureKind.AUTH_REQUIRED)
        assertRecovers(expired, LiveReplyFailureKind.AUTH_REQUIRED)
        assertTrue(missing.requiresSignIn)
        assertTrue(expired.requiresSignIn)
        assertTrue(missing.message.contains("sign in", true))
    }

    @Test fun http429ShowsDailyLimitAndRecovers() = assertRecovers(LiveReplyFailurePolicy.fromHttp(429, "Daily JARVIS AI budget reached"), LiveReplyFailureKind.RATE_LIMIT)

    @Test fun http5xxShowsServerUnavailableAndRecovers() = assertRecovers(LiveReplyFailurePolicy.fromHttp(503), LiveReplyFailureKind.SERVER_ERROR)

    @Test fun timeoutShowsServerSlowAndRecovers() = assertRecovers(LiveReplyFailurePolicy.fromError("SocketTimeoutException: No SSE first delta"), LiveReplyFailureKind.TIMEOUT)

    @Test fun emptyStreamShowsReplyEmptyAndRecovers() = assertRecovers(LiveReplyFailurePolicy.fromError("SSE ended without a non-empty done event"), LiveReplyFailureKind.EMPTY_REPLY)

    @Test fun malformedSseShowsParseFailureAndRecovers() = assertRecovers(LiveReplyFailurePolicy.fromError("MALFORMED_SSE: JSONException"), LiveReplyFailureKind.MALFORMED_SSE)

    @Test fun ttsFailureShowsSpeechOutputFailureAndRecovers() = assertRecovers(LiveReplyFailurePolicy.fromError("TTS AudioTrack did not start"), LiveReplyFailureKind.TTS_NOT_STARTED)

    @Test fun http503ExplainsOneRetryAndKeepsOfflineCommandsAvailable() {
        val failure = LiveReplyFailurePolicy.fromError("HTTP 503: Cloud AI is temporarily unavailable")
        assertEquals(LiveReplyFailureKind.SERVER_ERROR, failure.kind)
        assertTrue(failure.message.contains("retried once"))
        assertTrue(failure.message.contains("Offline commands still work"))
    }

}
