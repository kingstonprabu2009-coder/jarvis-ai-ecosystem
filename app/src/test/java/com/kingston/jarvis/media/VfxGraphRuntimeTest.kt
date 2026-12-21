package com.kingston.jarvis.media

import org.junit.Assert.*
import org.junit.Test

class VfxGraphRuntimeTest {
    @Test fun validatesAndExecutesBoundedGraphInDependencyOrder() {
        val graph = VfxGraph(listOf(VfxNode("in", VfxNodeType.INPUT), VfxNode("color", VfxNodeType.COLOR, listOf("in"), mapOf("exposure" to 2f)), VfxNode("out", VfxNodeType.OUTPUT, listOf("color"))), "out")
        assertTrue(VfxGraphRuntime.validate(graph).valid)
        assertEquals(1f, VfxGraphRuntime.executeScalar(graph, .75f)!!, .0001f)
        val transform = VfxGraph(listOf(VfxNode("in", VfxNodeType.INPUT), VfxNode("move", VfxNodeType.TRANSFORM, listOf("in"), mapOf("scale" to 1.2f)), VfxNode("out", VfxNodeType.OUTPUT, listOf("move"))), "out")
        assertEquals(.9f, VfxGraphRuntime.executeScalar(transform, .75f)!!, .0001f)
        val blur = VfxGraph(listOf(VfxNode("in", VfxNodeType.INPUT), VfxNode("blur", VfxNodeType.BLUR, listOf("in")), VfxNode("out", VfxNodeType.OUTPUT, listOf("blur"))), "out")
        assertEquals("gpu_blur_not_available", VfxGraphRuntime.exportability(blur))
        assertNull(VfxGraphRuntime.executeScalar(blur, .75f))
    }
    @Test fun rejectsCyclesMissingNodesAndNonFiniteParameters() {
        assertEquals("cycle_detected", VfxGraphRuntime.validate(VfxGraph(listOf(VfxNode("a", VfxNodeType.COLOR, listOf("b")), VfxNode("b", VfxNodeType.OUTPUT, listOf("a"))), "b")).error)
        assertEquals("missing_input", VfxGraphRuntime.validate(VfxGraph(listOf(VfxNode("out", VfxNodeType.OUTPUT, listOf("missing"))), "out")).error)
        assertEquals("invalid_parameter", VfxGraphRuntime.validate(VfxGraph(listOf(VfxNode("in", VfxNodeType.INPUT), VfxNode("out", VfxNodeType.OUTPUT, listOf("in"), mapOf("x" to Float.NaN))), "out")).error)
        assertEquals("invalid_input_arity", VfxGraphRuntime.validate(VfxGraph(listOf(VfxNode("in", VfxNodeType.INPUT), VfxNode("out", VfxNodeType.OUTPUT, emptyList())), "out")).error)
    }
}
