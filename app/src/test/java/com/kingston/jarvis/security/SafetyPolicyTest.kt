package com.kingston.jarvis.security

import org.junit.Assert.*
import org.junit.Test

class SafetyPolicyTest {
    @Test fun blocksIndianPaymentApps() {
        listOf(
            "com.phonepe", "com.phonepe.app", "com.paytm",
            "com.google.android.apps.nbu.paisa.user",
            "com.google.android.apps.walletnfcrel",
            "com.sbi.SBIFreedom", "com.icicibank",
            "com.hdfcbank", "com.axis.mobile"
        ).forEach { assertTrue("must block $it", SafetyPolicy.isBlockedPackage(it)) }
    }
    @Test fun blocksFinancialActions() {
        listOf("UPI payment", "transfer money", "withdraw money", "deposit money", "banking transfer")
            .forEach { assertFalse("must block $it", SafetyPolicy.authorize(it)) }
    }
    @Test fun permitsNonFinancialMediaActions() {
        assertTrue(SafetyPolicy.authorize("trim video and add captions"))
        assertTrue(SafetyPolicy.authorize("open video editor"))
    }
    @Test fun identifiesCredentialScreens() {
        assertTrue(SafetyPolicy.isPasswordScreen("android.widget.EditText", "Enter password"))
        assertTrue(SafetyPolicy.isPasswordScreen("com.app.CvvField", ""))
        assertFalse(SafetyPolicy.isPasswordScreen("android.widget.Button", "Continue"))
    }
}
