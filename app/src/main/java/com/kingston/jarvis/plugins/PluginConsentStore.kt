package com.kingston.jarvis.plugins

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class PluginConsentStore(context: Context, accountNamespace: String) {
    private val namespace = accountNamespace.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(64).ifBlank { "guest" }
    private val prefs = context.applicationContext.getSharedPreferences("jarvis_plugin_consent_v1_$namespace", Context.MODE_PRIVATE)
    @Synchronized fun grant(pluginId: String, scopes: Set<String>, nowMs: Long = System.currentTimeMillis(), ttlMs: Long = DEFAULT_TTL_MS): Boolean {
        if (ttlMs !in 60_000L..PluginConsentPolicy.MAX_TTL_MS || nowMs <= 0L || Long.MAX_VALUE - nowMs < ttlMs) return false
        val grant = PluginGrant(pluginId.trim(), scopes.map { it.trim() }.filter { it.isNotBlank() }.toSet(), nowMs, nowMs + ttlMs)
        if (!PluginConsentPolicy.validGrant(grant, nowMs)) return false
        val audit = encodeAudit(PluginAuditEvent(grant.pluginId, "GRANT", grant.scopes.sorted().joinToString(",").take(80), true, nowMs))
        return prefs.edit().putString("grant:${grant.pluginId}", encode(grant)).putString(AUDIT, audit).commit()
    }
    @Synchronized fun revoke(pluginId: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val old = get(pluginId) ?: return false
        val audit = encodeAudit(PluginAuditEvent(pluginId, "REVOKE", "*", false, nowMs))
        return prefs.edit().putString("grant:$pluginId", encode(PluginConsentPolicy.revoke(old))).putString(AUDIT, audit).commit()
    }
    @Synchronized fun authorize(pluginId: String, action: String, scope: String): Boolean = authorizeAt(pluginId, action, scope, System.currentTimeMillis())

    @Synchronized fun authorizeAt(pluginId: String, action: String, scope: String, nowMs: Long): Boolean {
        val allowed = PluginConsentPolicy.canInvoke(get(pluginId), pluginId, scope, nowMs)
        val audit = encodeAudit(PluginAuditEvent(pluginId, action.take(80), scope.take(80), allowed, nowMs))
        val persisted = prefs.edit().putString(AUDIT, audit).commit()
        return allowed && persisted
    }
    @Synchronized fun recordOutcome(pluginId: String, action: String, scope: String, allowed: Boolean) {
        val at = System.currentTimeMillis()
        prefs.edit().putString(AUDIT, encodeAudit(PluginAuditEvent(pluginId, action.take(80), scope.take(80), allowed, at))).commit()
    }
    @Synchronized fun audit(): List<PluginAuditEvent> = runCatching { val a = JSONArray(prefs.getString(AUDIT, "[]") ?: "[]"); (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { PluginAuditEvent(it.optString("pluginId"), it.optString("action"), it.optString("scope"), it.optBoolean("allowed"), it.optLong("atMs")) } } }.getOrDefault(emptyList())
    @Synchronized fun grants(): List<PluginGrant> = prefs.all.keys.filter { it.startsWith("grant:") }.mapNotNull { key -> get(key.removePrefix("grant:")) }
    private fun get(id: String): PluginGrant? = runCatching { val o = JSONObject(prefs.getString("grant:$id", null) ?: return null); val a = o.getJSONArray("scopes"); PluginGrant(o.getString("pluginId"), (0 until a.length()).map { a.getString(it) }.toSet(), o.getLong("grantedAtMs"), o.getLong("expiresAtMs"), o.optBoolean("revoked")) }.getOrNull()
    private fun encodeAudit(event: PluginAuditEvent): String {
        val rows = PluginConsentPolicy.trimAudit(audit() + event)
        return JSONArray().apply { rows.forEach { put(JSONObject().put("pluginId", it.pluginId).put("action", it.action).put("scope", it.scope).put("allowed", it.allowed).put("atMs", it.atMs)) } }.toString()
    }
    private fun encode(g: PluginGrant) = JSONObject().put("pluginId", g.pluginId).put("scopes", JSONArray(g.scopes.toList())).put("grantedAtMs", g.grantedAtMs).put("expiresAtMs", g.expiresAtMs).put("revoked", g.revoked).toString()
    companion object { private const val AUDIT = "audit"; const val DEFAULT_TTL_MS = 30L * 24L * 60L * 60L * 1000L }
}
