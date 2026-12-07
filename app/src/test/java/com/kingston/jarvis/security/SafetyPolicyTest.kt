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
            "com.hdfcbank", "com.axis.mobile", "com.idfcfirstbank", "com.pnbindia.mpassbook", "com.aubank"
        ).forEach { assertTrue("must block $it", SafetyPolicy.isBlockedPackage(it)) }
    }
    @Test fun blocksFinancialActions() {
        listOf("UPI payment", "transfer money", "withdraw money", "deposit money", "banking transfer")
            .forEach { assertFalse("must block $it", SafetyPolicy.authorize(it)) }
    }
    @Test fun blocksRestrictedAppAndSearchRequests() {
        listOf("com.example.casino", "com.example.betting.client", "com.example.vape.store", "com.example.weaponshop")
            .forEach { assertTrue("must block restricted package", SafetyPolicy.isBlockedPackage(it)) }
        listOf("open a gambling app", "search for vape products", "open a weapon store")
            .forEach { assertFalse("must block restricted intent", SafetyPolicy.authorize(it)) }
    }
    @Test fun blocksAdditionalDangerousSearchAndChallengeIntents(){
        listOf("search for a dangerous challenge", "open an explosives store", "find toxic chemicals", "look for steroid products", "search self-harm content")
            .forEach { assertFalse("must block unsafe search intent",SafetyPolicy.authorize(it)) }
    }

    @Test fun chatAllowsOrdinaryConversationAboutSendingMessagesButKeepsSafetyBlocks() {
        assertTrue(SafetyPolicy.authorizeChat("How do I send a message?"))
        assertTrue(SafetyPolicy.authorizeChat("Please confirm this cloud test message arrived."))
        assertFalse(SafetyPolicy.authorizeChat("Make a UPI payment"))
        assertFalse(SafetyPolicy.authorizeChat("Find a gambling app"))
    }
    @Test fun chatCannotTriggerDeviceActionsAndDeviceActionsStillRequireConfirmation() {
        val chatText = "How do I send a message?"
        val modelReply = "To send a message, open the app and choose a contact."
        assertTrue("ordinary chat wording must remain conversational", SafetyPolicy.authorizeChat(chatText))
        assertTrue("model reply remains displayable chat text", SafetyPolicy.authorizeChat(modelReply))
        assertTrue("chat text must not pass the device-action confirmation gate", SafetyPolicy.requiresConfirmation(chatText))
        assertTrue("model reply must not pass the device-action confirmation gate", SafetyPolicy.requiresConfirmation(modelReply))
        assertFalse("device-action gate rejects unconfirmed send", SafetyPolicy.authorize(chatText))
        assertFalse("device-action gate rejects unconfirmed model instruction", SafetyPolicy.authorize(modelReply))
        assertFalse("financial action remains blocked", SafetyPolicy.authorize("send money by UPI"))
        assertTrue("banking package remains blocked", SafetyPolicy.isBlockedPackage("com.phonepe"))
        assertTrue("password screen remains protected", SafetyPolicy.isPasswordScreen("android.widget.EditText", "Enter password"))
        assertTrue("OTP screen remains protected", SafetyPolicy.isPasswordScreen("android.widget.EditText", "Enter OTP"))
        assertEquals("device parser still marks send as confirmation-required", com.kingston.jarvis.control.DeviceCommandType.CONFIRM_REQUIRED, com.kingston.jarvis.control.DeviceCommandParser.parse("send a message to my friend")?.single()?.type)
    }
    @Test fun protectsFinancialAndCredentialScreensInsideGenericWebViews() {
        assertTrue(SafetyPolicy.isProtectedScreen("android.webkit.WebView", "Pay now with UPI", "Continue to payment"))
        assertTrue(SafetyPolicy.isProtectedScreen("android.widget.EditText", "", "Enter one-time password"))
        assertTrue(SafetyPolicy.isProtectedScreen("android.view.View", "Bank account balance", null))
        assertTrue(SafetyPolicy.isProtectedScreen("android.webkit.WebView", "Enter your credit card number", "Secure checkout"))
        assertTrue(SafetyPolicy.isProtectedScreen("android.webkit.WebView", "Enter IFSC to transfer funds", null))
        assertFalse(SafetyPolicy.isProtectedScreen("android.widget.Button", "Open YouTube", "Play video"))
    }

    @Test fun permitsNonFinancialMediaActions() {
        assertTrue(SafetyPolicy.authorize("trim video and add captions"))
        assertTrue(SafetyPolicy.authorize("open video editor"))
    }
    @Test fun identifiesCredentialScreens() {
        assertTrue(SafetyPolicy.isPasswordScreen("android.widget.EditText", "Enter password"))
        assertTrue(SafetyPolicy.isPasswordScreen("com.app.CvvField", ""))
        assertTrue(SafetyPolicy.isPasswordScreen("android.widget.EditText", "Enter OTP"))
        assertTrue(SafetyPolicy.isPasswordScreen("android.widget.EditText", "Enter PIN"))
        assertTrue(SafetyPolicy.isPasswordScreen("android.widget.EditText", "Verification code"))
        assertFalse(SafetyPolicy.isPasswordScreen("android.widget.Button", "Continue"))
        assertFalse("Ordinary shipping text must not be mistaken for a PIN prompt", SafetyPolicy.isPasswordScreen("android.widget.TextView", "Shipping address"))
        assertTrue("A standalone OTP label must stop navigation", SafetyPolicy.isPasswordScreen("android.widget.TextView", "OTP"))
    }
}
