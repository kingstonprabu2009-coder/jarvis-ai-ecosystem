package com.kingston.jarvis.observability

import android.os.Debug
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.atomic.AtomicLong

/** Structured timing/memory metrics; never accepts transcript, prompt or screen text. */
object PerformanceTrace {
    private val sequence = AtomicLong(0L)
    data class Span internal constructor(val name: String, val startedAtNs: Long, val startedCpuNs: Long)
    fun begin(name: String): Span = Span(PerformanceTracePolicy.safeMetricName(name), SystemClock.elapsedRealtimeNanos(), Debug.threadCpuTimeNanos())
    fun end(span: Span, outcome: String = "ok", extra: Map<String, Long> = emptyMap()): Long {
        val elapsedMs = ((SystemClock.elapsedRealtimeNanos() - span.startedAtNs) / 1_000_000L).coerceAtLeast(0L)
        val cpuMs = ((Debug.threadCpuTimeNanos() - span.startedCpuNs) / 1_000_000L).coerceAtLeast(0L)
        val suffix = extra.entries.take(6).joinToString(" ") { "${safeName(it.key)}=${it.value.coerceIn(0L, 1_000_000_000L)}" }
        Log.i(TAG, "metric id=${sequence.incrementAndGet()} name=${span.name} elapsed_ms=$elapsedMs cpu_ms=$cpuMs outcome=${safeName(outcome)} $suffix")
        return elapsedMs
    }
    fun memorySnapshot(): Pair<Long, Long> {
        val runtime = Runtime.getRuntime(); val used = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
        val native = Debug.getNativeHeapAllocatedSize().coerceAtLeast(0L)
        Log.i(TAG, "metric id=${sequence.incrementAndGet()} name=memory used_heap_bytes=$used native_heap_bytes=$native")
        return used to native
    }
    private fun safeName(value: String): String = PerformanceTracePolicy.safeMetricName(value)
    private const val TAG = "JarvisPerf"
}

object PerformanceTracePolicy {
    fun meetsVoiceTarget(latencyMs: Long): Boolean = latencyMs in 0L..1_500L
    fun safeMetricName(value: String): String = value.trim().replace(Regex("\\s+"), "_").filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(48).ifBlank { "unknown" }
}
