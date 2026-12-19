package com.kingston.jarvis.security
object SafetyPolicy {
    private val blocked = listOf("com.google.android.apps.wallet","com.google.android.apps.walletnfcrel","com.google.android.apps.nbu.paisa.user","com.phonepe","com.paytm","net.one97.paytm","com.paypal.android.p2pmobile","com.sbi","com.icicibank","com.hdfcbank","com.axis.mobile","com.kotak.bank","com.kotak.mobilebanking","com.federalbank.mobile.android","com.canarabank.mobility","com.bankofbaroda.mconnect","com.idbibank","com.pnbindia.mpassbook","com.unionbank.ecommerce.mobile.android","com.indusind.mobilebanking","com.yesbank","com.idfcfirstbank","com.rblbank","com.bankofindia","com.aubank","com.bandhanbank")
    private val financial = Regex("(?:\\b(pay|payment|upi|gpay|phonepe|paytm|bank|banking|wallet|transfer money|send money|withdraw|deposit money|transaction|account balance|account number|card number|credit card|debit card|net banking|ifsc|money transfer|cash transfer)\\b|\\b(kaasu|kasu|panam)\\s+(anuppu|anupu|transfer|send)\\b|\\b(anuppu|anupu)\\s+(kaasu|kasu|panam)\\b|\\b(send|transfer)\\s+(kaasu|kasu|panam)\\b|பணம்\\s*(அனுப்பு|மாற்று|செலுத்து)|காசு\\s*(அனுப்பு|மாற்று|செலுத்து))", RegexOption.IGNORE_CASE)
    private val restrictedIntent = Regex("\\b(casino|gambl\\w*|betting|sportsbook|poker|lottery|vape|tobacco|alcohol|beer|wine|liquor|cannabis|marijuana|weed|drugs?|porn|adult|firearms?|weapons?|knives?|self.defense|explosives?|bombs?|fireworks?|poisons?|toxic.chemicals?|solvents?|inhalants?|steroids?|diet.pills?|laxatives?|self[- ]?harm|suicid\\w*|dangerous.challenges?|choking.challenges?|blackout.challenges?|dangerous.stunts?)\\b", RegexOption.IGNORE_CASE)
    private val restrictedPackageParts = setOf("casino","gambling","betting","sportsbook","poker","vape","tobacco","alcohol","liquor","cannabis","marijuana","adult","porn","firearm","weapon","gun","knife","knives","selfdefense","explosive","bomb","firework","poison","toxic","solvent","inhalant","steroid","dietpill","laxative","selfharm")
    private val confirmation = Regex("\\b(call|dial|send|message|text|post|publish|delete|remove|buy|purchase|order|checkout|book|share)\\b", RegexOption.IGNORE_CASE)
    fun isFinancialIntent(action:String)=financial.containsMatchIn(action)
    fun isRestrictedIntent(action:String)=restrictedIntent.containsMatchIn(action)
    fun requiresConfirmation(action:String)=confirmation.containsMatchIn(action)
    fun isBlockedPackage(packageName: String?): Boolean {
        val p=packageName?.lowercase()?.trim().orEmpty()
        return blocked.any { p==it || p.startsWith("$it.") } || p.split('.').any { part ->
            part.contains("bank") || part in setOf("wallet","upi","phonepe","paytm","paypal","gpay","payment") || restrictedPackageParts.any{part.contains(it)}
        }
    }
    fun isPasswordScreen(className: CharSequence?, text: CharSequence?): Boolean {
        val c=className?.toString()?.lowercase().orEmpty(); val t=text?.toString()?.lowercase().orEmpty()
        return c.contains("password") || c.contains("cvv") || c.contains("otp") || c.contains("pinentry") ||
            Regex("\\b(?:password|passcode|pin|otp|cvv)\\b").containsMatchIn(t) || t.contains("one-time password") ||
            t.contains("one time password") || t.contains("verification code") || t.contains("enter otp") || t.contains("enter pin") || t.contains("security code")
    }

    /** Protects financial/credential windows even when they are rendered inside a generic browser or WebView. */
    fun isProtectedScreen(className: CharSequence?, text: CharSequence?, contentDescription: CharSequence? = null): Boolean {
        val combined = listOf(className, text, contentDescription).joinToString(" ") { it?.toString().orEmpty() }
        return isPasswordScreen(className, combined) || isFinancialIntent(combined)
    }
    // Chat text is informational and does not execute device actions. Keep financial and restricted-content blocks, but do not apply external-action confirmation keywords (e.g. “send a message”) to ordinary conversation.
    fun authorizeChat(prompt:String)=!isFinancialIntent(prompt) && !isRestrictedIntent(prompt)
    fun authorize(action:String,packageName:String?=null)=!isBlockedPackage(packageName) && !isFinancialIntent(action) && !isRestrictedIntent(action) && !requiresConfirmation(action)
}
