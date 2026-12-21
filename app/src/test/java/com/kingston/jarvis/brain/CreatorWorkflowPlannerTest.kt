package com.kingston.jarvis.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CreatorWorkflowPlannerTest {
    private val now = 2_000_000_000_000L

    @Test
    fun buildsEditableScriptAndFiveSceneStoryboard() {
        val script = CreatorWorkflowPlanner.buildScript("Tamil AI editing tips", "Show one simple transition")
        assertNotNull(script)
        assertTrue(script!!.contains("HOOK"))
        assertTrue(script.contains("Show one simple transition"))
        val scenes = CreatorWorkflowPlanner.buildStoryboard("Tamil AI editing tips", script)
        assertEquals(5, scenes.size)
        assertEquals(listOf("0-3s", "3-6s", "6-14s", "14-19s", "19-23s"), scenes.map { it.timeRange })
        assertTrue(scenes[0].narration.contains("quick question"))
        assertTrue(scenes[2].narration.contains("Show one simple transition"))
        assertTrue(scenes[3].narration.contains("Before/after"))
        assertEquals("STORYBOARD", CreatorWorkflowPlanner.stageFor(script, scenes))
    }

    @Test
    fun rejectsUnsafeTopicsAndDoesNotInventStoryboardWithoutScript() {
        assertNull(CreatorWorkflowPlanner.buildScript("Phone 9876543210", "some idea"))
        assertTrue(CreatorWorkflowPlanner.buildStoryboard("Tamil editing", "").isEmpty())
    }

    @Test
    fun privateModeBlocksSaving() {
        assertFalse(CreatorWorkflowPolicy.canSave(true))
        assertTrue(CreatorWorkflowPolicy.canSave(false))
    }

    @Test
    fun policyRejectsSensitiveOrOversizedProjectContent() {
        val valid = project("valid", "Tamil editing tips", now)
        assertNotNull(CreatorWorkflowPolicy.sanitize(valid))
        assertNull(CreatorWorkflowPolicy.sanitize(valid.copy(topic = "Phone 9876543210")))
        assertNull(CreatorWorkflowPolicy.sanitize(valid.copy(script = "x".repeat(CreatorWorkflowPolicy.MAX_SCRIPT_CHARS + 1))))
    }

    @Test
    fun projectsExpireAndOnlyTenNewestAreRetained() {
        val projects = (0..12).map { project("id-$it", "Topic $it", now - it) }
        val retained = CreatorWorkflowPolicy.prune(projects, now)
        assertEquals(CreatorWorkflowPolicy.MAX_PROJECTS, retained.size)
        assertEquals("id-0", retained.first().id)
        val expired = project("expired", "Old topic", now - CreatorWorkflowPolicy.RETENTION_MS - 1L)
        assertFalse(CreatorWorkflowPolicy.isRetained(expired, now))
    }

    private fun project(id: String, topic: String, createdAt: Long): CreatorWorkflowProject =
        CreatorWorkflowProject(
            id = id,
            topic = topic,
            idea = "One clear demonstration",
            script = "HOOK: Start here\nDEMO: Show one step",
            storyboard = listOf(CreatorStoryboardScene("0-3s", "Show the result", "Ask one question", "HOOK")),
            stage = "STORYBOARD",
            createdAtMs = createdAt,
            updatedAtMs = createdAt,
        )
}
