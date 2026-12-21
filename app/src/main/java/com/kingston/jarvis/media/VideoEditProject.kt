package com.kingston.jarvis.media

import android.net.Uri

data class VideoSegment(
    val uri:Uri,
    val startMs:Long=0L,
    val endMs:Long?=null,
    val speed:Float=1f,
    val speedRamp:Boolean=false,
    val productName:String="",
    val priceBadge:String="",
    val suppliedDetails:String="",
    val motionPreset:String="NONE",
    val motionKeyframes:List<MotionKeyframe> = emptyList(),
    val timedCaptions:List<TimedCaption> = emptyList(),
    val transitionInMs:Long=0L,
    val transitionOutMs:Long=0L,
    val transitionTypeIn:String="FADE_BLACK",
    val transitionTypeOut:String="FADE_BLACK",
    val speedKeyframes:List<SpeedKeyframe> = emptyList(),
    val motionGraphics:List<MotionGraphic> = emptyList()
)

data class VideoEditProject(
    val segments:List<VideoSegment> = emptyList(),
    val sfxUris:List<Uri> = emptyList(),
    val aspectRatio:String = "9:16",
    val speed:Float = 1f,
    val speedRamp:Boolean = false,
    val saturation:Float = 0f,
    val lightness:Float = 0f,
    val hue:Float = 0f,
    val title:String = "",
    val caption:String = "",
    val meeshoMode:Boolean = true,
    val muteSourceAudio:Boolean = true,
    val audioTracks:List<AudioTrack> = emptyList(),
    val beatBpm:Float = 120f,
    val videoTracks:List<VideoTrack> = emptyList(),
    val vfxGraphs:List<VfxGraph> = emptyList(),
    val exposureEv:Float = 0f,
    val brightness:Float = 0f,
    val contrast:Float = 0f
)

data class AudioTrack(val name:String,val clips:List<Uri>,val gain:Float=1f,val fadeInMs:Long=0L,val fadeOutMs:Long=0L,val muted:Boolean=false,val soloed:Boolean=false,val pan:Float=0f)
data class VideoTrack(val name:String,val segments:List<VideoSegment>,val offsetMs:Long=0L,val opacity:Float=0.85f,val scale:Float=0.38f)
data class TimedCaption(
    val text:String,val startMs:Long,val endMs:Long,val animation:String="FADE",val positionX:Float=0f,val positionY:Float=-0.76f,val fontScale:Float=1f,
    val stylePreset:String="POP_BOUNCE_OUTLINE_SHADOW",val textColorArgb:Int=0xFFFFFFFF.toInt(),val outlineColorArgb:Int=0xFF07182A.toInt(),
    val backgroundColorArgb:Int=0xD807182A.toInt(),val outlineWidth:Float=3f,val shadowEnabled:Boolean=true,val wordByWord:Boolean=false
)
data class TimedCaptionVisualState(val alpha:Float,val scale:Float,val anchorY:Float,val anchorX:Float=0f)

object VideoTrackPlanner {
    fun compositedTrackCount(mainClipCount:Int,overlayTrackClipCounts:List<Int>):Int=(if(mainClipCount>0)1 else 0)+overlayTrackClipCounts.count{it>0}
    fun effectiveTracks(project:VideoEditProject):List<VideoTrack> = buildList {
        if(project.segments.isNotEmpty())add(VideoTrack("Main Video",project.segments,0L,1f,1f))
        addAll(project.videoTracks.filter{it.segments.isNotEmpty()})
    }
}

object TimedCaptionPlanner {
    val animations=listOf("FADE","POP","SLIDE","POP_BOUNCE","SLIDE_UP","WORD_HIGHLIGHT")
    fun state(caption:TimedCaption,timeMs:Long,fadeMs:Long=220L):TimedCaptionVisualState {
        if(caption.endMs<=caption.startMs||timeMs<caption.startMs||timeMs>caption.endMs)return TimedCaptionVisualState(0f,1f,caption.positionY,caption.positionX)
        val fade=fadeMs.coerceAtLeast(1L)
        val fadeIn=((timeMs-caption.startMs).toFloat()/fade).coerceIn(0f,1f)
        val fadeOut=((caption.endMs-timeMs).toFloat()/fade).coerceIn(0f,1f)
        val alpha=minOf(fadeIn,fadeOut)
        val animation=caption.animation.uppercase()
        val progress=((timeMs-caption.startMs).toFloat()/fade).coerceIn(0f,1f)
        val bounce=if(animation=="POP_BOUNCE") (1f+0.22f*kotlin.math.sin(progress*kotlin.math.PI.toFloat()).toFloat()*(1f-progress)) else 0f
        val scale=when(animation){"POP","POP_BOUNCE"->0.72f+0.28f*alpha+bounce;else->1f}
        val anchorY=if(animation=="SLIDE"||animation=="SLIDE_UP")caption.positionY-0.18f*(1f-alpha) else caption.positionY
        return TimedCaptionVisualState(alpha,scale,anchorY,caption.positionX)
    }
}

data class TransitionVisualState(val alpha:Float=1f,val scale:Float=1f,val anchorX:Float=0f,val anchorY:Float=0f,val rotationDegrees:Float=0f,val flashAlpha:Float=0f)

data class TimelineClipPlacement(val index:Int,val startMs:Long,val durationMs:Long,val overlapBeforeMs:Long)

object ClipTransitionPlanner {
    val supportedTypes=listOf("NONE","CROSSFADE","ZOOM_IN","ZOOM_OUT","SWIPE_LEFT","SLIDE_UP","WHIP","FLASH","GLITCH")

    fun timeline(durationsMs:List<Long>,transitionInMs:List<Long>,transitionOutMs:List<Long>,transitionInTypes:List<String> = emptyList(),transitionOutTypes:List<String> = emptyList()):List<TimelineClipPlacement>{
        var cursor=0L
        return durationsMs.mapIndexed { index,duration ->
            val incomingType=transitionInTypes.getOrElse(index){"CROSSFADE"}
            val outgoingType=transitionOutTypes.getOrElse(index-1){"CROSSFADE"}
            val compatible=index>0&&incomingType==outgoingType&&incomingType in supportedTypes&&incomingType!="NONE"
            val overlap=if(!compatible)0L else minOf(transitionInMs.getOrElse(index){0L},transitionOutMs.getOrElse(index-1){0L},duration/2L,durationsMs[index-1]/2L).coerceAtLeast(0L)
            val start=(cursor-overlap).coerceAtLeast(0L)
            cursor=start+duration.coerceAtLeast(0L)
            TimelineClipPlacement(index,start,duration.coerceAtLeast(0L),overlap)
        }
    }

    fun visual(type:String,timeMs:Long,durationMs:Long,transitionInMs:Long,transitionOutMs:Long):TransitionVisualState{
        val duration=durationMs.coerceAtLeast(1L)
        val incoming=if(transitionInMs>0L&&timeMs<transitionInMs) (timeMs.toFloat()/transitionInMs).coerceIn(0f,1f) else 1f
        val outgoing=if(transitionOutMs>0L&&timeMs>duration-transitionOutMs) ((duration-timeMs).toFloat()/transitionOutMs).coerceIn(0f,1f) else 1f
        val progress=minOf(incoming,outgoing)
        val entering=timeMs<transitionInMs
        val leaving=transitionOutMs>0L&&timeMs>duration-transitionOutMs
        val p=if(leaving)outgoing else incoming
        return when(type.uppercase()){
            "CROSSFADE"->TransitionVisualState(alpha=progress)
            "ZOOM_IN"->TransitionVisualState(alpha=progress,scale=if(entering)1.28f-0.28f*p else 1f+0.18f*(1f-p))
            "ZOOM_OUT"->TransitionVisualState(alpha=progress,scale=if(entering)0.72f+0.28f*p else 1f+0.25f*(1f-p))
            "SWIPE_LEFT"->TransitionVisualState(alpha=progress,anchorX=if(entering)1f-p else -(1f-p))
            "SLIDE_UP"->TransitionVisualState(alpha=progress,anchorY=if(entering)1f-p else -(1f-p))
            "WHIP"->TransitionVisualState(alpha=progress,scale=1.08f,anchorX=if(entering)0.35f*(1f-p) else -0.35f*(1f-p),rotationDegrees=if(entering)-9f*(1f-p) else 9f*(1f-p))
            "FLASH"->TransitionVisualState(alpha=progress,flashAlpha=if(entering)0.9f*(1f-p) else 0.9f*(1f-p))
            "GLITCH"->{val jitter=if(progress<1f) (((timeMs/35L)%2L)*2L-1L).toFloat()*0.018f else 0f;TransitionVisualState(alpha=progress,anchorX=jitter,scale=1.01f)}
            else->TransitionVisualState()
        }
    }
}

object TransitionPlanner {
    fun blackAlpha(timeMs:Long,durationMs:Long,fadeInMs:Long,fadeOutMs:Long):Float {
        val duration=durationMs.coerceAtLeast(1L)
        val time=timeMs.coerceIn(0L,duration)
        val fadeIn=fadeInMs.coerceIn(0L,duration/2L)
        val fadeOut=fadeOutMs.coerceIn(0L,duration/2L)
        val fromBlack=if(fadeIn>0L&&time<fadeIn)1f-time.toFloat()/fadeIn else 0f
        val toBlack=if(fadeOut>0L&&time>duration-fadeOut)(time-(duration-fadeOut)).toFloat()/fadeOut else 0f
        return maxOf(fromBlack,toBlack).coerceIn(0f,1f)
    }
}

data class MotionKeyframe(val timeMs:Long,val scale:Float,val translateX:Float=0f,val translateY:Float=0f)

data class MeeshoProduct(val name:String,val price:String,val suppliedDetails:String="")

object MeeshoReelPromptBuilder {
    private fun safeCategoryText(value:String)=Regex("(?i)\\bTEES?\\b").replace(value,"T-SHIRTS")
    const val REQUIRED_CAPTION = "Comment \"LINK\" to get products in DM! @meeshoapp"

    fun build(products:List<MeeshoProduct>):String {
        require(products.isNotEmpty()&&products.all{it.name.isNotBlank()&&it.price.isNotBlank()}) { "Add a supplied product name and price for every scene." }
        return buildString {
            appendLine("VIDEO CONFIGURATION")
            appendLine("Framing: portrait composition; keep the product centered and fully visible.")
            appendLine("Audience: Tamil Nadu · natural Thunglish wording for on-screen dialogue; text only, not spoken")
            appendLine("Audio: NO music and NO voiceover. Use original sound effects (SFX) only.")
            appendLine("Editing: fast clean cuts, product close-ups, clear individual price badge for every product.")
            appendLine("Graphics: medium-size product labels, price badges and captions; keep them readable and do not cover the garment.")
            appendLine("Accuracy: use only product names, prices and details supplied below. Do not invent fabric, quality, discount, delivery, ratings or benefits.")
            appendLine("Use the category label T-SHIRTS consistently; do not use alternate category wording.")
            products.forEachIndexed { index,product ->
                appendLine()
                appendLine("SCENE ${index+1}")
                appendLine("Product: ${safeCategoryText(product.name)}")
                appendLine("Category: T-SHIRTS")
                appendLine("Price badge: ${product.price}")
                if(product.suppliedDetails.isNotBlank())appendLine("Supplied details only: ${safeCategoryText(product.suppliedDetails)}")
                appendLine("Visual: show the actual supplied product clearly; use a close-up and one full-product view.")
                appendLine("On-screen Thunglish dialogue (silent text, not spoken): \"Indha product details paarunga. Price: ${product.price}.\"")
                appendLine("SFX: subtle original whoosh/click only; no music or voice.")
            }
            appendLine()
            appendLine("CAPTION")
            appendLine(REQUIRED_CAPTION)
            appendLine("Do not add unsupported product claims. The user will manually tap Instagram Share.")
        }
    }
}


data class ClipMotionFrame(val scale:Float,val translateX:Float,val translateY:Float)

/** Deterministic per-clip camera motion; values are normalized for Media3's texture matrix. */
object ClipMotionPlanner {
    val presets=listOf("NONE","SLOW_ZOOM_IN","SLOW_ZOOM_OUT","PAN_LEFT","PAN_RIGHT")

    fun frame(preset:String,timeUs:Long,durationMs:Long):ClipMotionFrame {
        if(preset !in presets || preset=="NONE") return ClipMotionFrame(1f,0f,0f)
        val durationUs=durationMs.coerceAtLeast(1L)*1000L
        val progress=(timeUs.coerceAtLeast(0L).toDouble()/durationUs).coerceIn(0.0,1.0).toFloat()
        return when(preset) {
            "SLOW_ZOOM_IN" -> ClipMotionFrame(1f+0.12f*progress,0f,0f)
            "SLOW_ZOOM_OUT" -> ClipMotionFrame(1.12f-0.12f*progress,0f,0f)
            "PAN_LEFT" -> ClipMotionFrame(1.12f,0.12f*progress-0.06f,0f)
            "PAN_RIGHT" -> ClipMotionFrame(1.12f,0.06f-0.12f*progress,0f)
            else -> ClipMotionFrame(1f,0f,0f)
        }
    }
}


/** Linear interpolation between explicit transform keyframes for one clip. */
object MotionKeyframePlanner {
    fun frame(keyframes:List<MotionKeyframe>,timeUs:Long):ClipMotionFrame {
        val points=keyframes.sortedBy{it.timeMs}.distinctBy{it.timeMs}.ifEmpty{return ClipMotionFrame(1f,0f,0f)}
        val timeMs=timeUs.coerceAtLeast(0L)/1000L
        val before=points.lastOrNull{it.timeMs<=timeMs}?:points.first()
        val after=points.firstOrNull{it.timeMs>timeMs}?:before
        if(before===after||after.timeMs<=before.timeMs)return ClipMotionFrame(before.scale.coerceIn(0.5f,2f),before.translateX.coerceIn(-0.5f,0.5f),before.translateY.coerceIn(-0.5f,0.5f))
        val t=((timeMs-before.timeMs).toFloat()/(after.timeMs-before.timeMs).toFloat()).coerceIn(0f,1f)
        fun mix(a:Float,b:Float)=a+(b-a)*t
        return ClipMotionFrame(mix(before.scale,after.scale).coerceIn(0.5f,2f),mix(before.translateX,after.translateX).coerceIn(-0.5f,0.5f),mix(before.translateY,after.translateY).coerceIn(-0.5f,0.5f))
    }
}

/** Manual BPM grid; this snaps trim points, it does not claim automatic beat detection. */
object BeatCutPlanner {
    fun snapToBeat(timeMs:Long,bpm:Float):Long {
        val safeBpm=bpm.coerceIn(40f,240f)
        val beatMs=60_000.0/safeBpm.toDouble()
        return (kotlin.math.round(timeMs.coerceAtLeast(0L)/beatMs)*beatMs).toLong().coerceAtLeast(0L)
    }
}

object AudioTrackPlanner {
    fun normalizedGain(gain:Float):Float = if(gain.isFinite()) gain.coerceIn(0f,1f) else 1f
    /** Mute always wins. If any track is soloed, only unmuted soloed tracks remain audible. */
    fun audibleTracks(tracks:List<AudioTrack>):List<AudioTrack> {
        val hasSolo=tracks.any{it.soloed}
        return tracks.filter{!it.muted&&(!hasSolo||it.soloed)}
    }
    /** Conservative master headroom for parallel tracks; keeps the sum of track peaks at or below unity. */
    fun safeMixGains(tracks:List<AudioTrack>):List<Float> = safeMixGainsFromLevels(tracks.map{it.gain})
    fun safeMixGainsFromLevels(levels:List<Float>):List<Float> {
        val requested=levels.map(::normalizedGain)
        val peak=requested.sum()
        val master=if(peak>1f)1f/peak else 1f
        return requested.map{it*master}
    }
    fun identityCoefficients(channels:Int,gain:Float):FloatArray? {
        if(channels !in 1..8)return null
        val safeGain=normalizedGain(gain)
        return FloatArray(channels*channels){index->if(index/channels==index%channels)safeGain else 0f}
    }
    fun normalizedPan(pan:Float):Float = if(pan.isFinite())pan.coerceIn(-1f,1f) else 0f
    /** Static stereo balance. Mono stays centered; center/surround channels are never attenuated. */
    fun balanceCoefficients(channels:Int,gain:Float,pan:Float):FloatArray? {
        if(channels !in 1..8)return null
        val safeGain=normalizedGain(gain)
        if(channels==1)return floatArrayOf(safeGain)
        val safePan=normalizedPan(pan)
        val leftGain=if(safePan>0f)1f-safePan else 1f
        val rightGain=if(safePan<0f)1f+safePan else 1f
        return FloatArray(channels*channels){index->
            val input=index/channels
            val output=index%channels
            if(input!=output)0f else safeGain*when(input){0->leftGain;1->rightGain;else->1f}
        }
    }
    fun parallelTrackCount(trackClipCounts:List<Int>,legacyClipCount:Int):Int {
        val active=trackClipCounts.count{it>0}
        return if(active>0)active else if(legacyClipCount>0)1 else 0
    }
    fun effectiveTracks(project:VideoEditProject):List<AudioTrack> {
        val active=project.audioTracks.filter{it.clips.isNotEmpty()}
        return if(parallelTrackCount(project.audioTracks.map{it.clips.size},project.sfxUris.size)==0)emptyList()
            else active.ifEmpty{listOf(AudioTrack("SFX Track 1",project.sfxUris))}
    }
}
