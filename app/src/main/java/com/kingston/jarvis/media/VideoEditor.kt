package com.kingston.jarvis.media

import android.content.Context
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.PowerManager
import android.provider.MediaStore
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.media.MediaFormat
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.GaussianBlur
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
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EncoderSelector
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Size
import androidx.media3.effect.StaticOverlaySettings
import java.io.File

data class SpeedKeyframe(val timeMs:Long,val speed:Float)
data class VideoExportResult(val file:File,val mediaStoreUri:Uri?)
private data class VideoOutputCheck(val durationMs:Long,val error:String?=null,val actualFps:Int?=null,val actualMime:String?=null,val audioTrackPresent:Boolean=false,val decodedSampleCount:Int=0,val sampleCount:Int=0)

private data class ActiveVideoExport(
    val transformer: Transformer,
    val output: File,
    val journal: VideoExportJournal,
    val handler: Handler,
    val monitor: Runnable,
    var userCancelled: Boolean = false,
    var safetyStopReason: String? = null
)

private object VideoExportActive {
    @Volatile var current: ActiveVideoExport? = null
}

@OptIn(UnstableApi::class)
class SpeedRampProvider(keyframes:List<SpeedKeyframe>):SpeedProvider{
    private val points=keyframes.sortedBy{it.timeMs}.map{SpeedKeyframe(it.timeMs.coerceAtLeast(0L),it.speed.coerceIn(0.25f,4f))}.distinctBy{it.timeMs}.ifEmpty{listOf(SpeedKeyframe(0L,1f))}
    override fun getSpeed(timeUs:Long):Float=points.lastOrNull{it.timeMs*1000L<=timeUs}?.speed?:points.first().speed
    override fun getNextSpeedChangeTimeUs(timeUs:Long):Long=points.firstOrNull{it.timeMs*1000L>timeUs}?.timeMs?.times(1000L)?:C.TIME_UNSET
}

@OptIn(UnstableApi::class)
class VideoEditor(private val context:Context){
    private var processLock: VideoExportProcessLock? = null
    private fun releaseProcessLock(){ processLock?.close(); processLock=null }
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
        if(VideoExportActive.current!=null){onFinished(Result.failure(IllegalStateException("An export is already running. / ஏற்றுமதி ஏற்கனவே இயங்குகிறது.")));return}
        if(project.segments.isEmpty()){onFinished(Result.failure(IllegalArgumentException("At least one main video clip is required")));return}
        if(project.meeshoMode&&project.segments.any{it.productName.isBlank()||it.priceBadge.isBlank()}){onFinished(Result.failure(IllegalArgumentException("Add the supplied product name and individual price badge for every Meesho clip.")));return}
        val videoTracks=VideoTrackPlanner.effectiveTracks(project)
        if(videoTracks.isEmpty()){onFinished(Result.failure(IllegalArgumentException("At least one video track is required")));return}
        if(videoTracks.any{track->track.segments.any{it.motionGraphics.size>8}}){onFinished(Result.failure(IllegalArgumentException("Each clip supports at most eight motion-graphic layers.")));return}
        if(project.vfxGraphs.size>8){onFinished(Result.failure(IllegalArgumentException("At most eight VFX graphs are supported per project.")));return}
        val validatedVfx=project.vfxGraphs.map{VfxGraphRuntime.validate(it)}
        if(validatedVfx.any{!it.valid}){onFinished(Result.failure(IllegalArgumentException("VFX graph rejected · ${validatedVfx.first{result->!result.valid}.error}")));return}
        if(project.vfxGraphs.any{VfxGraphRuntime.exportability(it)!=null}){onFinished(Result.failure(IllegalArgumentException("VFX graph export rejected · ${project.vfxGraphs.first{VfxGraphRuntime.exportability(it)!=null}.let{VfxGraphRuntime.exportability(it)}}")));return}
        val capabilities = runCatching { VideoExportPolicy.detect(context) }.getOrElse { onFinished(Result.failure(IllegalStateException("Could not inspect this device's video codecs. / இந்த சாதனத்தின் வீடியோ கோடெக்குகளைச் சரிபார்க்க முடியவில்லை."))); return }
        val choice = runCatching { VideoExportPolicy.choose(capabilities, project.aspectRatio, VideoExportOverrideStore.get(context)) }.getOrElse { onFinished(Result.failure(it)); return }
        val thermal = VideoExportSafety.thermalStatus(context)
        if (Build.VERSION.SDK_INT >= 29 && thermal >= PowerManager.THERMAL_STATUS_SEVERE) {
            onProgress("Device is too hot to start export; let it cool and retry. / சாதனம் அதிகமாக சூடாக உள்ளது; குளிர்ந்த பிறகு மீண்டும் முயற்சிக்கவும்.")
            onFinished(Result.failure(IllegalStateException("Thermal safety stopped export. / அதிக வெப்பத்தால் ஏற்றுமதி தொடங்கப்படவில்லை."))); return
        }
        if (VideoExportSafety.availableMemoryBytes(context) < 96L * VideoExportPreflight.MIB) {
            onProgress("Not enough free memory; close other apps and retry. / நினைவகம் போதவில்லை; மற்ற செயலிகளை மூடி மீண்டும் முயற்சிக்கவும்.")
            onFinished(Result.failure(IllegalStateException("Low available memory. / பயன்பாட்டிற்கு நினைவகம் போதவில்லை."))); return
        }
        val exportDir=File(context.getExternalFilesDir(null)?:context.filesDir,"exports")
        if(!exportDir.exists()&&!exportDir.mkdirs()){onFinished(Result.failure(IllegalStateException("Could not create the export folder / ஏற்றுமதி கோப்புறையை உருவாக்க முடியவில்லை")));return}
        val estimatedDurationMs = videoTracks.first().segments.sumOf { clipDurationMs(it) }.coerceAtLeast(1L)
        val requiredBytes = VideoExportPreflight.requiredBytes(estimatedDurationMs, choice.width, choice.height, choice.fps)
        val availableBytes = VideoExportPreflight.availableBytes(exportDir)
        if (!VideoExportPreflight.hasEnoughSpace(availableBytes, requiredBytes)) {
            onProgress("Low storage: need about ${requiredBytes / VideoExportPreflight.MIB} MiB, available ${availableBytes / VideoExportPreflight.MIB} MiB. / சேமிப்பிடம் போதவில்லை.")
            onFinished(Result.failure(IllegalStateException("Low storage. Free space and retry. / சேமிப்பிடம் போதவில்லை; இடத்தை காலி செய்து மீண்டும் முயற்சிக்கவும்."))); return
        }
        val output=File(exportDir,"JARVIS-REEL-${choice.width}x${choice.height}-${choice.fps}fps-${System.currentTimeMillis()}.mp4")
        processLock = VideoExportProcessLock.acquire(context.filesDir)
        if (processLock == null) {
            onFinished(Result.failure(IllegalStateException("Another JARVIS export is active in the app or render process.")))
            return
        }
        val journal = VideoExportJournal(context)
        try { journal.begin(output.absolutePath, project) } catch (error: Exception) {
            releaseProcessLock()
            onFinished(Result.failure(IllegalStateException("Could not save export recovery state. / ஏற்றுமதி மீட்பு நிலையைச் சேமிக்க முடியவில்லை.",error)))
            return
        }
        val exportStartedAtMs=SystemClock.elapsedRealtime()
        val audioTracks=AudioTrackPlanner.audibleTracks(AudioTrackPlanner.effectiveTracks(project))
        val audioMixGains=AudioTrackPlanner.safeMixGains(audioTracks)
        val audioWarnings=mutableListOf<String>()
        val audioMeters=mutableListOf<Pair<String,AudioLevelMeterProcessor>>()
        val overlays=mutableListOf<Pair<BitmapOverlay,Bitmap>>()
        val temporaryFiles=mutableListOf<File>()
        try{
            val width=choice.width
            val height=choice.height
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
                    val exposureEv=ColorGradePolicy.normalizedExposureEv(project.exposureEv)
                    if(exposureEv!=0f){
                        val exposureScale=ColorGradePolicy.exposureScale(exposureEv)
                        effects+=RgbAdjustment.Builder().setRedScale(exposureScale).setGreenScale(exposureScale).setBlueScale(exposureScale).build()
                    }
                    val brightness=ColorGradePolicy.normalizedBrightness(project.brightness)
                    if(brightness!=0f)effects+=Brightness(brightness)
                    val contrast=ColorGradePolicy.normalizedContrast(project.contrast)
                    if(contrast!=0f)effects+=Contrast(contrast)
                    if(project.hue!=0f||project.saturation!=0f||project.lightness!=0f){
                        effects+=HslAdjustment.Builder().adjustHue(project.hue.coerceIn(-180f,180f)).adjustSaturation(project.saturation.coerceIn(-100f,100f)).adjustLightness(project.lightness.coerceIn(-100f,100f)).build()
                    }
                    validatedVfx.forEach{validation->validation.orderedNodes.forEach{node->
                        when(node.type){
                            VfxNodeType.COLOR->effects+=HslAdjustment.Builder()
                                .adjustHue((node.parameters["hue"]?:0f).coerceIn(-180f,180f))
                                .adjustSaturation((node.parameters["saturation"]?:0f).coerceIn(-100f,100f))
                                .adjustLightness((node.parameters["lightness"]?:0f).coerceIn(-100f,100f)).build()
                            VfxNodeType.TRANSFORM->{
                                val scale=(node.parameters["scale"]?:1f).coerceIn(0.5f,2f)
                                val translateX=(node.parameters["x"]?:0f).coerceIn(-0.5f,0.5f)
                                val translateY=(node.parameters["y"]?:0f).coerceIn(-0.5f,0.5f)
                                effects+=MatrixTransformation { _ -> Matrix().apply { setScale(scale,scale,width*0.5f,height*0.5f); postTranslate(translateX*width,translateY*height) } }
                            }
                            VfxNodeType.BLUR->effects+=GaussianBlur(VfxGraphRuntime.normalizedBlurSigma(node.parameters["sigma"]?:4f))
                            VfxNodeType.INPUT,VfxNodeType.OUTPUT->Unit
                        }
                    }}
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
                    segment.motionGraphics.filter{it.text.isNotBlank()&&it.startMs>=0L&&it.endMs>it.startMs}.forEach{graphic->
                        val graphicBitmap=createMotionGraphicBitmap(graphic,width,height)
                        val graphicOverlay=MotionGraphicBitmapOverlay(graphicBitmap,graphic)
                        overlays+=graphicOverlay to graphicBitmap
                        segmentOverlays+=graphicOverlay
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
                    if(!removeSourceAudio){val meter=AudioLevelMeterProcessor();audioMeters+="Source audio" to meter;audioProcessors+=meter}
                    EditedMediaItem.Builder(media).setFrameRate(choice.fps).setRemoveAudio(removeSourceAudio).setEffects(Effects(audioProcessors,effects)).build()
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
                            sequenceBuilder.addItem(EditedMediaItem.Builder(blankMedia).setDurationUs(placement.startMs*1000L).setFrameRate(choice.fps).setRemoveAudio(true).build())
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
                        val blankItem=EditedMediaItem.Builder(blankMedia).setDurationUs(trackOffsetMs*1000L).setFrameRate(choice.fps).setRemoveAudio(true).build()
                        sequenceBuilder.addItem(blankItem)
                    }
                    sequenceBuilder.addItems(videoItems)
                    val inputId=sequences.size
                    sequences+=sequenceBuilder.build()
                    compositorTracks[inputId]=track
                }
            }
            audioTracks.forEachIndexed{trackIndex,track->
                val gain=audioMixGains.getOrElse(trackIndex){AudioTrackPlanner.normalizedGain(track.gain)}
                val sfxItems=track.clips.map{uri->
                    val mixer=ChannelMixingAudioProcessor().apply{
                        // Register a unity-channel-count matrix for common mono through 7.1 inputs.
                        // Scaling the identity matrix applies the track gain without changing layout.
                        for(channels in 1..8){
                            AudioTrackPlanner.balanceCoefficients(channels,gain,track.pan)?.let { coefficients ->
                                putChannelMixingMatrix(ChannelMixingMatrix(channels,channels,coefficients))
                            }
                        }
                    }
                    val durationMs=audioDurationMs(uri)
                    val fadeOutMs=if(durationMs>0L)AudioEnvelopePlanner.boundedFadeMs(track.fadeOutMs) else 0L
                    if(track.fadeOutMs>0L&&durationMs<=0L)audioWarnings+="Fade-out skipped for ${track.name}: source duration metadata unavailable."
                    val processors=mutableListOf<androidx.media3.common.audio.AudioProcessor>(mixer)
                    if(track.fadeInMs>0L||fadeOutMs>0L)processors+=FadeAudioProcessor(track.fadeInMs,fadeOutMs,durationMs)
                    val meter=AudioLevelMeterProcessor();audioMeters+=track.name to meter;processors+=meter
                    EditedMediaItem.Builder(MediaItem.fromUri(uri))
                        .setRemoveVideo(true)
                        .setEffects(Effects(processors, emptyList()))
                        .build()
                }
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
                        return StaticOverlaySettings.Builder().setAlphaScale(state.alpha).setScale(state.scale,state.scale).setBackgroundFrameAnchor(0f,0f).setOverlayFrameAnchor(state.anchorX,state.anchorY).build()
                    }
                    val track=compositorTracks[inputId]?:return StaticOverlaySettings.Builder().build()
                    val scale=track.scale.coerceIn(0.15f,1f)
                    return StaticOverlaySettings.Builder().setAlphaScale(track.opacity.coerceIn(0f,1f)).setScale(scale,scale).setBackgroundFrameAnchor(0f,0f).setOverlayFrameAnchor(0f,0f).build()
                }
            }
            val composition=Composition.Builder(sequences).setVideoCompositorSettings(compositorSettings).build()
            val encoderFactory=DefaultEncoderFactory.Builder(context)
                .setVideoEncoderSelector(EncoderSelector.DEFAULT)
                .setEnableFallback(true)
                .build()
            val transformer=Transformer.Builder(context).setEncoderFactory(encoderFactory).setVideoMimeType(choice.mime).setAudioMimeType(MimeTypes.AUDIO_AAC).addListener(object:Transformer.Listener{
                override fun onCompleted(composition:Composition,exportResult:ExportResult){
                    stopSafetyMonitor()
                    releaseOverlays(overlays)
                    temporaryFiles.forEach{runCatching{it.delete()}}
                    VideoExportActive.current = null
                    val renderMs=SystemClock.elapsedRealtime()-exportStartedAtMs
                    val audioWarningSuffix=audioWarnings.takeIf{it.isNotEmpty()}?.joinToString(prefix=" · Warnings: ",separator="; ").orEmpty()
                    val actualEncoder = runCatching {
                        exportResult.javaClass.methods.firstOrNull { it.name == "getVideoEncoderName" }?.invoke(exportResult)?.toString()
                            ?: exportResult.javaClass.fields.firstOrNull { it.name == "videoEncoderName" }?.get(exportResult)?.toString()
                    }.getOrNull()
                    Thread({
                        try {
                        val verification = verifyOutput(output, width, height, estimatedDurationMs, audioTracks.isNotEmpty())
                        if (verification.error != null) {
                            VideoExportSpeedLog.write(context, choice, verification.durationMs.takeIf { it > 0L } ?: estimatedDurationMs, renderMs, actualEncoder, null, "VERIFY_FAILED")
                            output.delete(); journal.fail()
                            Handler(Looper.getMainLooper()).post {
                                releaseProcessLock()
                                onProgress("Export verification failed: ${verification.error} / ஏற்றுமதி சரிபார்ப்பு தோல்வியடைந்தது.")
                                onFinished(Result.failure(IllegalStateException(verification.error)))
                            }
                        } else {
                            VideoExportSpeedLog.write(context, choice, verification.durationMs, renderMs, actualEncoder, capabilities.codecs.firstOrNull { it.encoder && it.name == actualEncoder }?.hardware, actualFps = verification.actualFps, actualMime = verification.actualMime)
                            journal.complete()
                            val published=publishToMediaStore(output)
                            val audioMeterSummary=AudioLevelReport.summary(audioMeters.map{it.first to it.second.snapshot()})
                            val audioMeterSuffix=audioMeterSummary?.let{" · Per-track pre-mix PCM sample peak/RMS (dBFS, not LUFS/true peak): $it"}?:" · Per-track audio meter unavailable"
                            Handler(Looper.getMainLooper()).post {
                                releaseProcessLock()
                                onProgress(if(published!=null)"Verified ${width}×${height} · ${verification.durationMs}ms · ${verification.actualFps?.let{"${it}fps"}?:"fps unavailable"} · decoded frames ${verification.decodedSampleCount}/${verification.sampleCount} · audio track ${if(verification.audioTrackPresent)"present" else "absent"} · export saved to Movies/JARVIS · ${output.length()} bytes · ${renderMs} ms$audioWarningSuffix$audioMeterSuffix" else "Verified ${width}×${height} · ${verification.durationMs}ms · ${verification.actualFps?.let{"${it}fps"}?:"fps unavailable"} · decoded frames ${verification.decodedSampleCount}/${verification.sampleCount} · audio track ${if(verification.audioTrackPresent)"present" else "absent"} · export saved in app exports · ${output.length()} bytes · ${renderMs} ms$audioWarningSuffix$audioMeterSuffix")
                                onFinished(Result.success(VideoExportResult(output,published)))
                            }
                        }
                        } catch (error: Exception) {
                            output.delete()
                            journal.fail()
                            Handler(Looper.getMainLooper()).post {
                                releaseProcessLock()
                                onProgress("Export finalization failed: ${error.message ?: "unknown error"}")
                                onFinished(Result.failure(error))
                            }
                        }
                    },"JarvisExportFinalize").start()

                }
                override fun onError(composition:Composition,exportResult:ExportResult,exportException:ExportException){
                    stopSafetyMonitor();releaseOverlays(overlays);temporaryFiles.forEach{runCatching{it.delete()}};output.delete()
                    val active=VideoExportActive.current
                    val reason=active?.safetyStopReason
                    if(active?.userCancelled==true)journal.cancel() else if(reason==null)journal.fail()
                    val renderMs=SystemClock.elapsedRealtime()-exportStartedAtMs
                    val message=when { active?.userCancelled==true -> "Export cancelled. / ஏற்றுமதி ரத்து செய்யப்பட்டது."; reason!=null -> reason; else -> "Export failed: ${exportException.errorCodeName}. / ஏற்றுமதி தோல்வியடைந்தது." }
                    VideoExportSpeedLog.write(context, choice, estimatedDurationMs, renderMs, null, null, if(active?.userCancelled==true)"CANCELLED" else if(reason!=null)"SAFETY_STOP" else "FAILED")
                    onProgress("$message · ${renderMs} ms")
                    VideoExportActive.current=null
                    releaseProcessLock()
                    onFinished(Result.failure(IllegalStateException(message,exportException)))
                }
            }).build()
            val handler = Handler(Looper.getMainLooper())
            lateinit var monitor: Runnable
            monitor = Runnable {
                val current = VideoExportActive.current
                if (current != null && current.transformer === transformer) {
                    val thermalNow = VideoExportSafety.thermalStatus(context)
                    val memoryNow = VideoExportSafety.availableMemoryBytes(context)
                    val stopReason = VideoExportSafetyPolicy.stopReason(Build.VERSION.SDK_INT >= 29, thermalNow, memoryNow)
                    val reason = when(stopReason) {
                        "THERMAL" -> "Export stopped for thermal safety. Let the phone cool, then resume. / அதிக வெப்பத்தால் ஏற்றுமதி நிறுத்தப்பட்டது; குளிர்ந்த பிறகு Resume செய்யவும்."
                        "MEMORY" -> "Export stopped because available memory became critically low. Resume after closing other apps. / நினைவகம் மிகவும் குறைந்ததால் ஏற்றுமதி நிறுத்தப்பட்டது."
                        else -> null
                    }
                    if (reason != null) { current.safetyStopReason=reason; transformer.cancel() }
                    else handler.postDelayed(monitor, 3000L)
                }
            }
            VideoExportActive.current=ActiveVideoExport(transformer,output,journal,handler,monitor)
            handler.postDelayed(monitor,3000L)
            val clipCount=videoTracks.sumOf{it.segments.size}
            onProgress("Rendering $clipCount clips · ${videoTracks.size} video tracks · ${audioTracks.size} SFX tracks · ${width}×${height} · ${choice.fps}fps · ${if(choice.mime==android.media.MediaFormat.MIMETYPE_VIDEO_HEVC)"HEVC" else "H.264"} · ${when(choice.preferredHardware){true->"hardware preferred";false->"software fallback available";null->"platform encoder selector"}}…")
            transformer.start(composition,output.absolutePath)
        }catch(e:Exception){
            VideoExportActive.current?.takeIf { it.output == output }?.let { active -> active.handler.removeCallbacks(active.monitor) }
            if(VideoExportActive.current?.output==output)VideoExportActive.current=null
            releaseProcessLock()
            journal.fail();output.delete();releaseOverlays(overlays);temporaryFiles.forEach{runCatching{it.delete()}}
            VideoExportSpeedLog.write(context, choice, estimatedDurationMs, SystemClock.elapsedRealtime()-exportStartedAtMs, null, null, "SETUP_FAILED")
            onFinished(Result.failure(e))
        }
    }

    private fun stopSafetyMonitor(){
        VideoExportActive.current?.let{it.handler.removeCallbacks(it.monitor)}
    }

    private fun verifyOutput(file:File,width:Int,height:Int,expectedDurationMs:Long,expectedAudioTrack:Boolean):VideoOutputCheck{
        if(!file.isFile||file.length()<=0L)return VideoOutputCheck(0L,"Export output file is missing or empty.")
        val retriever=MediaMetadataRetriever()
        return try{
            retriever.setDataSource(file.absolutePath)
            val duration=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0L
            val encodedWidth=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()?:0
            val encodedHeight=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()?:0
            val rotation=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()?:0
            val metadataError=VideoExportVerificationPolicy.error(width,height,expectedDurationMs,encodedWidth,encodedHeight,rotation,duration)
            val sampleTimes=VideoExportVerificationPolicy.sampleTimes(duration)
            var decodedSampleCount=0
            sampleTimes.forEach{timeMs->
                val frame=runCatching{
                    if(Build.VERSION.SDK_INT>=27)retriever.getScaledFrameAtTime(timeMs*1000L,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,64,36)
                    else retriever.getFrameAtTime(timeMs*1000L,MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }.getOrNull()
                if(frame!=null){
                    try{if(frame.width>0&&frame.height>0)decodedSampleCount++}
                    finally{runCatching{frame.recycle()}}
                }
            }
            val extractor=MediaExtractor()
            var hasVideoTrack=false
            var hasAudioTrack=false
            var actualMime:String?=null
            var actualFps:Int?=null
            try{
                extractor.setDataSource(file.absolutePath)
                for(index in 0 until extractor.trackCount){
                    val format=extractor.getTrackFormat(index)
                    val mime=format.getString(MediaFormat.KEY_MIME).orEmpty()
                    if(mime.startsWith("video/")){
                        hasVideoTrack=true
                        if(actualMime==null){
                            actualMime=mime
                            actualFps=if(format.containsKey(MediaFormat.KEY_FRAME_RATE))format.getInteger(MediaFormat.KEY_FRAME_RATE).takeIf{it>0}else null
                        }
                    }
                    if(mime.startsWith("audio/"))hasAudioTrack=true
                }
            }finally{runCatching{extractor.release()}}
            val streamError=VideoExportVerificationPolicy.streamError(hasVideoTrack,expectedAudioTrack,hasAudioTrack,decodedSampleCount,sampleTimes.size)
            VideoOutputCheck(duration,metadataError?:streamError,actualFps,actualMime,hasAudioTrack,decodedSampleCount,sampleTimes.size)
        }catch(error:Exception){VideoOutputCheck(0L,"Export verification failed: ${error.message?:"could not read or decode output metadata"}.")}
        finally{runCatching{retriever.release()}}
    }

    companion object {
        fun isExportRunning():Boolean = VideoExportActive.current != null
        fun cancelCurrentExport(){
            val active=VideoExportActive.current?:return
            active.userCancelled=true
            active.transformer.cancel()
        }
    }

    private fun createTransparentFrameFile(width:Int,height:Int):File{
        val file=File.createTempFile("jarvis-overlay-gap-",".png",context.cacheDir)
        val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        try{
            file.outputStream().use{stream->check(bitmap.compress(Bitmap.CompressFormat.PNG,100,stream)){"Could not write transparent overlay timing frame"}}
        }catch(error:Exception){file.delete();throw error}finally{bitmap.recycle()}
        return file
    }

    private fun audioDurationMs(uri:Uri):Long{
        val extractor=MediaExtractor()
        return try{
            extractor.setDataSource(context,uri,null)
            var durationMs=0L
            for(index in 0 until extractor.trackCount){
                val format=extractor.getTrackFormat(index)
                if(format.getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true&&format.containsKey(MediaFormat.KEY_DURATION)){
                    durationMs=(format.getLong(MediaFormat.KEY_DURATION)/1000L).coerceAtLeast(0L)
                    break
                }
            }
            durationMs
        }catch(_:Exception){0L}finally{runCatching{extractor.release()}}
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
                var color=if(index==activeWord)0xFFFFD54F.toInt() else caption.textColorArgb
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
            return StaticOverlaySettings.Builder().setAlphaScale(state.alpha).setScale(state.scale,state.scale).setBackgroundFrameAnchor(state.anchorX,state.anchorY).setOverlayFrameAnchor(0f,0f).build()
        }
    }

    private fun createMotionGraphicBitmap(graphic:MotionGraphic,width:Int,height:Int):Bitmap{
        val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap)
        val centerX=width*graphic.positionX.coerceIn(0.05f,0.95f)
        val centerY=height*graphic.positionY.coerceIn(0.05f,0.95f)
        val type=graphic.type.uppercase()
        val maxWidth=width*0.84f
        val titleSize=(height*0.052f*graphic.fontScale.coerceIn(0.4f,2.2f)).coerceIn(24f,150f)
        val subtitleSize=(titleSize*0.42f).coerceAtLeast(16f)
        val title=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.WHITE;typeface=Typeface.create(Typeface.DEFAULT,Typeface.BOLD);textSize=titleSize;setShadowLayer(titleSize*0.10f,0f,titleSize*0.04f,0xCC000000.toInt())}
        val subtitle=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=0xFFEAF4FF.toInt();typeface=Typeface.create(Typeface.DEFAULT,Typeface.NORMAL);textSize=subtitleSize}
        val safeText=graphic.text.replace('\n',' ').take(72)
        val safeSubtitle=graphic.subtitle.replace('\n',' ').take(96)
        while(title.measureText(safeText)>maxWidth&&title.textSize>20f)title.textSize*=0.92f
        val textWidth=title.measureText(safeText)
        val subWidth=if(safeSubtitle.isBlank())0f else minOf(maxWidth,subtitle.measureText(safeSubtitle))
        val contentWidth=maxOf(textWidth,subWidth)
        val padX=titleSize*0.38f
        val padY=titleSize*0.30f
        val boxHeight=titleSize*1.55f+(if(safeSubtitle.isBlank())0f else subtitleSize*1.65f)
        val box=RectF(centerX-contentWidth/2f-padX,centerY-boxHeight/2f-padY,centerX+contentWidth/2f+padX,centerY+boxHeight/2f+padY)
        if(type in setOf("LOWER_THIRD","CALLOUT","GLASS_CARD","HUD_LABEL")){
            val bg=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=graphic.backgroundColorArgb}
            val radius=if(type=="HUD_LABEL")titleSize*0.18f else titleSize*0.32f
            canvas.drawRoundRect(box,radius,radius,bg)
            val accent=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=graphic.accentColorArgb;strokeWidth=(titleSize*0.09f).coerceAtLeast(3f);strokeCap=Paint.Cap.ROUND}
            if(type=="LOWER_THIRD")canvas.drawLine(box.left,box.top+radius,box.left,box.bottom-radius,accent)
            else canvas.drawRoundRect(RectF(box.left,box.top,box.left+titleSize*0.12f,box.bottom),radius,radius,accent)
        }else if(type=="OUTLINE_TITLE"){
            val stroke=Paint(title).apply{style=Paint.Style.STROKE;strokeWidth=(titleSize*0.08f).coerceAtLeast(2f);color=graphic.backgroundColorArgb;clearShadowLayer()}
            canvas.drawText(safeText,centerX-textWidth/2f,centerY+titleSize*0.30f,stroke)
        }
        title.color=if(type=="ACCENT_TITLE")graphic.accentColorArgb else Color.WHITE
        canvas.drawText(safeText,centerX-textWidth/2f,centerY+(if(safeSubtitle.isBlank()) titleSize*0.34f else -subtitleSize*0.12f),title)
        if(safeSubtitle.isNotBlank())canvas.drawText(safeSubtitle,centerX-subWidth/2f,centerY+titleSize*0.88f,subtitle)
        return bitmap
    }

    private class MotionGraphicBitmapOverlay(private val bitmap:Bitmap,private val graphic:MotionGraphic):BitmapOverlay(){
        override fun getBitmap(presentationTimeUs:Long)=bitmap
        override fun getOverlaySettings(presentationTimeUs:Long):OverlaySettings{
            val state=MotionGraphicsPlanner.state(graphic,presentationTimeUs/1000L)
            return StaticOverlaySettings.Builder().setAlphaScale(state.alpha).setScale(state.scale,state.scale)
                .setBackgroundFrameAnchor(state.anchorX,state.anchorY).setOverlayFrameAnchor(0f,0f).build()
        }
    }

    private class FadeTransitionBitmapOverlay(private val bitmap:Bitmap,private val durationMs:Long,private val fadeInMs:Long,private val fadeOutMs:Long):BitmapOverlay(){
        override fun getBitmap(presentationTimeUs:Long)=bitmap
        override fun getOverlaySettings(presentationTimeUs:Long):OverlaySettings{
            val alpha=TransitionPlanner.blackAlpha(presentationTimeUs/1000L,durationMs,fadeInMs,fadeOutMs)
            return StaticOverlaySettings.Builder().setAlphaScale(alpha).build()
        }
    }

    private class FlashTransitionBitmapOverlay(private val bitmap:Bitmap,private val durationMs:Long,private val fadeInMs:Long,private val fadeOutMs:Long,private val flashIn:Boolean,private val flashOut:Boolean):BitmapOverlay(){
        override fun getBitmap(presentationTimeUs:Long)=bitmap
        override fun getOverlaySettings(presentationTimeUs:Long):OverlaySettings{
            val time=presentationTimeUs/1000L
            val inAlpha=if(flashIn&&fadeInMs>0L&&time<fadeInMs)0.9f*(1f-time.toFloat()/fadeInMs) else 0f
            val outAlpha=if(flashOut&&fadeOutMs>0L&&time>durationMs-fadeOutMs)0.9f*(time-(durationMs-fadeOutMs)).toFloat()/fadeOutMs else 0f
            return StaticOverlaySettings.Builder().setAlphaScale(maxOf(inAlpha,outAlpha).coerceIn(0f,0.9f)).build()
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
