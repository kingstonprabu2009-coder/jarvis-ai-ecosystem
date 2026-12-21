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
        val blur = VfxGraphRuntime.blurGraph()
        assertTrue(VfxGraphRuntime.validate(blur).valid)
        assertNull(VfxGraphRuntime.exportability(blur))
        assertEquals(4f,blur.nodes.first{it.type==VfxNodeType.BLUR}.parameters["sigma"]!!,0f)
        assertNull(VfxGraphRuntime.executeScalar(blur, .75f))
    }
    @Test fun blurSigmaIsBoundedAndInvalidValuesAreRejected(){
        assertEquals(0.5f,VfxGraphRuntime.normalizedBlurSigma(-2f),0f)
        assertEquals(16f,VfxGraphRuntime.normalizedBlurSigma(80f),0f)
        assertEquals(4f,VfxGraphRuntime.normalizedBlurSigma(Float.NaN),0f)
        val invalid=VfxGraphRuntime.blurGraph(4f).copy(nodes=VfxGraphRuntime.blurGraph(4f).nodes.map{if(it.type==VfxNodeType.BLUR)it.copy(parameters=mapOf("sigma" to 17f))else it})
        assertEquals("invalid_blur_sigma",VfxGraphRuntime.validate(invalid).error)
    }

    @Test fun addingAndUpdatingBlurPreservesExistingGraphs(){
        val color=VfxGraph(listOf(VfxNode("in",VfxNodeType.INPUT),VfxNode("color",VfxNodeType.COLOR,listOf("in")),VfxNode("out",VfxNodeType.OUTPUT,listOf("color"))),"out")
        val added=VfxGraphRuntime.withBlur(listOf(color),5f)
        assertEquals(2,added.size)
        assertEquals(color,added.first())
        assertEquals(5f,added.last().nodes.first{it.type==VfxNodeType.BLUR}.parameters["sigma"]!!,0f)
        val updated=VfxGraphRuntime.withBlur(added,7f)
        assertEquals(2,updated.size)
        assertEquals(7f,updated.last().nodes.first{it.type==VfxNodeType.BLUR}.parameters["sigma"]!!,0f)
    }

    @Test fun blurGraphLimitDoesNotGrowPastEight(){
        val graphs=(0 until 8).map{VfxGraphRuntime.blurGraph()}
        assertEquals(8,VfxGraphRuntime.withBlur(graphs,6f).size)
    }

    @Test fun removingBlurPreservesOtherGraphs(){
        val color=VfxGraph(listOf(VfxNode("in",VfxNodeType.INPUT),VfxNode("color",VfxNodeType.COLOR,listOf("in")),VfxNode("out",VfxNodeType.OUTPUT,listOf("color"))),"out")
        val graphs=listOf(color,VfxGraphRuntime.blurGraph())
        assertEquals(listOf(color),VfxGraphRuntime.withoutBlur(graphs))
        assertTrue(VfxGraphRuntime.withoutBlur(listOf(VfxGraphRuntime.blurGraph())).isEmpty())
    }

    @Test fun rejectsCyclesMissingNodesAndNonFiniteParameters() {
        assertEquals("cycle_detected", VfxGraphRuntime.validate(VfxGraph(listOf(VfxNode("a", VfxNodeType.COLOR, listOf("b")), VfxNode("b", VfxNodeType.OUTPUT, listOf("a"))), "b")).error)
        assertEquals("missing_input", VfxGraphRuntime.validate(VfxGraph(listOf(VfxNode("out", VfxNodeType.OUTPUT, listOf("missing"))), "out")).error)
        assertEquals("invalid_parameter", VfxGraphRuntime.validate(VfxGraph(listOf(VfxNode("in", VfxNodeType.INPUT), VfxNode("out", VfxNodeType.OUTPUT, listOf("in"), mapOf("x" to Float.NaN))), "out")).error)
        assertEquals("invalid_input_arity", VfxGraphRuntime.validate(VfxGraph(listOf(VfxNode("in", VfxNodeType.INPUT), VfxNode("out", VfxNodeType.OUTPUT, emptyList())), "out")).error)
    }
}
