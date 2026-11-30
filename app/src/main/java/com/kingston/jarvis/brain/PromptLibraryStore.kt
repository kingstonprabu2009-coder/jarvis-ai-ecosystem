package com.kingston.jarvis.brain

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class PromptLibraryEntry(val id:String=UUID.randomUUID().toString(),val category:String,val title:String,val prompt:String,val updatedAt:Long=System.currentTimeMillis())

/** Local-only store for the user's own prompts and corrections; no commercial AI output is collected. */
class PromptLibraryStore(context:Context){
    private val prefs=context.applicationContext.getSharedPreferences("jarvis_prompt_library_v1",Context.MODE_PRIVATE)
    fun load():List<PromptLibraryEntry> =runCatching{
        val rows=JSONArray(prefs.getString("items","[]")?:"[]")
        buildList{for(i in 0 until rows.length()){
            val row=rows.optJSONObject(i)?:continue
            val prompt=row.optString("prompt").trim();if(prompt.isBlank())continue
            add(PromptLibraryEntry(row.optString("id",UUID.randomUUID().toString()),row.optString("category","General"),row.optString("title","Saved prompt"),prompt,row.optLong("updated_at",0L)))
        }}
    }.getOrDefault(emptyList())
    fun save(entries:List<PromptLibraryEntry>){
        val rows=JSONArray().apply{entries.take(200).forEach{put(JSONObject().put("id",it.id).put("category",it.category.take(40)).put("title",it.title.take(120)).put("prompt",it.prompt.take(12000)).put("updated_at",it.updatedAt))}}
        prefs.edit().putString("items",rows.toString()).apply()
    }
}
