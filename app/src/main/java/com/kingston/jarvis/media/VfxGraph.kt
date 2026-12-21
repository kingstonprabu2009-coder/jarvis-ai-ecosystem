package com.kingston.jarvis.media

/** Small deterministic VFX graph IR; no arbitrary scripts or reflection are executable. */
enum class VfxNodeType { INPUT, COLOR, BLUR, TRANSFORM, OUTPUT }
data class VfxNode(val id: String, val type: VfxNodeType, val inputs: List<String> = emptyList(), val parameters: Map<String, Float> = emptyMap())
data class VfxGraph(val nodes: List<VfxNode>, val outputNodeId: String)
data class VfxGraphValidation(val valid: Boolean, val orderedNodes: List<VfxNode>, val error: String? = null)

object VfxGraphRuntime {
    fun validate(graph: VfxGraph, maxNodes: Int = 64): VfxGraphValidation {
        if (graph.nodes.isEmpty() || graph.nodes.size > maxNodes) return VfxGraphValidation(false, emptyList(), "node_budget")
        if (graph.nodes.any { it.id.isBlank() || it.id.length > 64 } || graph.nodes.map { it.id }.distinct().size != graph.nodes.size) return VfxGraphValidation(false, emptyList(), "invalid_or_duplicate_node_id")
        val byId = graph.nodes.associateBy { it.id }
        if (graph.outputNodeId !in byId || byId[graph.outputNodeId]?.type != VfxNodeType.OUTPUT) return VfxGraphValidation(false, emptyList(), "missing_output")
        if (graph.nodes.any { node -> node.parameters.values.any { !it.isFinite() } || node.parameters.values.any { it !in -10_000f..10_000f } }) return VfxGraphValidation(false, emptyList(), "invalid_parameter")
        if (graph.nodes.any { it.inputs.any { input -> input !in byId } }) return VfxGraphValidation(false, emptyList(), "missing_input")
        if (graph.nodes.any { node -> when(node.type) { VfxNodeType.INPUT -> node.inputs.isNotEmpty(); VfxNodeType.OUTPUT,VfxNodeType.COLOR,VfxNodeType.BLUR,VfxNodeType.TRANSFORM -> node.inputs.size != 1 } }) return VfxGraphValidation(false, emptyList(), "invalid_input_arity")
        val visiting = mutableSetOf<String>(); val visited = mutableSetOf<String>(); val ordered = mutableListOf<VfxNode>()
        fun visit(id: String): Boolean {
            if (id in visiting) return false
            if (id in visited) return true
            visiting += id
            val node = byId.getValue(id)
            for (input in node.inputs) if (!visit(input)) return false
            visiting -= id; visited += id; ordered += node
            return true
        }
        if (!visit(graph.outputNodeId)) return VfxGraphValidation(false, emptyList(), "cycle_detected")
        if (ordered.none { it.type == VfxNodeType.INPUT }) return VfxGraphValidation(false, emptyList(), "missing_input_node")
        return VfxGraphValidation(true, ordered)
    }

    /** Applies only known, bounded node operations to scalar test signals; GPU adapter consumes same order. */
    fun exportability(graph: VfxGraph): String? {
        val validation = validate(graph)
        if (!validation.valid) return validation.error ?: "invalid_graph"
        return if (validation.orderedNodes.any { it.type == VfxNodeType.BLUR }) "gpu_blur_not_available" else null
    }

    fun executeScalar(graph: VfxGraph, input: Float): Float? {
        val validation = validate(graph); if (!validation.valid || exportability(graph) != null) return null
        val values = mutableMapOf<String, Float>()
        validation.orderedNodes.forEach { node ->
            val source = node.inputs.firstOrNull()?.let(values::get) ?: input
            values[node.id] = when (node.type) {
                VfxNodeType.INPUT -> input
                VfxNodeType.COLOR -> (source * (node.parameters["exposure"] ?: 1f) + (node.parameters["offset"] ?: 0f)).coerceIn(-1f, 1f)
                VfxNodeType.BLUR -> return null // Export adapter has no GPU blur node in this build.
                VfxNodeType.TRANSFORM -> source * (node.parameters["scale"] ?: 1f)
                VfxNodeType.OUTPUT -> source
            }
        }
        return values[graph.outputNodeId]
    }
}
