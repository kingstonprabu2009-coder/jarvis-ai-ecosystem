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
            .put("product_name",clip.productName).put("price",clip.priceBadge).put("details",clip.suppliedDetails).put("motion",clip.motionPreset)
            .put("motion_keyframes",JSONArray().apply{clip.motionKeyframes.forEach{frame->put(JSONObject().put("time_ms",frame.timeMs).put("scale",frame.scale.toDouble()).put("x",frame.translateX.toDouble()).put("y",frame.translateY.toDouble()))}}))}}
        val sfx=JSONArray().apply{project.sfxUris.forEach{put(it.toString())}}
        val audioTracks=JSONArray().apply{project.audioTracks.forEach{track->put(JSONObject().put("name",track.name).put("clips",JSONArray().apply{track.clips.forEach{put(it.toString())}}))}}
        val json=JSONObject().put("clips",clips).put("sfx",sfx).put("audio_tracks",audioTracks).put("beat_bpm",project.beatBpm.toDouble()).put("aspect",project.aspectRatio)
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
            val keyframes=c.optJSONArray("motion_keyframes")?:JSONArray()
            val motion=buildList{for(k in 0 until keyframes.length()){val frame=keyframes.optJSONObject(k)?:continue;add(MotionKeyframe(frame.optLong("time_ms",0L),frame.optDouble("scale",1.0).toFloat(),frame.optDouble("x",0.0).toFloat(),frame.optDouble("y",0.0).toFloat()))}}
            add(VideoSegment(Uri.parse(rawUri),c.optLong("start_ms",0L),c.optLong("end_ms",-1L).takeIf{it>=0L},c.optDouble("speed",1.0).toFloat(),c.optBoolean("speed_ramp",false),c.optString("product_name"),c.optString("price"),c.optString("details"),c.optString("motion","NONE"),motion))
        }}
        val sfx=json.optJSONArray("sfx")?:JSONArray()
        val sfxUris=buildList{for(i in 0 until sfx.length())sfx.optString(i).takeIf{it.isNotBlank()}?.let{add(Uri.parse(it))}}
        val audioJson=json.optJSONArray("audio_tracks")?:JSONArray()
        val audioTracks=buildList{for(i in 0 until audioJson.length()){val item=audioJson.optJSONObject(i)?:continue;val files=item.optJSONArray("clips")?:JSONArray();val clips=buildList{for(j in 0 until files.length())files.optString(j).takeIf{it.isNotBlank()}?.let{add(Uri.parse(it))}};if(clips.isNotEmpty())add(AudioTrack(item.optString("name","SFX Track ${i+1}"),clips))}}
        VideoEditProject(segments,sfxUris,json.optString("aspect","9:16"),json.optDouble("speed",1.0).toFloat(),json.optBoolean("speed_ramp",false),json.optDouble("saturation",0.0).toFloat(),json.optDouble("lightness",0.0).toFloat(),json.optDouble("hue",0.0).toFloat(),json.optString("title"),json.optString("caption"),json.optBoolean("meesho",true),json.optBoolean("mute_source_audio",true),audioTracks,json.optDouble("beat_bpm",120.0).toFloat())
        }.getOrNull()
    }

    fun clear(){prefs.edit().remove("project").apply()}
}
