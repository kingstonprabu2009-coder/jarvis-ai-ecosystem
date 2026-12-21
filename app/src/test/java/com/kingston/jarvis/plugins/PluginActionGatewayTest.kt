package com.kingston.jarvis.plugins

import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify

class PluginActionGatewayTest {
    private val request = PluginActionGateway.Request("calendar", "read_events", "calendar.read")

    @Test fun actionRequiresStoreAuthorizationAndNeverExecutesWhenDenied() {
        val store = Mockito.mock(PluginConsentStore::class.java)
        Mockito.`when`(store.authorize("calendar", "read_events", "calendar.read")).thenReturn(false)
        var executed = false
        val result = PluginActionGateway(store).execute(request, { true }) { executed = true }
        assertEquals(PluginActionGateway.Result.Denied, result)
        assertFalse(executed)
        verify(store, times(1)).authorize("calendar", "read_events", "calendar.read")
    }

    @Test fun actionRequiresExplicitPerActionConfirmationAndAuditsCancel() {
        val store = Mockito.mock(PluginConsentStore::class.java)
        Mockito.`when`(store.authorize("calendar", "read_events", "calendar.read")).thenReturn(true)
        var executed = false
        val result = PluginActionGateway(store).execute(request, { false }) { executed = true }
        assertEquals(PluginActionGateway.Result.Cancelled, result)
        assertFalse(executed)
        verify(store).authorize("calendar", "read_events", "calendar.read")
        verify(store).recordOutcome("calendar", "read_events:CANCELLED", "calendar.read", false)
    }

    @Test fun actionRechecksConsentAfterConfirmationBeforeExecution() {
        val store = Mockito.mock(PluginConsentStore::class.java)
        Mockito.`when`(store.authorize("calendar", "read_events", "calendar.read")).thenReturn(true, false)
        var executed = false
        val result = PluginActionGateway(store).execute(request, { true }) { executed = true }
        assertEquals(PluginActionGateway.Result.Denied, result)
        assertFalse(executed)
        verify(store, times(2)).authorize("calendar", "read_events", "calendar.read")
    }

    @Test fun confirmedActionExecutesOnlyAfterTwoStoreAuthorizationChecks() {
        val store = Mockito.mock(PluginConsentStore::class.java)
        Mockito.`when`(store.authorize("calendar", "read_events", "calendar.read")).thenReturn(true)
        val result = PluginActionGateway(store).execute(request, { true }) { "done" }
        assertEquals(PluginActionGateway.Result.Executed("done"), result)
        verify(store, times(2)).authorize("calendar", "read_events", "calendar.read")
    }

    @Test fun malformedPluginIdIsRejectedBeforeAuthorizationOrExecution() {
        val store = Mockito.mock(PluginConsentStore::class.java)
        var executed = false
        val bad = request.copy(pluginId = "../calendar")
        val result = PluginActionGateway(store).execute(bad, { true }) { executed = true }
        assertEquals(PluginActionGateway.Result.Denied, result)
        assertFalse(executed)
        verify(store, never()).authorize(Mockito.anyString(), Mockito.anyString(), Mockito.anyString())
    }

    @Test fun confirmationFailureIsFailClosed() {
        val store = Mockito.mock(PluginConsentStore::class.java)
        Mockito.`when`(store.authorize("calendar", "read_events", "calendar.read")).thenReturn(true)
        var executed = false
        val result = PluginActionGateway(store).execute(request, { error("dialog unavailable") }) { executed = true }
        assertEquals(PluginActionGateway.Result.Cancelled, result)
        assertFalse(executed)
        verify(store).recordOutcome("calendar", "read_events:CANCELLED", "calendar.read", false)
    }

    @Test fun executionFailureIsAuditedAndPropagated() {
        val store = Mockito.mock(PluginConsentStore::class.java)
        Mockito.`when`(store.authorize("calendar", "read_events", "calendar.read")).thenReturn(true)
        val failure = IllegalStateException("mock failure")
        val thrown = try {
            PluginActionGateway(store).execute(request, { true }) { throw failure }
            null
        } catch (error: IllegalStateException) { error }
        assertSame(failure, thrown)
        verify(store).recordOutcome("calendar", "read_events:FAILED", "calendar.read", false)
    }

    @Test fun malformedScopeIsRejectedBeforeAuthorizationOrExecution() {
        val store = Mockito.mock(PluginConsentStore::class.java)
        var executed = false
        val result = PluginActionGateway(store).execute(request.copy(scope = "../calendar.read"), { true }) {
            executed = true
        }
        assertEquals(PluginActionGateway.Result.Denied, result)
        assertFalse(executed)
        verify(store, never()).authorize(Mockito.anyString(), Mockito.anyString(), Mockito.anyString())
    }
}
