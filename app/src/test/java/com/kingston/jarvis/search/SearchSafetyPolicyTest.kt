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
    @Test fun rssMetadataIsTransientAndCannotEnterApprovedOpenLicenseStaging() {
        val rss = SearchItem("rss-1", "RSS news", "Public AI research update", "A public headline with enough metadata to display safely.", "https://example.test/story", "metadata-only", "AI")
        assertNotNull(SearchSafetyPolicy.sanitize(rss, allowTransientRss = true))
        assertNull(SearchSafetyPolicy.sanitize(rss, allowTransientRss = false))
    }

    @Test fun researchResultsRequireHttpsAndSafeMetadata() {
        val safe = SearchItem("id", "GitHub", "Open editor toolkit", "An open source toolkit for video editing workflows.", "https://github.com/example/editor", "MIT", "editing")
        assertNotNull(SearchSafetyPolicy.sanitize(safe))
        assertNull(SearchSafetyPolicy.sanitize(safe.copy(url = "http://github.com/example/editor")))
        assertNull(SearchSafetyPolicy.sanitize(safe.copy(description = "Contact user@example.com for access")))
    }

}
