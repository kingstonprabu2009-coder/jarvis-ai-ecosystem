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
import android.graphics.Color
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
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
import androidx.media3.common.util.Size
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.VideoCompositorSettings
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
        if(project.segments.isEmpty()){onFinished(Result.failure(IllegalArgumentException("At least one main video clip is required")));return}
        if(project.meeshoMode&&project.segments.any{it.productName.isBlank()||it.priceBadge.isBlank()}){onFinished(Result.failure(IllegalArgumentException("Add the supplied product name and individual price badge for every Meesho clip.")));return}
        val videoTracks=VideoTrackPlanner.effectiveTracks(project)
        if(videoTracks.isEmpty()){onFinished(Result.failure(IllegalArgumentException("At least one video track is required")));return}
        val exportDir=File(context.getExternalFilesDir(null)?:context.filesDir,"exports")
        if(!exportDir.exists()&&!exportDir.mkdirs()){onFinished(Result.failure(IllegalStateException("Could not create the export folder")));return}
        val output=File(exportDir,"JARVIS-REEL-1080P-${System.currentTimeMillis()}.mp4")
        val exportStartedAtMs=SystemClock.elapsedRealtime()
        val audioTracks=AudioTrackPlanner.effectiveTracks(project)
        val overlays=mutableListOf<Pair<BitmapOverlay,Bitmap>>()
        val temporaryFiles=mutableListOf<File>()
        try{
            val width=if(project.aspectRatio=="16:9")1920 else 1080
            val height=if(project.aspectRatio=="16:9")1080 else 1920
            val sequences=mutableListOf<EditedMediaItemSequence>()
            val transitionInputs=mutableMapOf<Int,TimelineClipPlacement>()
            val transitionSegments=mutableMapOf<Int,VideoSegment>()
            val compositorTracks=mutableMapOf<Int,VideoTrack>()
            videoTracks.forEachIndexed{trackIndex,track->
                val videoItems=track.segments.mapIndexed{index,segment->
                    require(segment.startMs>=0L&&(segment.endMs==null||segment.endMs>segment.startMs)){"Invalid trim range in ${track.name} clip ${index+1}"}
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
                        val motionDurationMs=clipDurationMs(segment).takeIf{it>0L}?:5_000L
                        effects+=MatrixTransformation { presentationTimeUs ->
                            val frame=ClipMotionPlanner.frame(segment.motionPreset,presentationTimeUs,motionDurationMs)
                            Matrix().apply { setScale(frame.scale,frame.scale,0.5f,0.5f);postTranslate(frame.translateX,frame.translateY) }
                        }
                    }
                    if(segment.transitionTypeIn=="WHIP"||segment.transitionTypeOut=="WHIP"){
                        effects+=MatrixTransformation { presentationTimeUs ->
                            val local=presentationTimeUs/1000L
                            val duration=clipDurationMs(segment).coerceAtLeast(1L)
                            val rotation=when{
                                segment.transitionTypeIn=="WHIP"&&local<segment.transitionInMs->ClipTransitionPlanner.visual("WHIP",local,duration,segment.transitionInMs,0L).rotationDegrees
                                segment.transitionTypeOut=="WHIP"&&segment.transitionOutMs>0L&&local>duration-segment.transitionOutMs->ClipTransitionPlanner.visual("WHIP",local,duration,0L,segment.transitionOutMs).rotationDegrees
                                else->0f
                            }
                            Matrix().apply { postRotate(rotation,width*0.5f,height*0.5f) }
                        }
                    }
                    if(project.hue!=0f||project.saturation!=0f||project.lightness!=0f){
                        effects+=HslAdjustment.Builder().adjustHue(project.hue.coerceIn(-180f,180f)).adjustSaturation(project.saturation.coerceIn(-100f,100f)).adjustLightness(project.lightness.coerceIn(-100f,100f)).build()
                    }
                    val segmentOverlays=mutableListOf<androidx.media3.effect.TextureOverlay>()
                    if(trackIndex==0){
                        val overlayBitmap=createOverlay(project,segment,width,height)
                        if(overlayBitmap!=null){val overlay=BitmapOverlay.createStaticBitmapOverlay(overlayBitmap);overlays+=overlay to overlayBitmap;segmentOverlays+=overlay}
                    }
                    segment.timedCaptions.filter{it.text.isNotBlank()&&it.startMs>=0L&&it.endMs>it.startMs}.forEach{caption->
                        val captionBitmap=createTimedCaptionBitmap(caption,width,height)
                        val captionOverlay=TimedCaptionBitmapOverlay(captionBitmap,caption)
                        overlays+=captionOverlay to captionBitmap
                        segmentOverlays+=captionOverlay
                    }
                    val clipDuration=clipDurationMs(segment)
                    if(clipDuration>0L&&(segment.transitionInMs>0L||segment.transitionOutMs>0L)){
                        if(segment.transitionTypeIn=="FADE_BLACK"||segment.transitionTypeOut=="FADE_BLACK"){
                            val fadeBitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                            Canvas(fadeBitmap).drawColor(Color.BLACK)
                            val fadeOverlay=FadeTransitionBitmapOverlay(fadeBitmap,clipDuration,if(segment.transitionTypeIn=="FADE_BLACK")segment.transitionInMs else 0L,if(segment.transitionTypeOut=="FADE_BLACK")segment.transitionOutMs else 0L)
                            overlays+=fadeOverlay to fadeBitmap;segmentOverlays+=fadeOverlay
                        }
                        if(segment.transitionTypeIn=="FLASH"||segment.transitionTypeOut=="FLASH"){
                            val flashBitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                            Canvas(flashBitmap).drawColor(Color.WHITE)
                            val flashOverlay=FlashTransitionBitmapOverlay(flashBitmap,clipDuration,segment.transitionInMs,segment.transitionOutMs,segment.transitionTypeIn=="FLASH",segment.transitionTypeOut=="FLASH")
                            overlays+=flashOverlay to flashBitmap;segmentOverlays+=flashOverlay
                        }
                    }
                    if(segmentOverlays.isNotEmpty())effects+=OverlayEffect(segmentOverlays)
                    // Only the main video track may contribute source audio. Overlay tracks are silent;
                    // Meesho mode keeps SFX tracks only and removes all source audio.
                    val removeSourceAudio=project.meeshoMode||project.muteSourceAudio||trackIndex>0
                    val audioProcessors=mutableListOf<androidx.media3.common.audio.AudioProcessor>()
                    val baseSpeed=(segment.speed.takeIf{it!=1f}?:project.speed).coerceIn(0.5f,2f)
                    val speedProvider:SpeedRampProvider?=when{
                        segment.speedKeyframes.isNotEmpty()->SpeedRampProvider(segment.speedKeyframes.map{it.copy(speed=(it.speed*baseSpeed).coerceIn(0.25f,4f))})
                        project.speedRamp||segment.speedRamp->SpeedRampProvider(listOf(SpeedKeyframe(0L,baseSpeed),SpeedKeyframe(1000L,(baseSpeed*1.55f).coerceAtMost(3f)),SpeedKeyframe(2200L,(baseSpeed*0.65f).coerceAtLeast(0.35f)),SpeedKeyframe(3600L,baseSpeed)))
                        baseSpeed!=1f->SpeedRampProvider(listOf(SpeedKeyframe(0L,baseSpeed)))
                        else->null
                    }
                    if(speedProvider!=null){
                        if(removeSourceAudio){effects.add(0,SpeedChangeEffect(speedProvider))}
                        else{
                            val pairedSpeedEffects=Effects.createExperimentalSpeedChangingEffect(speedProvider)
                            audioProcessors+=pairedSpeedEffects.first
                            effects.add(0,pairedSpeedEffects.second)
                        }
                    }
                    EditedMediaItem.Builder(media).setFrameRate(30).setRemoveAudio(removeSourceAudio).setEffects(Effects(audioProcessors,effects)).build()
                }
                if(trackIndex==0){
                    val durations=track.segments.mapIndexed{index,segment->clipDurationMs(segment).takeIf{it>0L}?:((segment.endMs?:0L)-segment.startMs).coerceAtLeast(1L)}
                    val placements=ClipTransitionPlanner.timeline(durations,track.segments.map{it.transitionInMs},track.segments.map{it.transitionOutMs},track.segments.map{it.transitionTypeIn},track.segments.map{it.transitionTypeOut})
                    videoItems.forEachIndexed{index,item->
                        val placement=placements[index]
                        val sequenceBuilder=EditedMediaItemSequence.Builder()
                        if(placement.startMs>0L){
                            val transparentFrame=createTransparentFrameFile(width,height);temporaryFiles+=transparentFrame
                            val blankMedia=MediaItem.Builder().setUri(Uri.fromFile(transparentFrame)).setImageDurationMs(placement.startMs).build()
                            sequenceBuilder.addItem(EditedMediaItem.Builder(blankMedia).setDurationUs(placement.startMs*1000L).setFrameRate(30).setRemoveAudio(true).build())
                        }
                        sequenceBuilder.addItem(item)
                        val inputId=sequences.size
                        sequences+=sequenceBuilder.build()
                        transitionInputs[inputId]=placement
                        transitionSegments[inputId]=track.segments[index]
                    }
                }else{
                    val sequenceBuilder=EditedMediaItemSequence.Builder()
                    val trackOffsetMs=track.offsetMs.coerceIn(0L,60_000L)
                    if(trackOffsetMs>0L){
                        val transparentFrame=createTransparentFrameFile(width,height);temporaryFiles+=transparentFrame
                        val blankMedia=MediaItem.Builder().setUri(Uri.fromFile(transparentFrame)).setImageDurationMs(trackOffsetMs).build()
                        val blankItem=EditedMediaItem.Builder(blankMedia).setDurationUs(trackOffsetMs*1000L).setFrameRate(30).setRemoveAudio(true).build()
                        sequenceBuilder.addItem(blankItem)
                    }
                    sequenceBuilder.addItems(videoItems)
                    val inputId=sequences.size
                    sequences+=sequenceBuilder.build()
                    compositorTracks[inputId]=track
                }
            }
            audioTracks.forEach{track->
                val sfxItems=track.clips.map{uri->EditedMediaItem.Builder(MediaItem.fromUri(uri)).setRemoveVideo(true).build()}
                if(sfxItems.isNotEmpty())sequences+=EditedMediaItemSequence.Builder().addItems(sfxItems).build()
            }
            val compositorSettings=object:VideoCompositorSettings{
                override fun getOutputSize(inputSizes:List<Size>)=Size(width,height)
                override fun getOverlaySettings(inputId:Int,presentationTimeUs:Long):OverlaySettings{
                    val segment=transitionSegments[inputId]
                    val placement=transitionInputs[inputId]
                    if(segment!=null&&placement!=null){
                        val local=(presentationTimeUs/1000L-placement.startMs).coerceAtLeast(0L)
                        val type=if(local<segment.transitionInMs)segment.transitionTypeIn else segment.transitionTypeOut
                        val state=ClipTransitionPlanner.visual(type,local,placement.durationMs,segment.transitionInMs,segment.transitionOutMs)
                        return OverlaySettings.Builder().setAlphaScale(state.alpha).setScale(state.scale,state.scale).setBackgroundFrameAnchor(0f,0f).setOverlayFrameAnchor(state.anchorX,state.anchorY).build()
                    }
                    val track=compositorTracks[inputId]?:return OverlaySettings.Builder().build()
                    val scale=track.scale.coerceIn(0.15f,1f)
                    return OverlaySettings.Builder().setAlphaScale(track.opacity.coerceIn(0f,1f)).setScale(scale,scale).setBackgroundFrameAnchor(0f,0f).setOverlayFrameAnchor(0f,0f).build()
                }
            }
            val composition=Composition.Builder(sequences).setVideoCompositorSettings(compositorSettings).build()
            val transformer=Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC).addListener(object:Transformer.Listener{
                override fun onCompleted(composition:Composition,exportResult:ExportResult){
                    releaseOverlays(overlays)
                    temporaryFiles.forEach{runCatching{it.delete()}}
                    val published=publishToMediaStore(output)
                    val renderMs=SystemClock.elapsedRealtime()-exportStartedAtMs
                    onProgress(if(published!=null)"1080p export saved to Movies/JARVIS · ${output.length()} bytes · ${videoTracks.size} video tracks · render ${renderMs} ms" else "1080p export saved in app exports · ${output.length()} bytes · ${videoTracks.size} video tracks · render ${renderMs} ms")
                    onFinished(Result.success(VideoExportResult(output,published)))
                }
                override fun onError(composition:Composition,exportResult:ExportResult,exportException:ExportException){releaseOverlays(overlays);temporaryFiles.forEach{runCatching{it.delete()}};val renderMs=SystemClock.elapsedRealtime()-exportStartedAtMs;onProgress("Export failed: ${exportException.errorCodeName} · elapsed ${renderMs} ms");onFinished(Result.failure(exportException))}
            }).build()
            val clipCount=videoTracks.sumOf{it.segments.size}
            onProgress("Rendering $clipCount clips across ${videoTracks.size} composited video tracks · ${audioTracks.size} parallel SFX tracks · $width×$height · H.264/AAC · MediaCodec…")
            transformer.start(composition,output.absolutePath)
        }catch(e:Exception){releaseOverlays(overlays);temporaryFiles.forEach{runCatching{it.delete()}};onFinished(Result.failure(e))}
    }

    private fun createTransparentFrameFile(width:Int,height:Int):File{
        val file=File.createTempFile("jarvis-overlay-gap-",".png",context.cacheDir)
        val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        try{
            file.outputStream().use{stream->check(bitmap.compress(Bitmap.CompressFormat.PNG,100,stream)){"Could not write transparent overlay timing frame"}}
        }catch(error:Exception){file.delete();throw error}finally{bitmap.recycle()}
        return file
    }

    private fun clipDurationMs(segment:VideoSegment):Long{
        segment.endMs?.let{return (it-segment.startMs).coerceAtLeast(0L)}
        val retriever=MediaMetadataRetriever()
        return try{
            retriever.setDataSource(context,segment.uri)
            ((retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0L)-segment.startMs).coerceAtLeast(0L)
        }catch(_:Exception){0L}finally{runCatching{retriever.release()}}
    }

    private fun createTimedCaptionBitmap(caption:TimedCaption,width:Int,height:Int):Bitmap{
        val bitmapWidth=(width*0.92f).toInt().coerceAtLeast(320)
        val bitmapHeight=(height*0.18f).toInt().coerceAtLeast(150)
        val bitmap=Bitmap.createBitmap(bitmapWidth,bitmapHeight,Bitmap.Config.ARGB_8888)
        renderTimedCaptionBitmap(bitmap,caption,caption.startMs)
        return bitmap
    }

    private fun renderTimedCaptionBitmap(bitmap:Bitmap,caption:TimedCaption,timeMs:Long){
        val canvas=Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT,android.graphics.PorterDuff.Mode.CLEAR)
        val width=bitmap.width.toFloat();val height=bitmap.height.toFloat()
        val background=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=caption.backgroundColorArgb}
        if(caption.backgroundColorArgb!=Color.TRANSPARENT)canvas.drawRoundRect(RectF(0f,0f,width,height),height*0.22f,height*0.22f,background)
        val safeText=caption.text.replace('\n',' ').take(100)
        val words=safeText.split(Regex("\\s+")).filter{it.isNotBlank()}
        val base=Paint(Paint.ANTI_ALIAS_FLAG).apply{typeface=Typeface.create(Typeface.DEFAULT,Typeface.BOLD);textAlign=Paint.Align.CENTER}
        var textSize=height*0.43f*caption.fontScale.coerceIn(0.55f,2.2f)
        base.textSize=textSize
        while(base.measureText(safeText)>width*0.90f&&textSize>height*0.18f){textSize*=0.92f;base.textSize=textSize}
        val centerY=height/2f-(base.ascent()+base.descent())/2f
        if(caption.shadowEnabled)base.setShadowLayer(height*0.055f,0f,height*0.025f,0xCC000000.toInt())
        val activeWord=if(caption.wordByWord&&words.isNotEmpty())(((timeMs-caption.startMs).coerceAtLeast(0L).toFloat()/caption.endMs.minus(caption.startMs).coerceAtLeast(1L))*words.size).toInt().coerceIn(0,words.lastIndex) else -1
        if(caption.wordByWord&&words.size>1){
            val gap=textSize*0.28f
            val widths=words.map{base.measureText(it)}
            val total=widths.sum()+gap*(words.size-1)
            var x=(width-total)/2f
            words.forEachIndexed{index,word->
                val w=widths[index]
                val color=if(index==activeWord)0xFFFFD54F.toInt() else caption.textColorArgb
                val outline=Paint(base).apply{style=Paint.Style.STROKE;strokeWidth=caption.outlineWidth.coerceIn(0f,12f);color=caption.outlineColorArgb;clearShadowLayer()}
                if(caption.outlineWidth>0f)canvas.drawText(word,x+w/2f,centerY,outline)
                base.color=color;canvas.drawText(word,x+w/2f,centerY,base);x+=w+gap
            }
        }else{
            base.color=caption.textColorArgb
            if(caption.outlineWidth>0f){val outline=Paint(base).apply{style=Paint.Style.STROKE;strokeWidth=caption.outlineWidth.coerceIn(0f,12f);color=caption.outlineColorArgb;clearShadowLayer()};canvas.drawText(safeText,width/2f,centerY,outline)}
            canvas.drawText(safeText,width/2f,centerY,base)
        }
    }

    private inner class TimedCaptionBitmapOverlay(private val bitmap:Bitmap,private val caption:TimedCaption):BitmapOverlay(){
        override fun getBitmap(presentationTimeUs:Long):Bitmap {
            if(caption.wordByWord)renderTimedCaptionBitmap(bitmap,caption,presentationTimeUs/1000L)
            return bitmap
        }
        override fun getOverlaySettings(presentationTimeUs:Long):OverlaySettings{
            val state=TimedCaptionPlanner.state(caption,presentationTimeUs/1000L)
            return OverlaySettings.Builder().setAlphaScale(state.alpha).setScale(state.scale,state.scale).setBackgroundFrameAnchor(state.anchorX,state.anchorY).setOverlayFrameAnchor(0f,0f).build()
        }
    }

    private class FadeTransitionBitmapOverlay(private val bitmap:Bitmap,private val durationMs:Long,private val fadeInMs:Long,private val fadeOutMs:Long):BitmapOverlay(){
        override fun getBitmap(presentationTimeUs:Long)=bitmap
        override fun getOverlaySettings(presentationTimeUs:Long):OverlaySettings{
            val alpha=TransitionPlanner.blackAlpha(presentationTimeUs/1000L,durationMs,fadeInMs,fadeOutMs)
            return OverlaySettings.Builder().setAlphaScale(alpha).build()
        }
    }

    private class FlashTransitionBitmapOverlay(private val bitmap:Bitmap,private val durationMs:Long,private val fadeInMs:Long,private val fadeOutMs:Long,private val flashIn:Boolean,private val flashOut:Boolean):BitmapOverlay(){
        override fun getBitmap(presentationTimeUs:Long)=bitmap
        override fun getOverlaySettings(presentationTimeUs:Long):OverlaySettings{
            val time=presentationTimeUs/1000L
            val inAlpha=if(flashIn&&fadeInMs>0L&&time<fadeInMs)0.9f*(1f-time.toFloat()/fadeInMs) else 0f
            val outAlpha=if(flashOut&&fadeOutMs>0L&&time>durationMs-fadeOutMs)0.9f*(time-(durationMs-fadeOutMs)).toFloat()/fadeOutMs else 0f
            return OverlaySettings.Builder().setAlphaScale(maxOf(inAlpha,outAlpha).coerceIn(0f,0.9f)).build()
        }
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
