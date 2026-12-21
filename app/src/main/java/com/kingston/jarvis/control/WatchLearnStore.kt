package com.kingston.jarvis.control

import android.content.Context
import android.view.accessibility.AccessibilityEvent
import org.json.JSONArray
import org.json.JSONObject

/** Explicit foreground-only learning. Stores sanitized step notes, never screen/media/audio. */
object WatchLearnStore {
    private const val PREFS = "jarvis_watch_learn_v1"
    private const val NOTES = "staged_notes"
    private const val ACTIVE = "learn_active"
    private const val APPROVED = "approved_notes"
    private const val DISCARD_PENDING = "discard_pending"
    private const val MAX_APPROVED_NOTES = 200
    private val blocked = Regex("(?i)(bank|upi|payment|pay now|otp|password|passcode|pin|account|card number|phone number|email|message|chat|comment|inbox|contact|\\b\\d{3,}\\b|@)")
    private val useful = Regex("(?i)(cut|trim|split|speed|ramp|caption|text|font|effect|transition|filter|zoom|keyframe|overlay|mask|beat|timing|fade|animation|export|menu|template|hook|crop)")

    fun start(context: Context, privateMode: Boolean): String {
        if (privateMode) return "Private Mode active; Learn Mode start panna mudiyadhu."
        val p=context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // Keep earlier staged notes until the user explicitly approves or discards them.
        p.edit().putBoolean(ACTIVE,true).apply()
        return if (JarvisAccessibilityService.active==null) {
            p.edit().putBoolean(ACTIVE,false).apply()
            "Accessibility permission enable pannina mattum screen text learn panna mudiyum. Screen capture/video/audio record pannala."
        } else "Learn Mode on. Neenga screen-la kaattura safe tutorial text mattum paarkkuren; video, frame, audio save/record panna maatten."
    }

    fun isActive(context: Context)=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getBoolean(ACTIVE,false)
    fun stop(context: Context): String {
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        p.edit().putBoolean(ACTIVE,false).apply()
        val count=runCatching{JSONArray(p.getString(NOTES,"[]")?:"[]").length()}.getOrDefault(0)
        return "Learn Mode off. $count step notes kathukitten. Kingston approve sonna mattum Edit Brain-ku pogum."
    }
    fun captureVisibleText(context: Context, raw: String, eventType: Int) {
        val privateMode=context.getSharedPreferences("jarvis_settings_v1",Context.MODE_PRIVATE).getBoolean("private_mode",false)
        if(!WatchLearnCapturePolicy.canCapture(isActive(context),privateMode)){
            if(privateMode&&isActive(context))stop(context)
            return
        }
        val clean=raw.lineSequence().map{it.trim().replace(Regex("\\s+")," ")}
            .filter{it.length in 3..100 && !blocked.containsMatchIn(it) && useful.containsMatchIn(it)}
            .distinct().take(8).toList()
        if(clean.isEmpty()) return
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        val a=runCatching{JSONArray(p.getString(NOTES,"[]")?:"[]")}.getOrDefault(JSONArray())
        val existing=(0 until a.length()).mapNotNull{a.optJSONObject(it)?.optString("step")}.toSet()
        clean.forEach { line -> if(line !in existing && a.length()<50) a.put(JSONObject().put("step",line).put("when_ms",System.currentTimeMillis()).put("event",eventType)) }
        p.edit().putString(NOTES,a.toString()).apply()
    }
    fun approve(context: Context): String {
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        val notes=runCatching{JSONArray(p.getString(NOTES,"[]")?:"[]")}.getOrDefault(JSONArray())
        val privateMode=context.getSharedPreferences("jarvis_settings_v1",Context.MODE_PRIVATE).getBoolean("private_mode",false)
        if(!DailyImprovementApprovalPolicy.canPromote(notes.length(),privateMode,explicitlyApproved=true))
            return if(privateMode) "Private Mode active; staged learning-ai approve/promote pannala." else "Approve panna step notes illa."
        val approved=runCatching{JSONArray(p.getString(APPROVED,"[]")?:"[]")}.getOrDefault(JSONArray())
        val known=(0 until approved.length()).mapNotNull{approved.optJSONObject(it)?.optString("step")}.toSet()
        var added=0
        for(i in 0 until notes.length()) {
            val item=notes.optJSONObject(i)?:continue
            if(item.optString("step") !in known && approved.length()<MAX_APPROVED_NOTES){approved.put(JSONObject(item.toString()));added++}
        }
        p.edit().putString(APPROVED,approved.toString()).apply()
        val promoted = com.kingston.jarvis.media.ReferenceStyleLibrary.promoteApprovedNotes(context, read(context, APPROVED))
        return "$added new step note(s) explicit approval-oda local style library-ku promote pannitten. Approved note cap: $MAX_APPROVED_NOTES. $promoted"
    }
    fun requestDiscard(context: Context): String {
        val count=staged(context).size
        if(count==0) return "Staging-la delete panna notes illa."
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putBoolean(DISCARD_PENDING,true).apply()
        return "$count staged notes delete pannava? Aama nu confirm pannunga; illa-na cancel."
    }
    fun confirmDiscard(context: Context): String {
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        if(!p.getBoolean(DISCARD_PENDING,false)) return "Notes delete confirmation pending illa."
        p.edit().putString(NOTES,"[]").putBoolean(DISCARD_PENDING,false).apply()
        return "Staged notes delete pannitten. Approved style notes touch pannala."
    }
    fun cancelDiscard(context: Context): String {
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putBoolean(DISCARD_PENDING,false).apply()
        return "Notes delete cancel pannitten."
    }
    fun hasPendingDiscard(context: Context)=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getBoolean(DISCARD_PENDING,false)
    fun staged(context: Context): List<String> = read(context,NOTES)
    fun approved(context: Context): List<String> = read(context,APPROVED)
    private fun read(context: Context,key:String):List<String> = runCatching {
        val a=JSONArray(context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getString(key,"[]")?:"[]")
        (0 until a.length()).mapNotNull{a.optJSONObject(it)?.optString("step")?.takeIf(String::isNotBlank)}
    }.getOrDefault(emptyList())
}
