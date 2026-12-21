package com.kingston.jarvis.brain

import org.junit.Assert.*
import org.junit.Test

class CloudSessionPolicyTest {
    @Test fun onlyHttpsOriginsWithoutCredentialsOrFragmentsAreAccepted() {
        assertTrue(CloudSessionPolicy.validEndpoint("https://example.workers.dev"))
        assertFalse(CloudSessionPolicy.validEndpoint("http://example.com"))
        assertFalse(CloudSessionPolicy.validEndpoint("https://user:pass@example.com"))
        assertFalse(CloudSessionPolicy.validEndpoint("https://example.com/#token"))
        assertFalse(CloudSessionPolicy.validEndpoint("https://example.com/api?token=secret"))
        assertFalse(CloudSessionPolicy.validEndpoint("not a url"))
    }
    @Test fun sessionExpiryMustBeFiniteAndWithinNinetyDays() {
        assertEquals(61_000L, CloudSessionPolicy.expiryAt(1_000L, 60L))
        assertNull(CloudSessionPolicy.expiryAt(1_000L, 59L))
        assertNull(CloudSessionPolicy.expiryAt(1_000L, CloudSessionPolicy.MAX_SESSION_TTL_SECONDS + 1))
        assertNull(CloudSessionPolicy.expiryAt(Long.MAX_VALUE - 1, 60L))
    }
    @Test fun localAccountStoresAreIsolatedByEndpointAndUser() {
        val first=CloudSessionPolicy.accountNamespace("https://one.workers.dev",42L)
        assertEquals(first,CloudSessionPolicy.accountNamespace("https://one.workers.dev/",42L))
        assertNotEquals(first,CloudSessionPolicy.accountNamespace("https://two.workers.dev",42L))
        assertNotEquals(first,CloudSessionPolicy.accountNamespace("https://one.workers.dev",43L))
        assertEquals("guest",CloudSessionPolicy.accountNamespace("https://one.workers.dev",0L))
    }
    @Test fun cancelledRequestGenerationsCannotDeliverLateResponses() {
        assertTrue(RequestGenerationPolicy.isCurrent(7L,7L))
        assertFalse(RequestGenerationPolicy.isCurrent(7L,8L))
    }
    @Test fun expiredOrLegacySessionsAreRejected() {
        assertTrue(CloudSessionPolicy.isSessionValid("token", 2_000L, 1_000L))
        assertFalse(CloudSessionPolicy.isSessionValid("token", 1_000L, 1_000L))
        assertFalse(CloudSessionPolicy.isSessionValid("", 2_000L, 1_000L))
        assertFalse(CloudSessionPolicy.isSessionValid("token", 0L, 1_000L))
    }
    @Test fun accountSwitchCreatesDifferentConsentNamespace() {
        val firstAccount = CloudSessionPolicy.accountNamespace("https://one.workers.dev", 42L)
        val secondAccount = CloudSessionPolicy.accountNamespace("https://one.workers.dev", 43L)
        assertNotEquals(firstAccount, secondAccount)
        assertEquals("guest", CloudSessionPolicy.accountNamespace("https://one.workers.dev", 0L))
    }

    @Test fun logoutOrExpiryStateCannotReuseAnExpiredBearerSession() {
        assertFalse(CloudSessionPolicy.isSessionValid("old-token", 1_000L, 1_000L))
        assertFalse(CloudSessionPolicy.isSessionValid("old-token", 999L, 1_000L))
        assertTrue(CloudSessionPolicy.isSessionValid("new-token", 2_000L, 1_000L))
    }

}
