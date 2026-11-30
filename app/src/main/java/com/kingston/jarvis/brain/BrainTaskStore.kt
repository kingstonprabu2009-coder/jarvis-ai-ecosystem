package com.kingston.jarvis.brain

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class BrainTask(val id:String=UUID.randomUUID().toString(),val title:String,val done:Boolean=false,val createdAt:Long=System.currentTimeMillis())

/** Private on-device task list; works offline and never uploads task text automatically. */
class BrainTaskStore(context:Context){
    private val prefs=context.applicationContext.getSharedPreferences("jarvis_brain_tasks_v1",Context.MODE_PRIVATE)
    fun load():List<BrainTask> =runCatching{
        val rows=JSONArray(prefs.getString("items","[]")?:"[]")
        buildList{for(i in 0 until rows.length()){
            val row=rows.optJSONObject(i)?:continue
            val title=row.optString("title").trim();if(title.isBlank())continue
            add(BrainTask(row.optString("id",UUID.randomUUID().toString()),title,row.optBoolean("done",false),row.optLong("created_at",0L)))
        }}
    }.getOrDefault(emptyList())
    fun save(tasks:List<BrainTask>){
        val rows=JSONArray().apply{tasks.take(200).forEach{put(JSONObject().put("id",it.id).put("title",it.title.take(500)).put("done",it.done).put("created_at",it.createdAt))}}
        prefs.edit().putString("items",rows.toString()).apply()
    }
}
