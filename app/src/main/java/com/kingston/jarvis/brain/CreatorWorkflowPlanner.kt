package com.kingston.jarvis.brain

import com.kingston.jarvis.search.SearchSafetyPolicy

data class CreatorStoryboardScene(
    val timeRange: String,
    val visual: String,
    val narration: String,
    val onScreenText: String,
)

data class CreatorWorkflowProject(
    val id: String,
    val topic: String,
    val idea: String,
    val script: String,
    val storyboard: List<CreatorStoryboardScene>,
    val stage: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

object CreatorWorkflowPlanner {
    fun buildScript(topic: String, idea: String): String? {
        if (topic.length > CreatorWorkflowPolicy.MAX_TOPIC_CHARS || idea.length > CreatorWorkflowPolicy.MAX_IDEA_CHARS) return null
        val safeTopic = SearchSafetyPolicy.safeTopic(topic) ?: return null
        val safeIdea = idea.takeIf { it.isNotBlank() }?.let { SearchSafetyPolicy.clean(it, CreatorWorkflowPolicy.MAX_IDEA_CHARS) } ?: "One clear, user-chosen demonstration."
        return listOf(
            "HOOK (0-3s): ${safeTopic} pathi oru quick question kekkunga.",
            "SETUP (3-6s): Indha reel-la oru simple idea-va short-a explain pannunga.",
            "CORE IDEA: $safeIdea",
            "DEMO (6-14s): Oru step mattum clear-a demonstrate pannunga; unnecessary details avoid pannunga.",
            "RESULT (14-19s): Before/after result-ai kaatti, enna change aachu-nu sollunga.",
            "CTA (19-23s): Useful-na save pannunga; next part-ku follow pannunga."
        ).joinToString("\n\n")
    }

    fun buildStoryboard(topic: String, script: String): List<CreatorStoryboardScene> {
        if (topic.length > CreatorWorkflowPolicy.MAX_TOPIC_CHARS || script.length > CreatorWorkflowPolicy.MAX_SCRIPT_CHARS) return emptyList()
        val safeTopic = SearchSafetyPolicy.safeTopic(topic) ?: return emptyList()
        val safeScript = cleanMultiline(script, CreatorWorkflowPolicy.MAX_SCRIPT_CHARS) ?: return emptyList()
        fun section(name: String, fallback: String): String = safeScript.lineSequence()
            .firstOrNull { it.trim().startsWith("$name ", true) || it.trim().startsWith("$name:", true) }
            ?.substringAfter(':', "")?.trim()?.takeIf { it.isNotBlank() } ?: fallback
        return listOf(
            CreatorStoryboardScene("0-3s", "Open with the final result or strongest visual; keep the frame uncluttered.", section("HOOK", "Ask one short question about $safeTopic."), safeTopic.take(50)),
            CreatorStoryboardScene("3-6s", "Show the starting point and one clear context shot.", section("SETUP", "Explain what this short reel will demonstrate."), "THE SETUP"),
            CreatorStoryboardScene("6-14s", "Show one close, stable demonstration shot; avoid rapid unreadable cuts.", section("CORE IDEA", "Demonstrate the main idea."), "ONE CLEAR STEP"),
            CreatorStoryboardScene("14-19s", "Hold the before/after or final result long enough to understand.", section("RESULT", "Show the result and explain the change."), "THE RESULT"),
            CreatorStoryboardScene("19-23s", "End on a clean final frame with one call to action.", section("CTA", "Invite the viewer to save the tip."), "SAVE FOR LATER"),
        )
    }

    private fun cleanMultiline(value: String, maxChars: Int): String? {
        if (value.length > maxChars) return null
        val cleaned = value.lines().map { line ->
            if (line.isBlank()) "" else SearchSafetyPolicy.clean(line, maxChars) ?: return null
        }.joinToString("\n").trim()
        return cleaned.takeIf { it.isNotBlank() && it.length <= maxChars }
    }

    fun stageFor(script: String, storyboard: List<CreatorStoryboardScene>): String = when {
        storyboard.size == 5 -> "STORYBOARD"
        script.isNotBlank() -> "SCRIPT"
        else -> "IDEA"
    }
}

object CreatorWorkflowPolicy {
    const val MAX_PROJECTS = 10
    const val MAX_TOPIC_CHARS = 80
    const val MAX_IDEA_CHARS = 1_200
    const val MAX_SCRIPT_CHARS = 2_500
    const val MAX_SCENE_CHARS = 400
    const val MAX_SCENES = 5
    const val RETENTION_MS = 90L * 24L * 60L * 60L * 1000L

    fun canSave(privateMode: Boolean): Boolean = !privateMode

    private fun cleanMultiline(value: String, maxChars: Int): String? {
        if (value.length > maxChars) return null
        val cleaned = value.lines().map { line ->
            if (line.isBlank()) "" else SearchSafetyPolicy.clean(line, maxChars) ?: return null
        }.joinToString("\n").trim()
        return cleaned.takeIf { it.isNotBlank() && it.length <= maxChars }
    }

    fun sanitize(project: CreatorWorkflowProject): CreatorWorkflowProject? {
        if (project.topic.length > MAX_TOPIC_CHARS || project.idea.length > MAX_IDEA_CHARS || project.script.length > MAX_SCRIPT_CHARS) return null
        val topic = SearchSafetyPolicy.safeTopic(project.topic) ?: return null
        val idea = if (project.idea.isBlank()) "" else SearchSafetyPolicy.clean(project.idea, MAX_IDEA_CHARS) ?: return null
        val script = if (project.script.isBlank()) "" else cleanMultiline(project.script, MAX_SCRIPT_CHARS) ?: return null
        if (project.storyboard.size > MAX_SCENES) return null
        val scenes = project.storyboard.map { scene ->
            if (scene.timeRange.length > 24 || scene.visual.length > MAX_SCENE_CHARS || scene.narration.length > MAX_SCENE_CHARS || scene.onScreenText.length > 120) return null
            val time = SearchSafetyPolicy.clean(scene.timeRange, 24) ?: return null
            val visual = SearchSafetyPolicy.clean(scene.visual, MAX_SCENE_CHARS) ?: return null
            val narration = if (scene.narration.isBlank()) "" else SearchSafetyPolicy.clean(scene.narration, MAX_SCENE_CHARS) ?: return null
            val text = if (scene.onScreenText.isBlank()) "" else SearchSafetyPolicy.clean(scene.onScreenText, 120) ?: return null
            CreatorStoryboardScene(time, visual, narration, text)
        }
        val stage = project.stage.takeIf { it in setOf("IDEA", "SCRIPT", "STORYBOARD") } ?: CreatorWorkflowPlanner.stageFor(script, scenes)
        return project.copy(topic = topic, idea = idea, script = script, storyboard = scenes, stage = stage)
    }

    fun isRetained(project: CreatorWorkflowProject, nowMs: Long): Boolean =
        project.id.isNotBlank() && project.createdAtMs > 0L && project.createdAtMs <= nowMs &&
            nowMs - project.createdAtMs <= RETENTION_MS && project.updatedAtMs in project.createdAtMs..nowMs

    fun prune(projects: List<CreatorWorkflowProject>, nowMs: Long): List<CreatorWorkflowProject> = projects
        .filter { isRetained(it, nowMs) }
        .sortedByDescending { it.updatedAtMs }
        .distinctBy { it.id }
        .take(MAX_PROJECTS)
}
