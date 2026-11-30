package com.kingston.jarvis.media

import android.content.Context
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.common.util.UnstableApi
import java.io.File

data class SpeedKeyframe(val timeMs:Long,val speed:Float)
data class VideoExportResult(val file:File,val mediaStoreUri:Uri?)

@OptIn(UnstableApi::class)
class SpeedRampProvider(keyframes:List<SpeedKeyframe>):SpeedProvider{
    private val points=keyframes.sortedBy{it.timeMs}.map{SpeedKeyframe(it.timeMs.coerceAtLeast(0L),it.speed.coerceIn(0.25f,4f))}.distinctBy{it.timeMs}.ifEmpty{listOf(SpeedKeyframe(0L,1f))}
    override fun getSpeed(timeUs:Long):Float=points.lastOrNull{it.timeMs*1000L<=timeUs}?.speed?:points.first().speed
    override fun getNextSpeedChangeTimeUs(timeUs:Long):Long=points.firstOrNull{it.timeMs*1000L>timeUs}?.timeMs?.times(1000L)?:C.TIME_UNSET
}

@OptIn(UnstableApi::class)
class VideoEditor(private val context:Context){
    fun exportSequence(segments:List<VideoSegment>,onProgress:(String)->Unit,onFinished:(Result<VideoExportResult>)->Unit){
        exportProject(VideoEditProject(segments=segments,meeshoMode=false,muteSourceAudio=false),onProgress,onFinished)
    }

    fun exportProject(project:VideoEditProject,onProgress:(String)->Unit,onFinished:(Result<VideoExportResult>)->Unit){
        // Media3 Transformer is application-looper confined. Marshal the entire builder/start path
        // to the main looper so callers from tests or background workers cannot start it off-thread.
        if(Looper.myLooper()!=Looper.getMainLooper()){
            Handler(Looper.getMainLooper()).post { exportProject(project,onProgress,onFinished) }
            return
        }
        if(project.segments.isEmpty()){onFinished(Result.failure(IllegalArgumentException("At least one video clip is required")));return}
        if(project.meeshoMode&&project.segments.any{it.productName.isBlank()||it.priceBadge.isBlank()}){onFinished(Result.failure(IllegalArgumentException("Add the supplied product name and individual price badge for every Meesho clip.")));return}
        val exportDir=File(context.getExternalFilesDir(null)?:context.filesDir,"exports")
        if(!exportDir.exists()&&!exportDir.mkdirs()){onFinished(Result.failure(IllegalStateException("Could not create the export folder")));return}
        val output=File(exportDir,"JARVIS-REEL-1080P-${System.currentTimeMillis()}.mp4")
        val exportStartedAtMs=SystemClock.elapsedRealtime()
        val audioTracks=AudioTrackPlanner.effectiveTracks(project)
        val overlays=mutableListOf<Pair<BitmapOverlay,Bitmap>>()
        try{
            val width=if(project.aspectRatio=="16:9")1920 else 1080
            val height=if(project.aspectRatio=="16:9")1080 else 1920
            val videoItems=project.segments.mapIndexed{index,segment->
                require(segment.startMs>=0L&&(segment.endMs==null||segment.endMs>segment.startMs)){"Invalid trim range in clip ${index+1}"}
                val media=MediaItem.Builder().setUri(segment.uri).apply{
                    if(segment.endMs!=null)setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(segment.startMs).setEndPositionMs(segment.endMs).build())
                    else if(segment.startMs>0L)setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(segment.startMs).build())
                }.build()
                val effects=mutableListOf<Effect>()
                effects+=Presentation.createForWidthAndHeight(width,height,Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)
                if(segment.motionKeyframes.isNotEmpty()) {
                    effects+=MatrixTransformation { presentationTimeUs ->
                        val frame=MotionKeyframePlanner.frame(segment.motionKeyframes,presentationTimeUs)
                        Matrix().apply { setScale(frame.scale,frame.scale,0.5f,0.5f);postTranslate(frame.translateX,frame.translateY) }
                    }
                } else if(segment.motionPreset!="NONE") {
                    val motionDurationMs=(segment.endMs?.minus(segment.startMs)?:5_000L).coerceAtLeast(1_000L)
                    effects+=MatrixTransformation { presentationTimeUs ->
                        val frame=ClipMotionPlanner.frame(segment.motionPreset,presentationTimeUs,motionDurationMs)
                        Matrix().apply { setScale(frame.scale,frame.scale,0.5f,0.5f);postTranslate(frame.translateX,frame.translateY) }
                    }
                }
                if(project.hue!=0f||project.saturation!=0f||project.lightness!=0f){
                    effects+=HslAdjustment.Builder().adjustHue(project.hue.coerceIn(-180f,180f)).adjustSaturation(project.saturation.coerceIn(-100f,100f)).adjustLightness(project.lightness.coerceIn(-100f,100f)).build()
                }
                val overlayBitmap=createOverlay(project,segment,width,height)
                if(overlayBitmap!=null){val overlay=BitmapOverlay.createStaticBitmapOverlay(overlayBitmap);overlays+=overlay to overlayBitmap;effects+=OverlayEffect(listOf(overlay))}
                val removeSourceAudio=project.meeshoMode||project.muteSourceAudio
                val audioProcessors=mutableListOf<androidx.media3.common.audio.AudioProcessor>()
                val baseSpeed=(segment.speed.takeIf{it!=1f}?:project.speed).coerceIn(0.5f,2f)
                val speedProvider:SpeedRampProvider?=when{
                    project.speedRamp||segment.speedRamp->SpeedRampProvider(listOf(SpeedKeyframe(0L,baseSpeed),SpeedKeyframe(1000L,(baseSpeed*1.55f).coerceAtMost(3f)),SpeedKeyframe(2200L,(baseSpeed*0.65f).coerceAtLeast(0.35f)),SpeedKeyframe(3600L,baseSpeed)))
                    baseSpeed!=1f->SpeedRampProvider(listOf(SpeedKeyframe(0L,baseSpeed)))
                    else->null
                }
                if(speedProvider!=null){
                    if(removeSourceAudio){
                        // Source audio is removed for Meesho exports, so only video timestamps need retiming.
                        effects.add(0,SpeedChangeEffect(speedProvider))
                    }else{
                        // Keep original audio/video synchronized when the user explicitly retains clip audio.
                        val pairedSpeedEffects=Effects.createExperimentalSpeedChangingEffect(speedProvider)
                        audioProcessors+=pairedSpeedEffects.first
                        effects.add(0,pairedSpeedEffects.second)
                    }
                }
                EditedMediaItem.Builder(media).setFrameRate(30).setRemoveAudio(removeSourceAudio).setEffects(Effects(audioProcessors,effects)).build()
            }
            val videoSequence=EditedMediaItemSequence.Builder().addItems(videoItems).build()
            val sequences=mutableListOf(videoSequence)
            audioTracks.forEachIndexed{trackIndex,track->
                val sfxItems=track.clips.map{uri->EditedMediaItem.Builder(MediaItem.fromUri(uri)).setRemoveVideo(true).build()}
                if(sfxItems.isNotEmpty())sequences+=EditedMediaItemSequence.Builder().addItems(sfxItems).build()
            }
            val composition=Composition.Builder(sequences).build()
            val transformer=Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC).addListener(object:Transformer.Listener{
                override fun onCompleted(composition:Composition,exportResult:ExportResult){
                    releaseOverlays(overlays)
                    val published=publishToMediaStore(output)
                    val renderMs=SystemClock.elapsedRealtime()-exportStartedAtMs
                    onProgress(if(published!=null)"1080p export saved to Movies/JARVIS · ${output.length()} bytes · render ${renderMs} ms" else "1080p export saved in app exports · ${output.length()} bytes · render ${renderMs} ms")
                    onFinished(Result.success(VideoExportResult(output,published)))
                }
                override fun onError(composition:Composition,exportResult:ExportResult,exportException:ExportException){releaseOverlays(overlays);val renderMs=SystemClock.elapsedRealtime()-exportStartedAtMs;onProgress("Export failed: ${exportException.errorCodeName} · elapsed ${renderMs} ms");onFinished(Result.failure(exportException))}
            }).build()
            onProgress("Rendering ${project.segments.size} video clips · ${audioTracks.size} parallel SFX tracks · $width×$height · H.264/AAC · MediaCodec…")
            transformer.start(composition,output.absolutePath)
        }catch(e:Exception){releaseOverlays(overlays);onFinished(Result.failure(e))}
    }

    private fun publishToMediaStore(file:File):Uri?{
        if(Build.VERSION.SDK_INT<Build.VERSION_CODES.Q)return null
        val values=ContentValues().apply{
            put(MediaStore.MediaColumns.DISPLAY_NAME,file.name)
            put(MediaStore.MediaColumns.MIME_TYPE,"video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_MOVIES+"/JARVIS")
            put(MediaStore.MediaColumns.IS_PENDING,1)
        }
        val resolver=context.contentResolver
        val uri=runCatching{resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,values)}.getOrNull()?:return null
        return try{
            val target=resolver.openOutputStream(uri,"w")?:error("Could not open the exported video destination")
            target.use{out->file.inputStream().use{input->input.copyTo(out)}}
            resolver.update(uri,ContentValues().apply{put(MediaStore.MediaColumns.IS_PENDING,0)},null,null)
            uri
        }catch(e:Exception){runCatching{resolver.delete(uri,null,null)};null}
    }

    private fun releaseOverlays(overlays:List<Pair<BitmapOverlay,Bitmap>>){
        overlays.forEach{(overlay,bitmap)->runCatching{overlay.release()};runCatching{bitmap.recycle()}}
    }

    private fun createOverlay(project:VideoEditProject,segment:VideoSegment,width:Int,height:Int):Bitmap?{
        if(!project.meeshoMode&&project.title.isBlank()&&project.caption.isBlank()&&segment.productName.isBlank()&&segment.priceBadge.isBlank())return null
        val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap)
        val margin=width*0.055f
        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{typeface=Typeface.create(Typeface.DEFAULT,Typeface.BOLD)}
        var y=height*0.075f
        fun safeCategoryText(value:String)=Regex("(?i)\\bTEES?\\b").replace(value,"T-SHIRTS")
        fun pill(text:String,top:Float,textSize:Float,fill:Int,textColor:Int){
            paint.textSize=textSize
            val textWidth=paint.measureText(text)
            val box=RectF(margin,top,margin+textWidth+margin*0.65f,top+textSize*1.8f)
            paint.color=fill;canvas.drawRoundRect(box,textSize*0.45f,textSize*0.45f,paint)
            paint.color=textColor;canvas.drawText(text,box.left+margin*0.32f,box.top+textSize*1.25f,paint)
        }
        if(project.meeshoMode){pill("T-SHIRTS",y,height*0.032f,0xDD07182A.toInt(),android.graphics.Color.WHITE);y+=height*0.09f}
        if(project.title.isNotBlank()){pill((if(project.meeshoMode)safeCategoryText(project.title)else project.title).take(42),y,height*0.038f,0xCC07182A.toInt(),android.graphics.Color.WHITE);y+=height*0.095f}
        if(segment.productName.isNotBlank()){
            paint.textSize=height*0.038f;paint.color=android.graphics.Color.WHITE
            canvas.drawText(safeCategoryText(segment.productName).take(34),margin,height*0.72f,paint)
        }
        if(segment.suppliedDetails.isNotBlank()){
            paint.textSize=height*0.022f;paint.color=android.graphics.Color.WHITE;paint.typeface=Typeface.create(Typeface.DEFAULT,Typeface.NORMAL)
            canvas.drawText(safeCategoryText(segment.suppliedDetails).take(58),margin,height*0.77f,paint)
        }
        if(segment.priceBadge.isNotBlank()){
            val price=segment.priceBadge.take(18)
            pill(price,height*0.84f,height*0.042f,0xEE00A8C8.toInt(),android.graphics.Color.WHITE)
        }
        if(project.caption.isNotBlank()){
            paint.textSize=height*0.021f;paint.color=android.graphics.Color.WHITE;paint.typeface=Typeface.create(Typeface.DEFAULT,Typeface.NORMAL)
            canvas.drawText((if(project.meeshoMode)safeCategoryText(project.caption)else project.caption).take(70),margin,height*0.94f,paint)
        }
        return bitmap
    }

    fun export(uri:Uri,onProgress:(String)->Unit,onFinished:(Result<VideoExportResult>)->Unit){
        exportProject(VideoEditProject(segments=listOf(VideoSegment(uri)),meeshoMode=false,muteSourceAudio=false),onProgress,onFinished)
    }
}
