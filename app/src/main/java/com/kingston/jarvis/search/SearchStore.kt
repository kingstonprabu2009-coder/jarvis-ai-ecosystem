package com.kingston.jarvis.search

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

class SearchStore(context:Context){
    private val app=context.applicationContext
    private val prefs=app.getSharedPreferences("jarvis_search_v1",Context.MODE_PRIVATE)
    private val root=File(app.filesDir,"night_search").apply{mkdirs()}
    private val queue=File(root,"staging.jsonl")
    @Synchronized fun topics():List<String> {
        val saved=prefs.getString("topics",null)
        if(saved!=null)return runCatching{JSONArray(saved).let{a->(0 until a.length()).mapNotNull{SearchSafetyPolicy.safeTopic(a.optString(it))}.distinct().take(20)}}.getOrDefault(emptyList())
        return runCatching{val config=JSONObject(app.assets.open("daily_sources.json").bufferedReader().use{it.readText()});val out=linkedSetOf<String>();listOf("huggingface_datasets","huggingface_models","github_repository_searches","kaggle_queries").forEach{k->val a=config.optJSONArray(k)?:return@forEach;for(i in 0 until a.length())SearchSafetyPolicy.safeTopic(a.getJSONObject(i).optString("query"))?.let(out::add)};out.take(20)}.getOrDefault(listOf("Tamil language technology","open source Android tools"))
    }
    @Synchronized fun nextNightTopics(batchSize:Int=4):List<String>{
        val all=topics();if(all.isEmpty())return emptyList();val start=prefs.getInt("topic_cursor",0).mod(all.size);val selected=(0 until minOf(batchSize,all.size)).map{all[(start+it)%all.size]};prefs.edit().putInt("topic_cursor",(start+selected.size)%all.size).apply();return selected
    }
    @Synchronized fun setTopics(values:List<String>){prefs.edit().putString("topics",JSONArray(values.mapNotNull(SearchSafetyPolicy::safeTopic).distinct().take(20)).toString()).apply()}
    fun enabled()=prefs.getBoolean("night_enabled",false)
    fun setEnabled(value:Boolean){prefs.edit().putBoolean("night_enabled",value).apply()}
    fun privateMode()=app.getSharedPreferences("jarvis_settings_v1",Context.MODE_PRIVATE).getBoolean("private_mode",false)
    @Synchronized fun append(items:List<SearchItem>):Int {
        if(privateMode()||!enabled()||queue.length()>=500L*1024L*1024L)return 0
        val existing=mutableSetOf<String>();if(queue.exists())queue.useLines{lines->lines.forEach{line->runCatching{JSONObject(line).optString("id")}.getOrNull()?.takeIf{it.isNotBlank()}?.let(existing::add)}}
        var count=0;var currentBytes=queue.length()
        FileOutputStream(queue,true).bufferedWriter(Charsets.UTF_8).use{out->items.forEach{rawItem->
            val item=SearchSafetyPolicy.sanitize(rawItem)?:return@forEach
            if(item.id in existing)return@forEach
            val row=JSONObject().put("id",item.id).put("provider",item.provider).put("title",item.title).put("description",item.description).put("url",item.url).put("license",item.license).put("topic",item.topic).put("collected_at",item.collectedAt).put("approved",false).toString()+"\n"
            val rowBytes=row.toByteArray().size;if(currentBytes+rowBytes>500L*1024L*1024L)return@forEach
            out.write(row);currentBytes+=rowBytes;existing.add(item.id);count++
        }};return count
    }
    @Synchronized fun approvePending():Int {
        if(!queue.exists())return 0
        val temp=File(root,"staging.tmp");var pending=0
        queue.bufferedReader().useLines{lines->temp.bufferedWriter().use{out->lines.forEach{line->
            val row=runCatching{JSONObject(line)}.getOrNull()
            if(row==null){out.write(line);out.newLine();return@forEach}
            if(!row.optBoolean("approved")&&!row.optBoolean("rejected")){row.put("approved",true);pending++}
            out.write(row.toString());out.newLine()
        }}}
        if(pending==0){temp.delete();return 0}
        temp.copyTo(queue,true);temp.delete();return pending
    }
    @Synchronized fun pendingItems(limit:Int=12):List<SearchItem>{
        if(!queue.exists())return emptyList();val out=mutableListOf<SearchItem>()
        queue.useLines{lines->lines.forEach{line->if(out.size<limit){runCatching{val o=JSONObject(line);if(!o.optBoolean("approved")&&!o.optBoolean("rejected"))out.add(SearchItem(o.getString("id"),o.getString("provider"),o.getString("title"),o.optString("description"),o.getString("url"),o.getString("license"),o.optString("topic"),o.optLong("collected_at"),false))}}}};return out
    }
    @Synchronized fun approvedItems():List<SearchItem>{
        if(!queue.exists())return emptyList();val out=mutableListOf<SearchItem>()
        queue.useLines{lines->lines.forEach{line->runCatching{val o=JSONObject(line);if(o.optBoolean("approved")&&!o.optBoolean("rejected"))out.add(SearchItem(o.getString("id"),o.getString("provider"),o.getString("title"),o.optString("description"),o.getString("url"),o.getString("license"),o.optString("topic"),o.optLong("collected_at"),true))}}};return out
    }
    @Synchronized fun rejectLatestPending():Boolean{
        if(!queue.exists())return false;val temp=File(root,"staging.reject.tmp");var rejected=false
        queue.bufferedReader().useLines{lines->temp.bufferedWriter().use{out->lines.forEach{line->val o=runCatching{JSONObject(line)}.getOrNull();if(o!=null&&!o.optBoolean("approved")&&!o.optBoolean("rejected")&&(o.optString("provider")=="Hugging Face datasets"||o.optString("provider").startsWith("GitHub"))&&!rejected){o.put("rejected",true);o.put("approved",false);rejected=true};out.write(o?.toString()?:line);out.newLine()}}}
        if(rejected){temp.copyTo(queue,true)};temp.delete();return rejected
    }
    fun recordDataset(report:JSONObject){synchronized(this){val file=File(root,"dataset_reports.jsonl");file.appendText(report.toString()+"\n")}}
    fun setDatasetStatus(value:String){prefs.edit().putString("dataset_status",value.take(40)).apply()}
    fun datasetSummary():String{
        val file=File(root,"dataset_reports.jsonl");var datasets=0;var accepted=0;var rejected=0;var bytes=0L
        if(file.exists())file.useLines{lines->lines.forEach{line->runCatching{val o=JSONObject(line);datasets++;accepted+=o.optInt("records_accepted");rejected+=o.optInt("records_rejected_or_duplicate");bytes+=o.optLong("source_bytes_downloaded")}}}
        val status=prefs.getString("dataset_status","")?:""
        return if(datasets==0) when(status){"unavailable"->"ippo mudiyala. Approved dataset download fail aachu.";"no_approved_datasets"->"Approved dataset queue empty. Approve pannina dataset illa.";"paused_private"->"Private Mode active; dataset work stop panniten.";else->"Dataset download innum start aagala."} else "$datasets approved dataset(s) process panninen. $accepted text records accepted; $rejected reject/duplicate. Download bytes $bytes. Training/brain promotion pannala. Status $status."
    }
    @Synchronized fun cacheLatest(items:List<SearchItem>){
        val rows=JSONArray();items.take(30).forEach{rows.put(JSONObject().put("id",it.id).put("provider",it.provider).put("title",it.title).put("description",it.description).put("url",it.url).put("license",it.license).put("topic",it.topic))};prefs.edit().putString("latest_results",rows.toString()).apply()
    }
    fun latest():List<SearchItem> = runCatching{val a=JSONArray(prefs.getString("latest_results","[]")?:"[]");(0 until a.length()).mapNotNull{i->val o=a.optJSONObject(i)?:return@mapNotNull null;SearchItem(o.optString("id"),o.optString("provider"),o.optString("title"),o.optString("description"),o.optString("url"),o.optString("license"),o.optString("topic"))}}.getOrDefault(emptyList())
    fun pendingCount():Int {if(!queue.exists())return 0;var count=0;queue.useLines{lines->lines.forEach{line->if(runCatching{!JSONObject(line).optBoolean("approved")}.getOrDefault(false))count++}};return count}
    fun setNightStatus(value:String){prefs.edit().putString("last_night_status",value.take(40)).apply()}
    fun summary():String {val n=pendingCount();return if(n==0){if(prefs.getString("last_night_status","")=="unavailable")"ippo mudiyala. Raathiri public source metadata kidaikkala." else "Raathiri search-la approval-ku pudhu open-source items illa."}else "Raathiri $n open-source metadata items staging-la irukku. Brain/train-ku promote pannala. Voice-la ‘approve search’ sonna mattum approval mark aagum."}
}
