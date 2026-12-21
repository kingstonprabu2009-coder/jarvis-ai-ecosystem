package com.kingston.jarvis.brain

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import com.kingston.jarvis.search.SearchSafetyPolicy
import java.util.UUID

/** Local-only approval queue. Approved knowledge is returned separately from pending/rejected rows. */
class KnowledgeStagingStore(context: Context, accountNamespace: String) {
    private val app = context.applicationContext
    private val namespace = accountNamespace.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(64).ifBlank { "guest" }
    private val prefs = app.getSharedPreferences("jarvis_knowledge_staging_v1_$namespace", Context.MODE_PRIVATE)
    private val lock = Any()

    private fun privateMode(): Boolean = app.getSharedPreferences("jarvis_settings_v1", Context.MODE_PRIVATE).getBoolean("private_mode", false)

    fun stage(title: String, content: String, sourceName: String, sourceUrl: String, licence: String, nowMs: Long = System.currentTimeMillis()): StagedKnowledge? = synchronized(lock) {
        if (privateMode()) return null
        val cleanTitle = title.trim().take(KnowledgeApprovalPolicy.MAX_TITLE_CHARS)
        val cleanContent = content.trim().take(KnowledgeApprovalPolicy.MAX_CONTENT_CHARS)
        val item = StagedKnowledge(
            id = UUID.randomUUID().toString(), title = cleanTitle, content = cleanContent,
            sourceName = sourceName.trim().take(KnowledgeApprovalPolicy.MAX_SOURCE_CHARS),
            sourceUrl = ResearchLearningBridgePolicy.canonicalSourceUrl(sourceUrl) ?: sourceUrl.trim(),
            licence = SearchSafetyPolicy.normalizeLicense(licence).take(100),
            contentSha256 = KnowledgeApprovalPolicy.hashContent(cleanContent), stagedAtMs = nowMs
        )
        if (KnowledgeApprovalPolicy.validate(item) != null) return null
        val rows = read()
        val duplicate = rows.any { existing ->
            existing.status != KnowledgeStatus.REJECTED &&
                ResearchLearningBridgePolicy.canonicalSourceUrl(existing.sourceUrl) == ResearchLearningBridgePolicy.canonicalSourceUrl(item.sourceUrl) &&
                existing.contentSha256.equals(item.contentSha256, true)
        }
        if (duplicate) return null
        val updated = rows.filterNot { it.id == item.id } + item
        if (!prefs.edit().putString(KEY, encode(KnowledgeApprovalPolicy.trimOldest(updated))).commit()) return null
        item
    }

    fun approve(id: String, nowMs: Long = System.currentTimeMillis()): Boolean = update(id, nowMs, true)
    fun reject(id: String, nowMs: Long = System.currentTimeMillis()): Boolean = update(id, nowMs, false)
    fun all(): List<StagedKnowledge> = read()
    fun pending(): List<StagedKnowledge> = read().filter { it.status == KnowledgeStatus.PENDING }
    fun approved(): List<StagedKnowledge> = read().filter { it.status == KnowledgeStatus.APPROVED }
    fun rejected(): List<StagedKnowledge> = read().filter { it.status == KnowledgeStatus.REJECTED }
    fun exportApproved(): String = encode(approved())
    fun clearRejected(): Int = synchronized(lock) { val rows = read(); val kept = rows.filterNot { it.status == KnowledgeStatus.REJECTED }; if (kept.size != rows.size) prefs.edit().putString(KEY, encode(kept)).commit(); rows.size - kept.size }

    private fun update(id: String, nowMs: Long, approve: Boolean): Boolean = synchronized(lock) {
        val rows = read().toMutableList(); val index = rows.indexOfFirst { it.id == id }
        if (index < 0) return false
        if (privateMode()) return false
        val changed = if (approve) KnowledgeApprovalPolicy.approve(rows[index], nowMs, privateMode()) else KnowledgeApprovalPolicy.reject(rows[index], nowMs, privateMode())
        if (changed == null) return false
        rows[index] = changed
        prefs.edit().putString(KEY, encode(rows)).commit()
    }

    private fun read(): List<StagedKnowledge> = runCatching {
        val raw = prefs.getString(KEY, "[]") ?: "[]"; val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let { row ->
            runCatching { StagedKnowledge(row.getString("id"), row.getString("title"), row.getString("content"), row.getString("sourceName"), row.getString("sourceUrl"), row.getString("licence"), row.getString("contentSha256"), row.getLong("stagedAtMs"), KnowledgeStatus.valueOf(row.getString("status")), row.optLong("reviewedAtMs").takeIf { it > 0L }) }.getOrNull()
        } }
    }.getOrDefault(emptyList())

    private fun encode(items: List<StagedKnowledge>) = JSONArray().apply { items.forEach { item -> put(JSONObject().put("id", item.id).put("title", item.title).put("content", item.content).put("sourceName", item.sourceName).put("sourceUrl", item.sourceUrl).put("licence", item.licence).put("contentSha256", item.contentSha256).put("stagedAtMs", item.stagedAtMs).put("status", item.status.name).put("reviewedAtMs", item.reviewedAtMs ?: 0L)) } }.toString()

    companion object { private const val KEY = "items" }
}
