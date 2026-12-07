package com.kingston.jarvis.search

import org.junit.Assert.*
import org.junit.Test

class SearchSafetyPolicyTest {
    @Test fun onlyAllowlistedOpenLicensesAreAccepted(){
        assertTrue(SearchSafetyPolicy.accept("Open Android toolkit","A useful library for Android developers.","Apache-2.0","https://github.com/example/toolkit"))
        assertFalse(SearchSafetyPolicy.accept("Open Android toolkit","A useful library for Android developers.","unknown","https://github.com/example/toolkit"))
    }
    @Test fun personalAndCredentialDataAreRejected(){
        assertNull(SearchSafetyPolicy.clean("Contact admin@example.com for access"))
        assertNull(SearchSafetyPolicy.safeTopic("search bank account"))
        assertNull(SearchSafetyPolicy.safeTopic("OTP messages contacts"))
    }
}
