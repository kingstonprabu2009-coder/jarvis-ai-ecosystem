package com.kingston.jarvis.media

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

/** Local autosave store for the complete edit timeline; media bytes are never copied here. */
class EditProjectStore(context:Context){
    private val appContext=context.applicationContext
    private val prefs=appContext.getSharedPreferences("jarvis_video_edit_project_v1",Context.MODE_PRIVATE)

    private fun encodeSegments(segments:List<VideoSegment>)=JSONArray().apply{segments.forEach{clip->
        put(JSONObject()
            .put("uri",clip.uri.toString()).put("start_ms",clip.startMs).put("end_ms",clip.endMs?:-1L)
            .put("speed",clip.speed.toDouble()).put("speed_ramp",clip.speedRamp)
            .put("product_name",clip.productName).put("price",clip.priceBadge).put("details",clip.suppliedDetails).put("motion",clip.motionPreset)
            .put("motion_keyframes",JSONArray().apply{clip.motionKeyframes.forEach{frame->put(JSONObject().put("time_ms",frame.timeMs).put("scale",frame.scale.toDouble()).put("x",frame.translateX.toDouble()).put("y",frame.translateY.toDouble()))}})
            .put("timed_captions",JSONArray().apply{clip.timedCaptions.forEach{caption->put(JSONObject().put("text",caption.text).put("start_ms",caption.startMs).put("end_ms",caption.endMs).put("animation",caption.animation).put("position_x",caption.positionX.toDouble()).put("position_y",caption.positionY.toDouble()).put("font_scale",caption.fontScale.toDouble()).put("style_preset",caption.stylePreset).put("text_color",caption.textColorArgb).put("outline_color",caption.outlineColorArgb).put("background_color",caption.backgroundColorArgb).put("outline_width",caption.outlineWidth.toDouble()).put("shadow_enabled",caption.shadowEnabled).put("word_by_word",caption.wordByWord))}})
            .put("transition_in_ms",clip.transitionInMs).put("transition_out_ms",clip.transitionOutMs).put("transition_type_in",clip.transitionTypeIn).put("transition_type_out",clip.transitionTypeOut)
            .put("speed_keyframes",JSONArray().apply{clip.speedKeyframes.forEach{put(JSONObject().put("time_ms",it.timeMs).put("speed",it.speed.toDouble()))}})
            .put("motion_graphics",JSONArray().apply{clip.motionGraphics.forEach{g->put(JSONObject().put("id",g.id).put("type",g.type).put("text",g.text).put("subtitle",g.subtitle).put("start_ms",g.startMs).put("end_ms",g.endMs).put("x",g.positionX.toDouble()).put("y",g.positionY.toDouble()).put("scale",g.fontScale.toDouble()).put("accent",g.accentColorArgb).put("background",g.backgroundColorArgb).put("animation",g.animation))}}))
    }}

    private fun decodeSegments(clips:JSONArray):List<VideoSegment> = buildList {
        for(i in 0 until clips.length()){
            val c=clips.optJSONObject(i)?:continue
            val rawUri=c.optString("uri");if(rawUri.isBlank())continue
            val keyframes=c.optJSONArray("motion_keyframes")?:JSONArray()
            val motion=buildList{for(k in 0 until keyframes.length()){val frame=keyframes.optJSONObject(k)?:continue;add(MotionKeyframe(frame.optLong("time_ms",0L),frame.optDouble("scale",1.0).toFloat(),frame.optDouble("x",0.0).toFloat(),frame.optDouble("y",0.0).toFloat()))}}
            val captionsJson=c.optJSONArray("timed_captions")?:JSONArray()
            val captions=buildList{for(k in 0 until captionsJson.length()){val item=captionsJson.optJSONObject(k)?:continue;val text=item.optString("text");val start=item.optLong("start_ms",0L);val end=item.optLong("end_ms",0L);if(text.isNotBlank()&&end>start)add(TimedCaption(text,start,end,item.optString("animation","FADE"),item.optDouble("position_x",0.0).toFloat().coerceIn(-0.9f,0.9f),item.optDouble("position_y",-0.76).toFloat().coerceIn(-0.9f,0.9f),item.optDouble("font_scale",1.0).toFloat().coerceIn(0.4f,2.5f),item.optString("style_preset","POP_BOUNCE_OUTLINE_SHADOW"),item.optInt("text_color",0xFFFFFFFF.toInt()),item.optInt("outline_color",0xFF07182A.toInt()),item.optInt("background_color",0xD807182A.toInt()),item.optDouble("outline_width",3.0).toFloat().coerceIn(0f,12f),item.optBoolean("shadow_enabled",true),item.optBoolean("word_by_word",false)))}}
            add(VideoSegment(Uri.parse(rawUri),c.optLong("start_ms",0L),c.optLong("end_ms",-1L).takeIf{it>=0L},c.optDouble("speed",1.0).toFloat(),c.optBoolean("speed_ramp",false),c.optString("product_name"),c.optString("price"),c.optString("details"),c.optString("motion","NONE"),motion,captions,c.optLong("transition_in_ms",0L),c.optLong("transition_out_ms",0L),c.optString("transition_type_in","FADE_BLACK"),c.optString("transition_type_out","FADE_BLACK"),buildList{val keys=c.optJSONArray("speed_keyframes")?:JSONArray();for(k in 0 until keys.length()){val key=keys.optJSONObject(k)?:continue;add(SpeedKeyframe(key.optLong("time_ms",0L),key.optDouble("speed",1.0).toFloat().coerceIn(0.25f,4f))) }},buildList{val rows=c.optJSONArray("motion_graphics")?:JSONArray();for(k in 0 until rows.length()){val g=rows.optJSONObject(k)?:continue;val start=g.optLong("start_ms",0L);val end=g.optLong("end_ms",0L);val text=g.optString("text");if(text.isNotBlank()&&end>start)add(MotionGraphic(g.optString("id","graphic-$k"),g.optString("type","TITLE"),text,g.optString("subtitle"),start,end,g.optDouble("x",0.5).toFloat().coerceIn(0f,1f),g.optDouble("y",0.5).toFloat().coerceIn(0f,1f),g.optDouble("scale",1.0).toFloat().coerceIn(0.4f,2.5f),g.optInt("accent",0xFFFFD54F.toInt()),g.optInt("background",0xCC07182A.toInt()),g.optString("animation","POP")))}}))
        }
    }

    fun save(project:VideoEditProject,durable:Boolean=false){
        val clips=encodeSegments(project.segments)
        val sfx=JSONArray().apply{project.sfxUris.forEach{put(it.toString())}}
        val audioTracks=JSONArray().apply{project.audioTracks.forEach{track->put(JSONObject().put("name",track.name).put("clips",JSONArray().apply{track.clips.forEach{put(it.toString())}}).put("gain",AudioTrackPlanner.normalizedGain(track.gain).toDouble()).put("fade_in_ms",AudioEnvelopePlanner.boundedFadeMs(track.fadeInMs)).put("fade_out_ms",AudioEnvelopePlanner.boundedFadeMs(track.fadeOutMs)).put("muted",track.muted).put("soloed",track.soloed).put("pan",AudioTrackPlanner.normalizedPan(track.pan).toDouble()))}}
        val videoTracks=JSONArray().apply{project.videoTracks.forEach{track->put(JSONObject().put("name",track.name).put("segments",encodeSegments(track.segments)).put("offset_ms",track.offsetMs).put("opacity",track.opacity.toDouble()).put("scale",track.scale.toDouble()))}}
        val vfxGraphs = JSONArray().apply {
            project.vfxGraphs.forEach { graph ->
                val nodes = JSONArray().apply {
                    graph.nodes.forEach { node ->
                        val parameters = JSONObject().apply { node.parameters.forEach { (key, value) -> put(key, value.toDouble()) } }
                        put(JSONObject().put("id", node.id).put("type", node.type.name).put("inputs", JSONArray(node.inputs)).put("parameters", parameters))
                    }
                }
                put(JSONObject().put("output", graph.outputNodeId).put("nodes", nodes))
            }
        }
        val json=JSONObject().put("clips",clips).put("sfx",sfx).put("audio_tracks",audioTracks).put("video_tracks",videoTracks).put("vfx_graphs",vfxGraphs).put("beat_bpm",project.beatBpm.toDouble()).put("aspect",project.aspectRatio)
            .put("speed",project.speed.toDouble()).put("speed_ramp",project.speedRamp)
            .put("saturation",project.saturation.toDouble()).put("lightness",project.lightness.toDouble()).put("hue",project.hue.toDouble())
            .put("exposure_ev",ColorGradePolicy.normalizedExposureEv(project.exposureEv).toDouble())
            .put("brightness",ColorGradePolicy.normalizedBrightness(project.brightness).toDouble()).put("contrast",ColorGradePolicy.normalizedContrast(project.contrast).toDouble())
            .put("title",project.title).put("caption",project.caption).put("meesho",project.meeshoMode).put("mute_source_audio",project.muteSourceAudio)
        val editor=prefs.edit().putString("project",json.toString())
        if(durable)editor.commit() else editor.apply()
    }

    /** Writes a cross-process snapshot so the :render process never relies on stale SharedPreferences caches. */
    fun saveRenderSnapshot(project:VideoEditProject){
        save(project,durable=true)
        val raw=prefs.getString("project",null)?:throw IOException("Saved edit project snapshot is missing")
        if(raw.toByteArray(Charsets.UTF_8).size>MAX_RENDER_PROJECT_BYTES)throw IOException("Edit project exceeds the 8 MiB render snapshot limit")
        val target=File(appContext.filesDir,RENDER_PROJECT_FILE)
        val temp=File(appContext.filesDir,"$RENDER_PROJECT_FILE.tmp")
        val backup=File(appContext.filesDir,"$RENDER_PROJECT_FILE.bak")
        try{
            FileOutputStream(temp).use{stream->stream.write(raw.toByteArray(Charsets.UTF_8));stream.fd.sync()}
            if(backup.exists())backup.delete()
            if(target.exists()&&!target.renameTo(backup))throw IOException("Could not preserve the previous render snapshot")
            if(!temp.renameTo(target)){
                if(backup.exists())backup.renameTo(target)
                throw IOException("Could not atomically publish the render snapshot")
            }
            backup.delete()
        }finally{if(temp.exists())temp.delete()}
    }

    fun load():VideoEditProject? = decode(prefs.getString("project",null))
    fun loadForRender():VideoEditProject? = runCatching {
        val file=File(appContext.filesDir,RENDER_PROJECT_FILE)
        if(!file.isFile||file.length() !in 1..MAX_RENDER_PROJECT_BYTES) null else decode(file.readText())
    }.getOrNull()

    private fun decode(rawValue:String?):VideoEditProject? = runCatching{
        val raw=rawValue?:return null
        val json=JSONObject(raw)
        val segments=decodeSegments(json.optJSONArray("clips")?:JSONArray())
        val sfx=json.optJSONArray("sfx")?:JSONArray()
        val sfxUris=buildList{for(i in 0 until sfx.length())sfx.optString(i).takeIf{it.isNotBlank()}?.let{add(Uri.parse(it))}}
        val audioJson=json.optJSONArray("audio_tracks")?:JSONArray()
        val audioTracks=buildList{for(i in 0 until audioJson.length()){val item=audioJson.optJSONObject(i)?:continue;val files=item.optJSONArray("clips")?:JSONArray();val clips=buildList{for(j in 0 until files.length())files.optString(j).takeIf{it.isNotBlank()}?.let{add(Uri.parse(it))}};if(clips.isNotEmpty())add(AudioTrack(item.optString("name","SFX Track ${i+1}"),clips,AudioTrackPlanner.normalizedGain(item.optDouble("gain",1.0).toFloat()),AudioEnvelopePlanner.boundedFadeMs(item.optLong("fade_in_ms",0L)),AudioEnvelopePlanner.boundedFadeMs(item.optLong("fade_out_ms",0L)),item.optBoolean("muted",false),item.optBoolean("soloed",false),AudioTrackPlanner.normalizedPan(item.optDouble("pan",0.0).toFloat())))}}
        val videoJson=json.optJSONArray("video_tracks")?:JSONArray()
        val videoTracks=buildList{for(i in 0 until videoJson.length()){val item=videoJson.optJSONObject(i)?:continue;val trackSegments=decodeSegments(item.optJSONArray("segments")?:JSONArray());if(trackSegments.isNotEmpty())add(VideoTrack(item.optString("name","Video Track ${i+2}"),trackSegments,item.optLong("offset_ms",0L).coerceAtLeast(0L),item.optDouble("opacity",0.85).toFloat().coerceIn(0f,1f),item.optDouble("scale",0.38).toFloat().coerceIn(0.15f,1f)))}}
        val vfxJson=json.optJSONArray("vfx_graphs")?:JSONArray()
        val vfxGraphs=buildList{for(i in 0 until vfxJson.length()){val graph=vfxJson.optJSONObject(i)?:continue;val nodeJson=graph.optJSONArray("nodes")?:JSONArray();val nodes=buildList{for(j in 0 until nodeJson.length()){val node=nodeJson.optJSONObject(j)?:continue;val inputsJson=node.optJSONArray("inputs")?:JSONArray();val params=node.optJSONObject("parameters")?:JSONObject();val inputs=(0 until inputsJson.length()).map{inputsJson.optString(it)};val values=params.keys().asSequence().associateWith{params.optDouble(it,Double.NaN).toFloat()};val type=runCatching{VfxNodeType.valueOf(node.optString("type"))}.getOrNull()?:continue;add(VfxNode(node.optString("id"),type,inputs,values))}};if(nodes.isNotEmpty())add(VfxGraph(nodes,graph.optString("output")))}}
        VideoEditProject(segments,sfxUris,json.optString("aspect","9:16"),json.optDouble("speed",1.0).toFloat(),json.optBoolean("speed_ramp",false),json.optDouble("saturation",0.0).toFloat(),json.optDouble("lightness",0.0).toFloat(),json.optDouble("hue",0.0).toFloat(),json.optString("title"),json.optString("caption"),json.optBoolean("meesho",true),json.optBoolean("mute_source_audio",true),audioTracks,json.optDouble("beat_bpm",120.0).toFloat(),videoTracks,vfxGraphs,ColorGradePolicy.normalizedExposureEv(json.optDouble("exposure_ev",0.0).toFloat()),ColorGradePolicy.normalizedBrightness(json.optDouble("brightness",0.0).toFloat()),ColorGradePolicy.normalizedContrast(json.optDouble("contrast",0.0).toFloat()))
    }.getOrNull()

    fun clear(){prefs.edit().remove("project").apply();File(appContext.filesDir,RENDER_PROJECT_FILE).delete()}

    companion object {
        private const val RENDER_PROJECT_FILE="jarvis-render-project.json"
        private const val MAX_RENDER_PROJECT_BYTES=8L*1024L*1024L
    }
}
