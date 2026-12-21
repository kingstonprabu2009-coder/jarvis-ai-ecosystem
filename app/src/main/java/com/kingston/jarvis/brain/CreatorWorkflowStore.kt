package com.kingston.jarvis.brain

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** App-private local creator drafts. Explicit save only; no account or network. */
object CreatorWorkflowStore {
    private const val PREFS = "jarvis_creator_workflow_v1"
    private const val KEY = "projects"
    private val lock = Any()
    data class Mutation(val success: Boolean, val message: String)

    fun list(context: Context, nowMs: Long = System.currentTimeMillis()): List<CreatorWorkflowProject> = synchronized(lock) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, "[]") ?: "[]"
        if (raw.length > 256_000) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        val loaded = (0 until array.length()).mapNotNull { index ->
            val row = array.optJSONObject(index) ?: return@mapNotNull null
            val scenes = row.optJSONArray("storyboard") ?: JSONArray()
            val project = CreatorWorkflowProject(
                id = row.optString("id"), topic = row.optString("topic"), idea = row.optString("idea"),
                script = row.optString("script"), storyboard = (0 until scenes.length()).mapNotNull { sceneIndex ->
                    val scene = scenes.optJSONObject(sceneIndex) ?: return@mapNotNull null
                    CreatorStoryboardScene(scene.optString("time"), scene.optString("visual"), scene.optString("narration"), scene.optString("text"))
                }, stage = row.optString("stage", "IDEA"), createdAtMs = row.optLong("created_at"), updatedAtMs = row.optLong("updated_at")
            )
            CreatorWorkflowPolicy.sanitize(project)
        }
        val pruned = CreatorWorkflowPolicy.prune(loaded, nowMs)
        if (pruned != loaded) write(prefs, pruned)
        pruned
    }

    fun save(context: Context, project: CreatorWorkflowProject, privateMode: Boolean, nowMs: Long = System.currentTimeMillis()): Mutation = synchronized(lock) {
        if (!CreatorWorkflowPolicy.canSave(privateMode)) return Mutation(false, "Private Mode active · workflow drafts are not saved.")
        val safe = CreatorWorkflowPolicy.sanitize(project) ?: return Mutation(false, "Workflow draft contains empty, oversized or sensitive text; not saved.")
        val current = list(context, nowMs)
        val existing = current.firstOrNull { it.id == safe.id }
        val normalized = safe.copy(
            id = safe.id.ifBlank { UUID.randomUUID().toString() },
            createdAtMs = existing?.createdAtMs?.takeIf { it > 0L } ?: nowMs,
            updatedAtMs = nowMs,
        )
        val next = CreatorWorkflowPolicy.prune(current.filterNot { it.id == normalized.id } + normalized, nowMs)
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!write(prefs, next)) return Mutation(false, "Local workflow draft storage did not confirm the write.")
        Mutation(true, "Workflow draft saved on this device only.")
    }

    fun delete(context: Context, id: String, privateMode: Boolean): Mutation = synchronized(lock) {
        if (!CreatorWorkflowPolicy.canSave(privateMode)) return Mutation(false, "Private Mode active · workflow drafts are read-only.")
        val current = list(context)
        val next = current.filterNot { it.id == id }
        if (next.size == current.size) return Mutation(false, "Workflow draft not found.")
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!write(prefs, next)) return Mutation(false, "Workflow draft delete was not confirmed by storage.")
        Mutation(true, "Local workflow draft deleted.")
    }

    private fun write(prefs: android.content.SharedPreferences, projects: List<CreatorWorkflowProject>): Boolean {
        val array = JSONArray()
        projects.forEach { project ->
            val scenes = JSONArray()
            project.storyboard.forEach { scene ->
                scenes.put(JSONObject().put("time", scene.timeRange).put("visual", scene.visual).put("narration", scene.narration).put("text", scene.onScreenText))
            }
            array.put(JSONObject().put("id", project.id).put("topic", project.topic).put("idea", project.idea)
                .put("script", project.script).put("storyboard", scenes).put("stage", project.stage)
                .put("created_at", project.createdAtMs).put("updated_at", project.updatedAtMs))
        }
        return prefs.edit().putString(KEY, array.toString()).commit()
    }
}
