package com.kingston.jarvis.plugins

import org.junit.Assert.*
import org.junit.Test

class PluginConsentPolicyTest {
    private val grant = PluginGrant("calendar", setOf("calendar.read"), 100L, 200L)
    @Test fun requiresExactPluginAndScopeAndUnexpiredConsent() {
        assertTrue(PluginConsentPolicy.canInvoke(grant, "calendar", "calendar.read", 150L))
        assertFalse(PluginConsentPolicy.canInvoke(grant, "calendar", "calendar.write", 150L))
        assertFalse(PluginConsentPolicy.canInvoke(grant, "other", "calendar.read", 150L))
        assertFalse(PluginConsentPolicy.canInvoke(grant, "calendar", "calendar.read", 200L))
        assertFalse(PluginConsentPolicy.validGrant(grant.copy(pluginId="../calendar"), 150L))
        assertFalse(PluginConsentPolicy.validGrant(grant.copy(expiresAtMs=grant.grantedAtMs+PluginConsentPolicy.MAX_TTL_MS+1), 150L))
    }
    @Test fun revokeAndAuditRetentionAreBounded() {
        assertFalse(PluginConsentPolicy.canInvoke(PluginConsentPolicy.revoke(grant), "calendar", "calendar.read", 150L))
        val events = (1..700).map { PluginAuditEvent("p", "read", "scope", true, it.toLong()) }
        assertEquals(500, PluginConsentPolicy.trimAudit(events).size)
        assertEquals(201L, PluginConsentPolicy.trimAudit(events).first().atMs)
    }
    @Test fun expiredConsentIsDeniedAtExactExpiryBoundary() {
        assertTrue(PluginConsentPolicy.canInvoke(grant, "calendar", "calendar.read", 199L))
        assertFalse(PluginConsentPolicy.canInvoke(grant, "calendar", "calendar.read", 200L))
        assertFalse(PluginConsentPolicy.canInvoke(grant, "calendar", "calendar.read", 201L))
    }

    @Test fun revokedConsentIsDeniedEvenBeforeOriginalExpiry() {
        val revoked = PluginConsentPolicy.revoke(grant)
        assertTrue(grant.expiresAtMs > 150L)
        assertFalse(PluginConsentPolicy.canInvoke(revoked, "calendar", "calendar.read", 150L))
    }

}
