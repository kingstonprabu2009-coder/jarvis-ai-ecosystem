package com.kingston.jarvis.search

import java.security.MessageDigest

/** Mirrors the conservative metadata, SPDX, PII and quality gate in daily_collect.py. */
object SearchSafetyPolicy {
    val allowedLicenses=setOf("mit","apache-2.0","bsd-2-clause","bsd-3-clause","cc0-1.0","cc-by-4.0","cc-by-sa-4.0","isc","unlicense","mpl-2.0")
    private val email=Regex("\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b",RegexOption.IGNORE_CASE)
    private val phone=Regex("(?<!\\d)(?:\\+?\\d[\\d .()\\-]{8,}\\d)(?!\\d)")
    private val handle=Regex("(?<!\\w)@[A-Za-z0-9_]{2,}")
    private val secret=Regex("(?i)(?:api[_-]?key|access[_-]?token|secret|password|otp|one.time.code)\\s*[:=]\\s*\\S+")
    private val address=Regex("(?i)\\b(?:door\\s*no|house\\s*no|street|road|salai|nagar|pin\\s*code|postal\\s*code|address)\\s*[:#-]?")
    private val namedPersonal=Regex("(?i)\\b(?:full\\s*name|person\\s*name|customer\\s*name|my\\s*name|பெயர்)\\s*[:=-]")
    private val forbidden=Regex("(?i)\\b(?:otp|one.time.password|bank|banking|password|passcode|pin|cvv|credit.card|debit.card|account.number|phone.number|contacts?|contact.list|messages?|sms|inbox)\\b")
    fun normalizeLicense(raw:String):String {val v=raw.trim().lowercase();return when(v){"bsd 3-clause"->"bsd-3-clause";"bsd 2-clause"->"bsd-2-clause";"cc by 4.0"->"cc-by-4.0";"cc by-sa 4.0"->"cc-by-sa-4.0";"cc0","cc0: public domain"->"cc0-1.0";"apache license 2.0"->"apache-2.0";else->v}}
    fun clean(value:String,max:Int=1200):String? {val text=value.replace(Regex("<[^>]*>")," ").replace(Regex("\\s+")," ").trim().take(max);if(text.isBlank()||email.containsMatchIn(text)||phone.containsMatchIn(text)||handle.containsMatchIn(text)||secret.containsMatchIn(text)||forbidden.containsMatchIn(text)||address.containsMatchIn(text)||namedPersonal.containsMatchIn(text))return null;return text}
    fun accept(title:String,description:String,license:String,url:String):Boolean {val lic=normalizeLicense(license);val t=clean(title,180)?:return false;val d=clean(description)?:return false;if(lic !in allowedLicenses||!url.startsWith("https://"))return false;if(t.length<3||!Regex("[A-Za-z0-9\\u0B80-\\u0BFF]").containsMatchIn(t))return false;val combined=(t+" "+d).lowercase();if(listOf("lorem ipsum","click here to download","casino spam").any{combined.contains(it)})return false;return d.split(Regex("\\s+")).size<12||d.lowercase().split(Regex("\\s+")).toSet().size>3}
    fun sanitize(item:SearchItem,allowTransientRss:Boolean=false):SearchItem? {
        val title=clean(item.title,180)?:return null
        val description=clean(item.description)?:return null
        val url=item.url.takeIf{it.startsWith("https://")}?:return null
        val license=normalizeLicense(item.license)
        val transientRss=allowTransientRss&&item.provider=="RSS news"&&license=="metadata-only"
        if(!transientRss&&!accept(title,description,license,url))return null
        return item.copy(title=title,description=description,url=url,license=license)
    }
    fun stableId(provider:String,sourceId:String)=MessageDigest.getInstance("SHA-256").digest((provider+":"+sourceId).lowercase().toByteArray()).joinToString(""){"%02x".format(it)}
    fun safeTopic(topic:String):String? {if(topic.length>80)return null;val clean=clean(topic,80)?.trim()?.takeIf{it.length>=2}?:return null;if(forbidden.containsMatchIn(clean))return null;return clean}
}
