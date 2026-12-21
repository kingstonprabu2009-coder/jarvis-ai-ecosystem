package com.kingston.jarvis.brain

import java.net.URI
import java.security.MessageDigest

/** Validates the cloud origin and enforces a finite local session lifetime. */
object CloudSessionPolicy {
    const val MAX_SESSION_TTL_SECONDS = 90L * 24L * 60L * 60L
    fun validEndpoint(value: String): Boolean = runCatching {
        val uri = URI(value.trim())
        uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() &&
            uri.userInfo == null && uri.fragment == null && uri.query == null &&
            (uri.path.isNullOrEmpty() || uri.path == "/") && uri.port in -1..65535
    }.getOrDefault(false)

    fun expiryAt(nowMs: Long, expiresInSeconds: Long): Long? {
        if (nowMs <= 0L || expiresInSeconds !in 60L..MAX_SESSION_TTL_SECONDS) return null
        val ttlMs = expiresInSeconds * 1000L
        return if (Long.MAX_VALUE - nowMs < ttlMs) null else nowMs + ttlMs
    }

    fun isSessionValid(token: String, expiresAtMs: Long, nowMs: Long): Boolean =
        token.isNotBlank() && expiresAtMs > nowMs && expiresAtMs - nowMs <= MAX_SESSION_TTL_SECONDS * 1000L

    fun accountNamespace(endpoint: String, userId: Long): String {
        if (userId <= 0L || !validEndpoint(endpoint)) return "guest"
        val bytes = MessageDigest.getInstance("SHA-256").digest("${endpoint.trim().trimEnd('/')}|$userId".toByteArray(Charsets.UTF_8))
        return bytes.take(12).joinToString("") { "%02x".format(it) } + "_$userId"
    }
}
