package com.kingston.jarvis.observability

import org.junit.Assert.*
import org.junit.Test

class PerformanceTracePolicyTest {
    @Test fun latencyTargetUsesInclusive1500MillisecondBoundary() {
        assertTrue(PerformanceTracePolicy.meetsVoiceTarget(0L))
        assertTrue(PerformanceTracePolicy.meetsVoiceTarget(1500L))
        assertFalse(PerformanceTracePolicy.meetsVoiceTarget(1501L))
        assertFalse(PerformanceTracePolicy.meetsVoiceTarget(-1L))
    }
    @Test fun metricNamesAreBoundedAndNeverCarryWhitespace() {
        assertEquals("startup_total", PerformanceTracePolicy.safeMetricName("startup total"))
        assertEquals("unknown", PerformanceTracePolicy.safeMetricName("   "))
        assertEquals(48, PerformanceTracePolicy.safeMetricName("x".repeat(100)).length)
    }
}
