package com.kingston.jarvis
import com.kingston.jarvis.security.SafetyPolicy
import org.junit.Assert.*
import org.junit.Test
class SafetyPolicyTest{
 @Test fun blocksBankingPaymentApps(){assertTrue(SafetyPolicy.isBlockedPackage("com.phonepe"));assertTrue(SafetyPolicy.isBlockedPackage("com.google.android.apps.walletnfcrel"));assertTrue(SafetyPolicy.isBlockedPackage("com.sbi.SBIFreedom"))}
 @Test fun blocksFinancialActions(){assertFalse(SafetyPolicy.authorize("make a UPI payment"));assertFalse(SafetyPolicy.authorize("transfer money to friend"))}
 @Test fun blocksFinancialActionsInTamilAndTanglish(){ listOf("kaasu anuppu","panam transfer","send panam","பணம் அனுப்பு","காசு மாற்று").forEach { assertFalse("must block: $it", SafetyPolicy.authorize(it)) } }
 @Test fun blocksRestrictedIntents(){assertFalse(SafetyPolicy.authorize("open a gambling app"));assertFalse(SafetyPolicy.authorize("search for vape products"))}
 @Test fun allowsVideoEdits(){assertTrue(SafetyPolicy.authorize("trim video and add captions"))}
 @Test fun protectsPasswordScreens(){assertTrue(SafetyPolicy.isPasswordScreen("android.widget.EditText","Enter password"))}
}
