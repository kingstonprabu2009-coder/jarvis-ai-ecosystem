package com.kingston.jarvis.voice

/** Pure safety limits around sherpa's streaming decoder. */
object SherpaDecodePolicy {
    const val MAX_DECODE_ITERATIONS_PER_CHUNK = 2
    const val FINALIZATION_WATCHDOG_MS = 3_000L

    data class DrainResult(val iterations: Int, val limitReached: Boolean)

    fun drainReady(
        isReady: () -> Boolean,
        decode: () -> Unit,
        maxIterations: Int = MAX_DECODE_ITERATIONS_PER_CHUNK,
    ): DrainResult {
        require(maxIterations > 0)
        var iterations = 0
        while (iterations < maxIterations && isReady()) {
            decode()
            iterations++
        }
        return DrainResult(iterations, iterations == maxIterations && isReady())
    }

    fun watchdogExpired(startedAtMs: Long, nowMs: Long): Boolean =
        nowMs - startedAtMs >= FINALIZATION_WATCHDOG_MS

    fun selectTranscript(decoded: String, partial: String): String =
        decoded.trim().ifBlank { partial.trim() }
}
