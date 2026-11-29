package com.kingston.jarvis.security
object SafetyPolicy {
    private val blocked = listOf("com.google.android.apps.wallet","com.google.android.apps.walletnfcrel","com.google.android.apps.nbu.paisa.user","com.phonepe","com.paytm","net.one97.paytm","com.paypal.android.p2pmobile","com.sbi","com.icicibank","com.hdfcbank","com.axis.mobile","com.kotak Mahindra.mobilebanking","com.kotak.bank","com.federalbank.mobile.android","com.canarabank.mobility","com.bankofbaroda.mconnect","com.idbibank")
    private val financial = Regex("\\b(pay|payment|upi|banking|transfer money|send money|withdraw|deposit money)\\b", RegexOption.IGNORE_CASE)
    fun isBlockedPackage(packageName: String?): Boolean {
        val p=packageName?.lowercase()?.trim().orEmpty()
        return blocked.any { p==it || p.startsWith("$it.") }
    }
    fun isPasswordScreen(className: CharSequence?, text: CharSequence?): Boolean {
        val c=className?.toString()?.lowercase().orEmpty(); val t=text?.toString()?.lowercase().orEmpty()
        return c.contains("password") || c.contains("cvv") || t.contains("enter password") || t.contains("passcode") || t.contains("cvv")
    }
    fun authorize(action:String,packageName:String?=null)=!isBlockedPackage(packageName) && !financial.containsMatchIn(action)
}
