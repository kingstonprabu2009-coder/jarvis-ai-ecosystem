package com.kingston.jarvis.media

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/** Small local autosave store for the current edit project; media bytes are never copied here. */
class EditProjectStore(context:Context){
    private val prefs=context.applicationContext.getSharedPreferences("jarvis_video_edit_project_v1",Context.MODE_PRIVATE)

    fun save(project:VideoEditProject){
        val clips=JSONArray().apply{project.segments.forEach{clip->put(JSONObject()
            .put("uri",clip.uri.toString()).put("start_ms",clip.startMs).put("end_ms",clip.endMs?:-1L)
            .put("speed",clip.speed.toDouble()).put("speed_ramp",clip.speedRamp)
            .put("product_name",clip.productName).put("price",clip.priceBadge).put("details",clip.suppliedDetails).put("motion",clip.motionPreset))}}
        val sfx=JSONArray().apply{project.sfxUris.forEach{put(it.toString())}}
        val json=JSONObject().put("clips",clips).put("sfx",sfx).put("aspect",project.aspectRatio)
            .put("speed",project.speed.toDouble()).put("speed_ramp",project.speedRamp)
            .put("saturation",project.saturation.toDouble()).put("lightness",project.lightness.toDouble()).put("hue",project.hue.toDouble())
            .put("title",project.title).put("caption",project.caption).put("meesho",project.meeshoMode).put("mute_source_audio",project.muteSourceAudio)
        prefs.edit().putString("project",json.toString()).apply()
    }

    fun load():VideoEditProject? {
        return runCatching{
        val raw=prefs.getString("project",null)?:return null
        val json=JSONObject(raw)
        val clips=json.optJSONArray("clips")?:JSONArray()
        val segments=buildList{for(i in 0 until clips.length()){
            val c=clips.optJSONObject(i)?:continue
            val rawUri=c.optString("uri");if(rawUri.isBlank())continue
            add(VideoSegment(Uri.parse(rawUri),c.optLong("start_ms",0L),c.optLong("end_ms",-1L).takeIf{it>=0L},c.optDouble("speed",1.0).toFloat(),c.optBoolean("speed_ramp",false),c.optString("product_name"),c.optString("price"),c.optString("details"),c.optString("motion","NONE")))
        }}
        val sfx=json.optJSONArray("sfx")?:JSONArray()
        val sfxUris=buildList{for(i in 0 until sfx.length())sfx.optString(i).takeIf{it.isNotBlank()}?.let{add(Uri.parse(it))}}
        VideoEditProject(segments,sfxUris,json.optString("aspect","9:16"),json.optDouble("speed",1.0).toFloat(),json.optBoolean("speed_ramp",false),json.optDouble("saturation",0.0).toFloat(),json.optDouble("lightness",0.0).toFloat(),json.optDouble("hue",0.0).toFloat(),json.optString("title"),json.optString("caption"),json.optBoolean("meesho",true),json.optBoolean("mute_source_audio",true))
        }.getOrNull()
    }

    fun clear(){prefs.edit().remove("project").apply()}
}
