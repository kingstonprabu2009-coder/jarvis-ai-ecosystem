package com.kingston.jarvis.plugins

data class PluginGrant(val pluginId: String, val scopes: Set<String>, val grantedAtMs: Long, val expiresAtMs: Long, val revoked: Boolean = false)
data class PluginAuditEvent(val pluginId: String, val action: String, val scope: String, val allowed: Boolean, val atMs: Long)

object PluginConsentPolicy {
    const val MAX_TTL_MS = 90L * 24L * 60L * 60L * 1000L
    fun validGrant(grant: PluginGrant, nowMs: Long): Boolean = grant.pluginId.matches(Regex("[A-Za-z0-9._-]{1,80}")) && grant.scopes.isNotEmpty() && grant.scopes.all { it.matches(Regex("[A-Za-z0-9._:-]{1,80}")) } && grant.grantedAtMs > 0L && grant.expiresAtMs > grant.grantedAtMs && grant.expiresAtMs - grant.grantedAtMs <= MAX_TTL_MS && nowMs in grant.grantedAtMs until grant.expiresAtMs && !grant.revoked
    fun canInvoke(grant: PluginGrant?, pluginId: String, requestedScope: String, nowMs: Long): Boolean = grant != null && grant.pluginId == pluginId && requestedScope.isNotBlank() && validGrant(grant, nowMs) && requestedScope in grant.scopes
    fun revoke(grant: PluginGrant): PluginGrant = grant.copy(revoked = true)
    fun trimAudit(events: List<PluginAuditEvent>, limit: Int = 500): List<PluginAuditEvent> = events.takeLast(limit.coerceIn(1, 2_000))
}
