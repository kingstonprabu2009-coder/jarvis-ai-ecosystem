package com.kingston.jarvis.control

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Versioned allow-list backup. No tokens, accounts, logs, contacts, media, or private-mode data. */
object LocalBackupStore {
    const val VERSION = 1
    private const val SAFETY_PREFS = "jarvis_restore_safety_v1"
    private const val SAFETY_KEY = "pre_restore_backup"
    private val sensitive = Regex("(?i)(api.?key|token|secret|password|passwd|otp|contact|phone|number|message|comment|activity|log|upi|bank|account|card|private)")
    private val sensitiveText = Regex("(?i)(bank|upi|payment|otp|password|passcode|contact|phone|email|message|comment|inbox|@|\\b\\d{4,}\\b)")

    fun create(context: Context): String {
        val app=context.applicationContext
        if(app.getSharedPreferences("jarvis_settings_v1",0).getBoolean("private_mode",false))
            throw IllegalStateException("Private Mode active; backup create pannala.")
        val corrections=JSONArray()
        TamilCorrectionMemory.entries().filterNot{ sensitiveText.containsMatchIn(it.first)||sensitiveText.containsMatchIn(it.second) }.forEach{(heard,intended)->corrections.put(JSONObject().put("heard",heard).put("intended",intended))}
        val styles=app.getSharedPreferences("jarvis_reference_style_library_v1",0)
        val templates=JSONObject(styles.getString("templates","{}")?:"{}")
        val safeTemplates=JSONObject();val keys=templates.keys()
        while(keys.hasNext()){val key=keys.next();if(!sensitive.containsMatchIn(key)){val raw=templates.optJSONObject(key)?:continue;val profile=runCatching{JSONObject(raw.optString("profile","{}"))}.getOrDefault(JSONObject());if(!profile.toString().contains(sensitiveText))safeTemplates.put(key,raw)}}
        val learned=app.getSharedPreferences("jarvis_watch_learn_v1",0).getString("approved_notes","[]")?:"[]"
        val approved=JSONArray();val source=JSONArray(learned)
        for(i in 0 until source.length()){val row=source.optJSONObject(i)?:continue;val step=row.optString("step");if(step.isNotBlank()&&!sensitiveText.containsMatchIn(step))approved.put(JSONObject().put("step",step))}
        val daily=app.getSharedPreferences("jarvis_daily_commands_v1",0)
        val notes=JSONArray();val noteSource=runCatching{JSONArray(daily.getString("notes","[]")?:"[]")}.getOrDefault(JSONArray())
        for(i in 0 until noteSource.length()){val row=noteSource.optJSONObject(i)?:continue;val value=row.optString("text");if(value.isNotBlank()&&!sensitiveText.containsMatchIn(value))notes.put(JSONObject().put("text",value).put("created",row.optLong("created",0L)))}
        val settings=app.getSharedPreferences("jarvis_settings_v1",0)
        val voice=app.getSharedPreferences("jarvis_voice_prefs_v1",0)
        val search=app.getSharedPreferences("jarvis_search_v1",0)
        val data=JSONObject()
            .put("corrections",corrections)
            .put("style_templates",safeTemplates)
            .put("approved_learned_notes",approved)
            .put("notes_todos",notes)
            .put("settings",JSONObject().put("theme",settings.getString("theme","Dark")).put("animation",settings.getString("animation","High")))
            .put("voice",JSONObject().put("speech_speed",voice.getFloat("speech_speed",1f).toDouble()).put("speech_gain",voice.getFloat("speech_gain",1f).toDouble()))
            .put("night_search_topics",JSONArray(SearchStoreTopics.read(app)))
        val backup=JSONObject().put("format","jarvis-local-backup").put("version",VERSION).put("created_at",System.currentTimeMillis()).put("data",data)
        validate(backup.toString())
        return backup.toString(2)
    }

    fun validate(raw:String):JSONObject {
        val root=runCatching{JSONObject(raw)}.getOrElse{throw IllegalArgumentException("Idhu JARVIS backup illa.")}
        if(root.optString("format")!="jarvis-local-backup")throw IllegalArgumentException("Idhu JARVIS backup illa.")
        val version=root.optInt("version",-1)
        if(version !in 1..VERSION)throw IllegalArgumentException("Idhu JARVIS backup illa.")
        val data=root.optJSONObject("data")?:throw IllegalArgumentException("Idhu JARVIS backup illa.")
        if(containsForbiddenKey(data))throw IllegalArgumentException("Idhu JARVIS backup illa.")
        return root
    }

    fun restore(context:Context,raw:String):String {
        val app=context.applicationContext
        if(app.getSharedPreferences("jarvis_settings_v1",0).getBoolean("private_mode",false))return "Private Mode active; restore pannala."
        val incoming=validate(raw).getJSONObject("data")
        val safety=create(app)
        app.getSharedPreferences(SAFETY_PREFS,0).edit().putString(SAFETY_KEY,safety).commit()
        val corrections=incoming.optJSONArray("corrections")?:JSONArray()
        val correctionPrefs=app.getSharedPreferences("jarvis_tamil_correction_memory_v1",0)
        correctionPrefs.edit().putString("phrase_pairs",corrections.toString()).commit()
        val stylePrefs=app.getSharedPreferences("jarvis_reference_style_library_v1",0)
        stylePrefs.edit().putString("templates",incoming.optJSONObject("style_templates")?.toString()?:"{}").remove("pending_delete").commit()
        val approved=incoming.optJSONArray("approved_learned_notes")?:JSONArray()
        val approvedRows=JSONArray();for(i in 0 until approved.length()){val step=approved.optJSONObject(i)?.optString("step")?:continue;if(step.isNotBlank())approvedRows.put(JSONObject().put("step",step))}
        app.getSharedPreferences("jarvis_watch_learn_v1",0).edit().putString("approved_notes",approvedRows.toString()).putString("staged_notes","[]").putBoolean("learn_active",false).putBoolean("discard_pending",false).commit()
        val notes=incoming.optJSONArray("notes_todos")?:JSONArray()
        val safeNotes=JSONArray();for(i in 0 until notes.length()){val row=notes.optJSONObject(i)?:continue;val value=row.optString("text");if(value.isNotBlank()&&!sensitiveText.containsMatchIn(value))safeNotes.put(JSONObject().put("text",value).put("created",row.optLong("created",0L)))}
        app.getSharedPreferences("jarvis_daily_commands_v1",0).edit().putString("notes",safeNotes.toString()).remove("pending_action").remove("pending_number").remove("pending_text").remove("contact_candidates").commit()
        val settings=incoming.optJSONObject("settings")?:JSONObject()
        app.getSharedPreferences("jarvis_settings_v1",0).edit().putString("theme",settings.optString("theme","Dark")).putString("animation",settings.optString("animation","High")).commit()
        val voice=incoming.optJSONObject("voice")?:JSONObject()
        app.getSharedPreferences("jarvis_voice_prefs_v1",0).edit().putFloat("speech_speed",voice.optDouble("speech_speed",1.0).toFloat().coerceIn(.6f,1.6f)).putFloat("speech_gain",voice.optDouble("speech_gain",1.0).toFloat().coerceIn(.5f,2.5f)).commit()
        val topics=incoming.optJSONArray("night_search_topics")?:JSONArray()
        val topicList=(0 until topics.length()).mapNotNull{topics.optString(it).takeIf(String::isNotBlank)}
        app.getSharedPreferences("jarvis_search_v1",0).edit().putString("topics",JSONArray(topicList.take(20)).toString()).remove("topic_cursor").commit()
        return "Backup restore mudinjadhu. Restore-ku munnaadi safety copy local-ah save pannitten. Pending confirmations cancel pannitten."
    }

    fun undoRestore(context:Context):String {
        val raw=context.getSharedPreferences(SAFETY_PREFS,0).getString(SAFETY_KEY,null)?:return "Restore safety copy illa."
        context.getSharedPreferences(SAFETY_PREFS,0).edit().remove(SAFETY_KEY).commit()
        return restoreWithoutSafety(context,raw)
    }

    private fun restoreWithoutSafety(context:Context,raw:String):String {
        val root=validate(raw);val data=root.getJSONObject("data");val app=context.applicationContext
        app.getSharedPreferences("jarvis_tamil_correction_memory_v1",0).edit().putString("phrase_pairs",data.optJSONArray("corrections")?.toString()?:"[]").commit()
        app.getSharedPreferences("jarvis_reference_style_library_v1",0).edit().putString("templates",data.optJSONObject("style_templates")?.toString()?:"{}").commit()
        app.getSharedPreferences("jarvis_watch_learn_v1",0).edit().putString("approved_notes",data.optJSONArray("approved_learned_notes")?.toString()?:"[]").putString("staged_notes","[]").putBoolean("learn_active",false).commit()
        val noteRows=data.optJSONArray("notes_todos")?:JSONArray();val restoredNotes=JSONArray()
        for(i in 0 until noteRows.length()){val row=noteRows.optJSONObject(i)?:continue;val value=row.optString("text");if(value.isNotBlank()&&!sensitiveText.containsMatchIn(value))restoredNotes.put(JSONObject().put("text",value).put("created",row.optLong("created",0L)))}
        app.getSharedPreferences("jarvis_daily_commands_v1",0).edit().putString("notes",restoredNotes.toString()).remove("pending_action").remove("pending_number").remove("pending_text").remove("contact_candidates").commit()
        val st=data.optJSONObject("settings")?:JSONObject();app.getSharedPreferences("jarvis_settings_v1",0).edit().putString("theme",st.optString("theme","Dark")).putString("animation",st.optString("animation","High")).commit()
        val v=data.optJSONObject("voice")?:JSONObject();app.getSharedPreferences("jarvis_voice_prefs_v1",0).edit().putFloat("speech_speed",v.optDouble("speech_speed",1.0).toFloat()).putFloat("speech_gain",v.optDouble("speech_gain",1.0).toFloat()).commit()
        val t=data.optJSONArray("night_search_topics")?:JSONArray();app.getSharedPreferences("jarvis_search_v1",0).edit().putString("topics",t.toString()).commit()
        return "Mundhaiyaana local data safety copy restore pannitten."
    }

    private fun containsForbiddenKey(value:Any):Boolean {
        return when(value) {
            is JSONObject -> {
                val keys=value.keys()
                while(keys.hasNext()) {
                    val key=keys.next()
                    if(sensitive.containsMatchIn(key)) return true
                    val child=value.opt(key)
                    if(child!=null && containsForbiddenKey(child)) return true
                }
                false
            }
            is JSONArray -> {
                for(index in 0 until value.length()) {
                    val child=value.opt(index)
                    if(child!=null && containsForbiddenKey(child)) return true
                }
                false
            }
            else -> false
        }
    }

    private object SearchStoreTopics { fun read(context:Context):List<String> = runCatching{val a=org.json.JSONArray(context.getSharedPreferences("jarvis_search_v1",0).getString("topics","[]")?:"[]");(0 until a.length()).mapNotNull{a.optString(it).takeIf(String::isNotBlank)}.take(20)}.getOrDefault(emptyList()) }
}
