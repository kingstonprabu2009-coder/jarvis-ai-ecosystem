package com.kingston.jarvis.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaCodecList
import android.os.Build
import android.os.SystemClock
import android.net.Uri
import com.kingston.jarvis.workspace.WorkspaceFolderStore
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class NormalizedTextBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}
data class VideoFrameSignature(val timeMs: Long, val histogram: FloatArray, val spatialLuma: FloatArray, val averageLuma: Float, val motionEnergy: Float, val textBox: NormalizedTextBox? = null, val textConfidence: Float = 0f, val textColorArgb: Int? = null, val sharpnessScore: Float = 0f, val perceptualHash: Long? = null)
data class VideoStyleShot(val startMs: Long, val endMs: Long, val cutOnBeat: Boolean? = null) { val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L) }
data class VideoStyleTransition(val atMs: Long, val type: String, val confidence: Float, val durationMs: Long = 360L)
data class VideoStyleSpeedChange(val startMs: Long, val endMs: Long, val kind: String, val confidence: Float, val speedFactor: Float = 1f)
data class VideoStyleCaption(val startMs: Long, val endMs: Long, val box: NormalizedTextBox, val estimatedFontScale: Float, val animationGuess: String, val confidence: Float, val estimatedColorArgb: Int? = null, val stylePreset: String = "POP_BOUNCE_OUTLINE_SHADOW")
data class VideoQualityFlag(val kind:String,val startMs:Long,val endMs:Long,val score:Float,val confidence:Float)
data class VideoAudioBeatMap(val bpm: Float?, val beatTimesMs: List<Long>, val confidence: Float, val pitchWindowsHz: List<Pair<Long, Float>> = emptyList(), val pitchConfidence: Float = 0f)

data class VideoStyleProfile(
    val durationMs: Long, val sampleIntervalMs: Long, val shots: List<VideoStyleShot>,
    val speedChanges: List<VideoStyleSpeedChange>, val audio: VideoAudioBeatMap,
    val captions: List<VideoStyleCaption>, val transitions: List<VideoStyleTransition>,
    val limitations: List<String>, val coarseIntervalMs: Long = 180L,
    val qualityFlags:List<VideoQualityFlag> = emptyList()
) {
    fun toJson(): String = buildString {
        append("{\n  \"version\": 3,\n")
        append("  \"duration_ms\": " + durationMs + ",\n")
        append("  \"sample_interval_ms\": " + sampleIntervalMs + ",\n")
        append("  \"frame_accuracy\": {\"target\": \"1 frame around detected coarse candidates\", \"coarse_recall_limit_ms\": " + coarseIntervalMs + "},\n")
        append("  \"audio\": {\"bpm\": " + (audio.bpm?.toString() ?: "null") + ", \"confidence\": " + audio.confidence + ", \"beats_ms\": [" + audio.beatTimesMs.joinToString(", ") + "], \"pitch_windows_hz\": [" + audio.pitchWindowsHz.joinToString(", ") { "{\"time_ms\":" + it.first + ",\"hz\":" + it.second + "}" } + "], \"pitch_confidence\":" + audio.pitchConfidence + "},\n")
        append("  \"shots\": [\n")
        append(shots.mapIndexed { i, s ->
            "    {\"start_ms\": " + s.startMs + ", \"end_ms\": " + s.endMs + ", \"duration_ms\": " + s.durationMs +
                ", \"cut_on_beat\": " + (s.cutOnBeat?.toString() ?: "null") + "}" + if (i < shots.lastIndex) "," else ""
        }.joinToString("\n"))
        append("\n  ],\n  \"speed_changes\": [")
        append(speedChanges.joinToString(", ") { "{\"start_ms\":" + it.startMs + ",\"end_ms\":" + it.endMs + ",\"kind\":" + jsonString(it.kind) + ",\"confidence\":" + it.confidence + ",\"speed_factor\":" + it.speedFactor + "}" })
        append("],\n  \"captions\": [")
        append(captions.joinToString(", ") { c ->
            "{\"start_ms\":" + c.startMs + ",\"end_ms\":" + c.endMs + ",\"text\":null,\"position\":{\"left\":" + c.box.left +
                ",\"top\":" + c.box.top + ",\"right\":" + c.box.right + ",\"bottom\":" + c.box.bottom + "},\"font_scale\":" +
                c.estimatedFontScale + ",\"estimated_color_argb\":" + (c.estimatedColorArgb?.toString() ?: "null") + ",\"style_preset\":" + jsonString(c.stylePreset) + ",\"animation_guess\":" + jsonString(c.animationGuess) + ",\"confidence\":" + c.confidence + "}"
        })
        append("],\n  \"transitions\": [")
        append(transitions.joinToString(", ") { "{\"at_ms\":" + it.atMs + ",\"type\":" + jsonString(it.type) + ",\"duration_ms\":" + it.durationMs + ",\"confidence\":" + it.confidence + "}" })
        append("],\n  \"quality_flags\": [")
        append(qualityFlags.joinToString(", ") { "{\"kind\":" + jsonString(it.kind) + ",\"start_ms\":" + it.startMs + ",\"end_ms\":" + it.endMs + ",\"score\":" + it.score + ",\"confidence\":" + it.confidence + "}" })
        append("],\n  \"limitations\": [" + limitations.joinToString(", ") { jsonString(it) } + "]\n}")
    }
    private fun jsonString(v: String) = "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r") + "\""
}

object FrameRefinementPlanner {
    fun candidateTimes(coarseFrames:List<VideoFrameSignature>,durationMs:Long,coarseIntervalMs:Long,frameStepMs:Long):List<Long>{
        val step=frameStepMs.coerceAtLeast(1L)
        val times=linkedSetOf<Long>()
        coarseFrames.forEach{times+=it.timeMs.coerceIn(0L,(durationMs-1L).coerceAtLeast(0L))}
        coarseFrames.zipWithNext().filter{(a,b)->VideoStyleAnalyzerLogic.visualDistance(a,b)>=0.30f}.forEach{(_,b)->
            var time=(b.timeMs-coarseIntervalMs).coerceAtLeast(0L)
            val end=min(durationMs-1L,b.timeMs+step)
            while(time<=end){times+=time;time+=step}
            times+=end
        }
        return times.sorted()
    }
}

object VideoStyleAnalyzerLogic {
    fun visualDistance(a: VideoFrameSignature, b: VideoFrameSignature): Float {
        val hs = min(a.histogram.size, b.histogram.size)
        val ss = min(a.spatialLuma.size, b.spatialLuma.size)
        if (hs == 0 || ss == 0) return 0f
        var hd = 0f
        for (i in 0 until hs) hd += abs(a.histogram[i] - b.histogram[i])
        var sd = 0f
        for (i in 0 until ss) sd += abs(a.spatialLuma[i] - b.spatialLuma[i])
        return (hd * 0.40f + sd / ss * 0.65f).coerceIn(0f, 1f)
    }

    fun buildProfile(durationMs: Long, sampleIntervalMs: Long, signatures: List<VideoFrameSignature>, audio: VideoAudioBeatMap = VideoAudioBeatMap(null, emptyList(), 0f), coarseIntervalMs: Long = 180L): VideoStyleProfile {
        require(durationMs > 0L) { "Reference video duration is unavailable." }
        val frames = signatures.sortedBy { it.timeMs }
        val cuts = mutableListOf<Long>()
        var lastCut = 0L
        for (i in 1 until frames.size) {
            if (frames[i].timeMs - lastCut >= (sampleIntervalMs * 2L).coerceAtLeast(1L) && visualDistance(frames[i - 1], frames[i]) >= 0.42f) {
                cuts += frames[i].timeMs.coerceIn(1L, durationMs - 1L)
                lastCut = frames[i].timeMs
            }
        }
        val boundaries = (listOf(0L) + cuts.distinct().sorted() + durationMs).distinct()
        val shots = boundaries.zipWithNext().filter { it.second > it.first }.mapIndexed { index, p ->
            val onBeat = if (index == 0 || audio.bpm == null || audio.beatTimesMs.isEmpty()) null
                else audio.beatTimesMs.minOf { abs(it - p.first) } <= max(70L, coarseIntervalMs)
            VideoStyleShot(p.first, p.second, onBeat)
        }
        val transitions = cuts.map { cut ->
            val nearby = frames.filter { abs(it.timeMs - cut) <= 450L }
            val beforeLuma=frames.lastOrNull{it.timeMs<cut}?.averageLuma?:1f
            val afterLuma=frames.firstOrNull{it.timeMs>=cut}?.averageLuma?:1f
            val minimumLuma=nearby.minOfOrNull{it.averageLuma}?:1f
            val fade = nearby.size >= 3 && minimumLuma < 0.12f && beforeLuma-minimumLuma>0.08f && afterLuma-minimumLuma>0.08f
            val boundaryMotion = frames.minByOrNull { abs(it.timeMs - cut) }?.motionEnergy ?: 0f
            val type = when { fade -> "FADE"; boundaryMotion >= 0.18f -> "UNKNOWN"; else -> "HARD_CUT" }
            VideoStyleTransition(cut, type, when (type) { "FADE" -> 0.58f; "HARD_CUT" -> 0.68f; else -> 0.20f }, if(type=="HARD_CUT")0L else 360L)
        }
        val captionCandidates = frames.filter { it.textBox != null && it.textConfidence >= 0.20f }
        val groups = mutableListOf<MutableList<VideoFrameSignature>>()
        captionCandidates.forEach { f ->
            val prev = groups.lastOrNull()?.lastOrNull()
            val a = f.textBox
            val b = prev?.textBox
            if (a != null && b != null && abs(a.left - b.left) < 0.18f && abs(a.top - b.top) < 0.16f && f.timeMs - prev.timeMs <= coarseIntervalMs * 2L) groups.last().add(f)
            else groups.add(mutableListOf(f))
        }
        val captions = groups.mapNotNull { g ->
            if (g.size < 2) return@mapNotNull null
            val boxes = g.mapNotNull { it.textBox }
            val box = NormalizedTextBox(boxes.map { it.left }.average().toFloat(), boxes.map { it.top }.average().toFloat(), boxes.map { it.right }.average().toFloat(), boxes.map { it.bottom }.average().toFloat())
            val pop = boxes.first().height > 0.01f && boxes.last().height / boxes.first().height > 1.28f
            VideoStyleCaption(g.first().timeMs, min(g.last().timeMs + sampleIntervalMs, g.last().timeMs + 500L), box, (box.height / 0.13f).coerceIn(0.55f, 1.8f), if (pop) "POSSIBLE_POP" else "UNKNOWN", (g.map { it.textConfidence }.average().toFloat() * 0.75f).coerceIn(0.1f, 0.45f), g.mapNotNull { it.textColorArgb }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key)
        }
        val motionRateSamples = frames.zipWithNext().mapNotNull { (a,b) ->
            val delta=(b.timeMs-a.timeMs).coerceAtLeast(1L)
            (b.timeMs/500L) to (b.motionEnergy*sampleIntervalMs.toFloat()/delta.toFloat())
        }
        val windows = motionRateSamples.groupBy { it.first }.toSortedMap().mapNotNull { (window,values) -> if(values.size<2)null else window to values.map{it.second}.average().toFloat() }
        val motionChanges = mutableListOf<VideoStyleSpeedChange>()
        for (i in 1 until windows.size) {
            val before = windows[i - 1].second.coerceAtLeast(0.002f)
            val current = windows[i].second.coerceAtLeast(0.002f)
            val motionRatio = max(current / before, before / current)
            if (motionRatio >= 2.4f) {
                val timeMs = windows[i].first * 500L
                val priorPitch = audio.pitchWindowsHz.filter { it.first in (timeMs - 500L) until timeMs }.lastOrNull()?.second
                val nextPitch = audio.pitchWindowsHz.filter { it.first in timeMs..(timeMs + 500L) }.firstOrNull()?.second
                val pitchRatio = if (priorPitch != null && nextPitch != null && priorPitch > 35f && nextPitch > 35f) max(priorPitch / nextPitch, nextPitch / priorPitch) else 1f
                val pitchDirectionMatches = priorPitch != null && nextPitch != null && ((current > before && nextPitch > priorPitch) || (current < before && nextPitch < priorPitch))
                val confirmed = pitchRatio >= 1.28f && pitchDirectionMatches && audio.pitchConfidence >= 0.45f
                val speedMagnitude = sqrt(motionRatio * pitchRatio).toFloat().coerceIn(1.1f,2f)
                val speedFactor = if (confirmed) (if(current<before)1f/speedMagnitude else speedMagnitude).coerceIn(0.5f,2f) else 1f
                motionChanges += VideoStyleSpeedChange(timeMs, timeMs + 500L, if (confirmed) "CONFIRMED_SPEED_RAMP_PITCH_AND_MOTION" else "MOTION_CHANGE_NOT_CONFIRMED_SPEED", if (confirmed) min(0.85f, 0.45f + (pitchRatio - 1f) * 0.35f) else 0.25f, speedFactor)
            }
        }
        val limits = mutableListOf(
            "Detected coarse candidates are refined to the nearest decoded source frame (target ±1 frame when source FPS metadata is accurate); coarse pass is approximately " + coarseIntervalMs + " ms, so shorter cuts missed by it remain possible. Variable-frame-rate sources may have larger timestamp error.",
            "Speed-ramp confirmation uses a mono zero-crossing pitch proxy plus motion direction; it is heuristic, not proof. Pitch-preserved ramps and silent clips remain unconfirmed.",
            "Caption boxes are text-like regions only. Exact words, fonts, strokes, stickers and animation identity are not extracted.",
            "Only probable fades and likely hard cuts are classified. High-motion transitions are marked UNKNOWN; zoom, swipe and whip are not differentiated."
        )
        if (audio.bpm == null) limits += "Audio beat/BPM could not be estimated confidently from local audio decode."
        if (durationMs > 20_000L) limits += "Audio beat analysis is limited to the first 20 seconds of the reference."
        val qualityFlags=FrameQualityAnalyzer.analyze(frames,durationMs,sampleIntervalMs)
        limits+="Blur and repeated-frame indicators are heuristic review candidates only; inspect the source manually."
        limits+="Blur scoring is relative to this clip; uniformly soft footage, low-texture scenes, darkness and compression may not be flagged."
        limits+="Repeated-frame candidates may also be intentional static shots; no source media is modified."
        return VideoStyleProfile(durationMs, sampleIntervalMs, shots, motionChanges, audio, captions, transitions, limits, coarseIntervalMs,qualityFlags)
    }
}

object FrameQualityAnalyzer {
    fun laplacianVariance(luma:ByteArray,width:Int,height:Int):Float? {
        if(width<3||height<3||luma.size!=width*height)return null
        var sum=0.0;var sumSquares=0.0;var count=0
        for(y in 1 until height-1)for(x in 1 until width-1){
            val index=y*width+x
            val center=luma[index].toInt() and 255
            val lap=((luma[index-1].toInt() and 255)+(luma[index+1].toInt() and 255)+(luma[index-width].toInt() and 255)+(luma[index+width].toInt() and 255)-4*center)/255.0
            sum+=lap;sumSquares+=lap*lap;count++
        }
        if(count==0)return null
        val mean=sum/count
        return (sumSquares/count-mean*mean).coerceAtLeast(0.0).toFloat().takeIf{it.isFinite()}
    }

    fun differenceHash(luma:ByteArray,width:Int,height:Int):Long? {
        if(width<9||height<8||luma.size!=width*height)return null
        var hash=0L
        for(y in 0 until 8){
            val sy=(y*(height-1)/7).coerceIn(0,height-1)
            for(x in 0 until 8){
                val leftX=(x*(width-1)/8).coerceIn(0,width-1)
                val rightX=((x+1)*(width-1)/8).coerceIn(0,width-1)
                val left=luma[sy*width+leftX].toInt() and 255
                val right=luma[sy*width+rightX].toInt() and 255
                if(left>right)hash=hash or (1L shl (y*8+x))
            }
        }
        return hash
    }

    fun hammingDistance(left:Long,right:Long):Int=java.lang.Long.bitCount(left xor right)

    fun analyze(frames:List<VideoFrameSignature>,durationMs:Long,sampleIntervalMs:Long):List<VideoQualityFlag>{
        val ordered=frames.sortedBy{it.timeMs}
        if(ordered.size<3||durationMs<=0L)return emptyList()
        val scores=ordered.map{if(it.sharpnessScore.isFinite())it.sharpnessScore.coerceAtLeast(0f) else 0f}
        val sortedScores=scores.filter{it>0f}.sorted()
        val median=if(sortedScores.isEmpty())0f else if(sortedScores.size%2==1)sortedScores[sortedScores.size/2] else (sortedScores[sortedScores.size/2-1]+sortedScores[sortedScores.size/2])/2f
        val flags=mutableListOf<VideoQualityFlag>()
        if(median>=0.0015f){
            for(i in 1 until ordered.lastIndex){
                val ratio=scores[i]/median
                val neighborSharp=max(scores[i-1],scores[i+1])
                if(ratio<=0.25f&&neighborSharp>=median*0.70f){
                    val end=(ordered.getOrNull(i+1)?.timeMs?:ordered[i].timeMs+sampleIntervalMs).coerceAtMost(durationMs)
                    val confidence=(0.35f+(0.25f-ratio)*1.8f).coerceIn(0.35f,0.85f)
                    flags+=VideoQualityFlag("BLUR_RISK",ordered[i].timeMs,end.coerceAtLeast(ordered[i].timeMs+1L),ratio,confidence)
                }
            }
        }
        val repeated=BooleanArray(ordered.lastIndex){i->
            val a=ordered[i];val b=ordered[i+1]
            a.perceptualHash!=null&&b.perceptualHash!=null&&hammingDistance(a.perceptualHash,b.perceptualHash)<=1&&
                VideoStyleAnalyzerLogic.visualDistance(a,b)<=0.015f&&b.motionEnergy<=0.0015f&&
                max(a.averageLuma,b.averageLuma)>0.015f
        }
        var i=0
        while(i<repeated.size){
            if(!repeated[i]){i++;continue}
            val start=i
            while(i<repeated.size&&repeated[i])i++
            val pairCount=i-start
            if(pairCount>=2){
                val first=ordered[start];val last=ordered[i]
                val end=(last.timeMs+sampleIntervalMs).coerceAtMost(durationMs)
                val confidence=(0.42f+pairCount*0.06f).coerceAtMost(0.78f)
                flags+=VideoQualityFlag("REPEATED_FRAME_CANDIDATE",first.timeMs,end.coerceAtLeast(first.timeMs+1L),pairCount.toFloat(),confidence)
            }
        }
        return flags.sortedBy{it.startMs}
    }
}

class ReferenceVideoAnalyzer(private val context: Context) {
    fun durationMs(uri: Uri): Long {
        val r = MediaMetadataRetriever()
        return try { r.setDataSource(context, uri); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L }
        finally { runCatching { r.release() } }
    }

    fun analyze(uri: Uri): VideoStyleProfile {
        val startedAt = SystemClock.elapsedRealtime()
        var succeeded = false
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            val duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            require(duration > 0L) { "Could not read reference video duration." }
            val cache = VideoStyleProfileStore(context)
            val cacheKey = cache.cacheKey(uri, duration)
            cache.loadCached(cacheKey)?.let { succeeded = true; return it }
            val fps = sourceFrameRate(uri).coerceIn(12f, 120f)
            val frameStepMs = (1000f / fps).toLong().coerceAtLeast(1L)
            val interval = max(180L, (duration / 900L).coerceAtLeast(1L))
            val coarse = mutableListOf<VideoFrameSignature>()
            var previous: ByteArray? = null
            var time = 0L
            while (time < duration) {
                val bitmap = scaledFrame(r, time)
                if (bitmap != null) {
                    val pair = signature(bitmap, time, previous)
                    coarse += pair.first; previous = pair.second; bitmap.recycle()
                }
                time += interval
            }
            val refinedTimes = FrameRefinementPlanner.candidateTimes(coarse,duration,interval,frameStepMs)
            val frames = mutableListOf<VideoFrameSignature>()
            previous = null
            refinedTimes.forEach { frameTime ->
                val bitmap = scaledFrame(r, frameTime)
                if (bitmap != null) {
                    val pair = signature(bitmap, frameTime, previous)
                    frames += pair.first; previous = pair.second; bitmap.recycle()
                }
            }
            val audio = runCatching { LocalAudioBeatAnalyzer(context).analyze(uri) }.getOrDefault(VideoAudioBeatMap(null, emptyList(), 0f))
            val profile = VideoStyleAnalyzerLogic.buildProfile(duration, frameStepMs, frames, audio, interval)
            runCatching { cache.saveCached(cacheKey, profile) }
            succeeded = true
            return profile
        } finally {
            runCatching { r.release() }
            runCatching { CapCutOperatorLatencyStore(context).record("reference_analysis", SystemClock.elapsedRealtime() - startedAt, succeeded) }
        }
    }

    @Suppress("DEPRECATION")
    private fun scaledFrame(retriever: MediaMetadataRetriever, timeMs: Long): Bitmap? =
        if (Build.VERSION.SDK_INT >= 27) runCatching { retriever.getScaledFrameAtTime(timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST, 256, 144) }.getOrNull()
        else retriever.getFrameAtTime(timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)

    private fun sourceFrameRate(uri: Uri): Float {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true } ?: return 30f
            val format = extractor.getTrackFormat(track)
            if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() else 30f
        } catch (_: Exception) { 30f } finally { runCatching { extractor.release() } }
    }

    private fun signature(source: Bitmap, time: Long, previous: ByteArray?): Pair<VideoFrameSignature, ByteArray> {
        val scaled = Bitmap.createScaledBitmap(source, 64, 36, true)
        try {
            val pixels = IntArray(64 * 36)
            scaled.getPixels(pixels, 0, 64, 0, 0, 64, 36)
            val luma = ByteArray(pixels.size)
            val hist = FloatArray(16)
            var avg = 0f
            for (i in pixels.indices) {
                val c = pixels[i]
                val v = (0.2126f * ((c shr 16) and 255) + 0.7152f * ((c shr 8) and 255) + 0.0722f * (c and 255)) / 255f
                luma[i] = (v * 255f).toInt().toByte()
                avg += v
                hist[(v * 15f).toInt().coerceIn(0, 15)]++
            }
            hist.indices.forEach { hist[it] /= pixels.size.toFloat() }
            avg /= pixels.size.toFloat()
            val spatial = FloatArray(12)
            for (gy in 0 until 3) for (gx in 0 until 4) {
                var sum = 0f
                for (y in gy * 12 until (gy + 1) * 12) for (x in gx * 16 until (gx + 1) * 16) sum += (luma[y * 64 + x].toInt() and 255) / 255f
                spatial[gy * 4 + gx] = sum / 192f
            }
            var motion = 0f
            if (previous != null && previous.size == luma.size) {
                for (i in luma.indices) motion += abs((luma[i].toInt() and 255) - (previous[i].toInt() and 255)) / 255f
                motion /= luma.size.toFloat()
            }
            val rowScores = FloatArray(36)
            for (y in 12 until 33) {
                var edges = 0
                for (x in 1 until 63) if (abs((luma[y * 64 + x - 1].toInt() and 255) - (luma[y * 64 + x].toInt() and 255)) > 42) edges++
                rowScores[y] = edges / 62f
            }
            val start = (12 until 32).maxByOrNull { y -> (y until min(35, y + 5)).sumOf { rowScores[it].toDouble() } }
            var textBox: NormalizedTextBox? = null
            var textScore = 0f
            var textColor: Int? = null
            if (start != null) {
                val end = min(35, start + 5)
                textScore = (start until end).map { rowScores[it] }.average().toFloat()
                var minX = 63
                var maxX = 0
                for (y in start until end) for (x in 1 until 63) {
                    if (abs((luma[y * 64 + x - 1].toInt() and 255) - (luma[y * 64 + x].toInt() and 255)) > 42) { minX = min(minX, x); maxX = max(maxX, x) }
                }
                if (textScore >= 0.22f && maxX - minX >= 10) {
                    textBox = NormalizedTextBox(minX / 64f, start / 36f, maxX / 64f, end / 36f)
                    var rr=0L; var gg=0L; var bb=0L; var samples=0L
                    for(y in start until end) for(x in minX..maxX){val c=pixels[y*64+x];val lum=(luma[y*64+x].toInt() and 255);if(lum>150){rr+=Color.red(c);gg+=Color.green(c);bb+=Color.blue(c);samples++}}
                    if(samples>0)textColor=Color.rgb((rr/samples).toInt(),(gg/samples).toInt(),(bb/samples).toInt())
                }
            }
            val sharpness=FrameQualityAnalyzer.laplacianVariance(luma,64,36)?:0f
            val perceptualHash=FrameQualityAnalyzer.differenceHash(luma,64,36)?:0L
            return VideoFrameSignature(time, hist, spatial, avg, motion, textBox, textScore.coerceAtMost(0.45f), textColor, sharpness, perceptualHash) to luma
        } finally { if (scaled !== source) scaled.recycle() }
    }
}

private class LocalAudioBeatAnalyzer(private val context: Context) {
    fun analyze(uri: Uri): VideoAudioBeatMap {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: return VideoAudioBeatMap(null, emptyList(), 0f)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return VideoAudioBeatMap(null, emptyList(), 0f)
            extractor.selectTrack(track)
            val preferredHardwareDecoder = runCatching {
                MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { info ->
                    !info.isEncoder && mime in info.supportedTypes && Build.VERSION.SDK_INT >= 29 && info.isHardwareAccelerated
                }?.name
            }.getOrNull()
            val decoder = preferredHardwareDecoder?.let { runCatching { MediaCodec.createByCodecName(it) }.getOrNull() }
                ?: MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            val info = MediaCodec.BufferInfo()
            val energy = mutableListOf<Double>()
            val pitchWindows = mutableListOf<Pair<Long, Float>>()
            var inputDone = false
            var outputDone = false
            var rate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
            var pcmEncoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) format.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
            var count = 0
            var sum = 0.0
            var crossings = 0
            var previousSample = 0f
            var havePreviousSample = false
            var loops = 0
            while (!outputDone && loops++ < 5000) {
                if (!inputDone) {
                    val inputIndex = decoder.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val input = decoder.getInputBuffer(inputIndex) ?: continue
                        input.clear()
                        val size = extractor.readSampleData(input, 0)
                        if (size < 0 || extractor.sampleTime >= 20_000_000L) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, extractor.sampleFlags)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = decoder.dequeueOutputBuffer(info, 10_000)
                when {
                    outIndex >= 0 -> {
                        if (info.size > 0) {
                            val out = decoder.getOutputBuffer(outIndex)
                            if (out != null) {
                                val f = decoder.outputFormat
                                if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) pcmEncoding = f.getInteger(MediaFormat.KEY_PCM_ENCODING)
                                val windowSamples = (rate / 100).coerceAtLeast(1)
                                val bytesPerSample = if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else 2
                                out.position(info.offset); out.limit(info.offset + info.size); out.order(ByteOrder.LITTLE_ENDIAN)
                                while (out.remaining() >= bytesPerSample * channels) {
                                    var amp = 0.0
                                    var mono = 0f
                                    repeat(channels) {
                                        val sample = if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) out.float.coerceIn(-1f,1f) else out.short.toInt() / 32768f
                                        amp += abs(sample.toDouble()); mono += sample / channels
                                    }
                                    if (havePreviousSample && ((previousSample <= 0f && mono > 0f) || (previousSample >= 0f && mono < 0f))) crossings++
                                    previousSample = mono; havePreviousSample = true
                                    sum += amp / channels
                                    count++
                                    if (count >= windowSamples) {
                                        energy += sum / count
                                        val hz = crossings * rate.toFloat() / (2f * count)
                                        if (hz in 55f..900f) pitchWindows += ((energy.size - 1L) * 100L) to hz
                                        count = 0; sum = 0.0; crossings = 0; havePreviousSample = false
                                    }
                                }
                            }
                        }
                        decoder.releaseOutputBuffer(outIndex, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                    }
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = decoder.outputFormat
                        if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) pcmEncoding = f.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    }
                }
            }
            val pitchConfidence=(pitchWindows.size.toFloat()/energy.size.coerceAtLeast(1)).coerceIn(0f,1f)
            if (energy.size < 100) return VideoAudioBeatMap(null, emptyList(), 0f, pitchWindows,pitchConfidence)
            val onset = DoubleArray(energy.size) { i -> max(0.0, energy[i] - energy.subList(max(0, i - 8), i + 1).average()) }
            var bestLag = 0
            var best = 0.0
            for (lag in 30..100) {
                var cross = 0.0; var left = 0.0; var right = 0.0
                for (i in lag until onset.size) { cross += onset[i] * onset[i - lag]; left += onset[i] * onset[i]; right += onset[i - lag] * onset[i - lag] }
                val score = cross / sqrt((left * right).coerceAtLeast(1e-12))
                if (score > best) { best = score; bestLag = lag }
            }
            if (bestLag == 0 || best < 0.12) return VideoAudioBeatMap(null, emptyList(), best.toFloat(), pitchWindows,pitchConfidence)
            val beats = mutableListOf<Long>()
            var expected = onset.indices.maxByOrNull { onset[it] } ?: 0
            val radius = max(2, bestLag / 4)
            while (expected < onset.size) {
                val peak = (max(0, expected - radius)..min(onset.lastIndex, expected + radius)).maxByOrNull { onset[it] } ?: expected
                if (onset[peak] > onset.average() * 1.2) beats += peak * 10L
                expected = peak + bestLag
            }
            return VideoAudioBeatMap((6000.0 / bestLag).toFloat().coerceIn(60f, 200f), beats.distinct(), best.toFloat().coerceIn(0f, 1f), pitchWindows,pitchConfidence)
        } finally {
            runCatching { codec?.stop() }; runCatching { codec?.release() }; runCatching { extractor.release() }
        }
    }
}

class VideoStyleProfileStore(private val context: Context) {
    private val folder = File(context.filesDir, "video-style-profiles")
    fun save(profile: VideoStyleProfile): File {
        check(folder.exists() || folder.mkdirs()) { "Could not create local style profile folder." }
        return File(folder, "last-reference-style.json").apply { writeText(profile.toJson(), Charsets.UTF_8) }
    }
    fun cacheKey(uri: Uri, durationMs: Long): String {
        val size = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L }.getOrDefault(-1L)
        return VideoAnalysisCacheKey.create(uri, durationMs, size)
    }
    fun saveCached(key: String, profile: VideoStyleProfile) {
        if (!folder.exists()) folder.mkdirs()
        File(folder, "analysis-$key.json").writeText(profile.toJson(), Charsets.UTF_8)
    }
    fun loadCached(key: String): VideoStyleProfile? = runCatching {
        val file = File(folder, "analysis-$key.json")
        if (!file.isFile || file.length() <= 0L || file.length() > 4L * 1024L * 1024L) return null
        val json = org.json.JSONObject(file.readText(Charsets.UTF_8))
        val shotsJson = json.optJSONArray("shots") ?: org.json.JSONArray()
        val shots = buildList { for (i in 0 until shotsJson.length()) { val v=shotsJson.optJSONObject(i)?:continue; add(VideoStyleShot(v.optLong("start_ms"),v.optLong("end_ms"),if(v.isNull("cut_on_beat"))null else v.optBoolean("cut_on_beat"))) } }
        val speedJson = json.optJSONArray("speed_changes") ?: org.json.JSONArray()
        val speeds = buildList { for (i in 0 until speedJson.length()) { val v=speedJson.optJSONObject(i)?:continue; add(VideoStyleSpeedChange(v.optLong("start_ms"),v.optLong("end_ms"),v.optString("kind"),v.optDouble("confidence").toFloat(),v.optDouble("speed_factor",1.0).toFloat())) } }
        val audioJson = json.optJSONObject("audio") ?: org.json.JSONObject()
        val beatsJson = audioJson.optJSONArray("beats_ms") ?: org.json.JSONArray()
        val beats = buildList { for(i in 0 until beatsJson.length()) add(beatsJson.optLong(i)) }
        val pitchJson = audioJson.optJSONArray("pitch_windows_hz") ?: org.json.JSONArray()
        val pitches = buildList { for(i in 0 until pitchJson.length()){val v=pitchJson.optJSONObject(i)?:continue;add(v.optLong("time_ms") to v.optDouble("hz").toFloat())} }
        val audio = VideoAudioBeatMap(if(audioJson.isNull("bpm"))null else audioJson.optDouble("bpm").toFloat(),beats,audioJson.optDouble("confidence").toFloat(),pitches,audioJson.optDouble("pitch_confidence").toFloat())
        val captionsJson = json.optJSONArray("captions") ?: org.json.JSONArray()
        val captions = buildList { for(i in 0 until captionsJson.length()){val v=captionsJson.optJSONObject(i)?:continue;val b=v.optJSONObject("position")?:continue;add(VideoStyleCaption(v.optLong("start_ms"),v.optLong("end_ms"),NormalizedTextBox(b.optDouble("left").toFloat(),b.optDouble("top").toFloat(),b.optDouble("right").toFloat(),b.optDouble("bottom").toFloat()),v.optDouble("font_scale",1.0).toFloat(),v.optString("animation_guess"),v.optDouble("confidence").toFloat(),if(v.isNull("estimated_color_argb"))null else v.optInt("estimated_color_argb"),v.optString("style_preset","POP_BOUNCE_OUTLINE_SHADOW")))} }
        val transitionsJson = json.optJSONArray("transitions") ?: org.json.JSONArray()
        val transitions = buildList { for(i in 0 until transitionsJson.length()){val v=transitionsJson.optJSONObject(i)?:continue;add(VideoStyleTransition(v.optLong("at_ms"),v.optString("type"),v.optDouble("confidence").toFloat(),v.optLong("duration_ms",360L)))} }
        val limitsJson = json.optJSONArray("limitations") ?: org.json.JSONArray()
        val limits = buildList { for(i in 0 until limitsJson.length()) add(limitsJson.optString(i)) }
        val profileDuration=json.optLong("duration_ms").coerceAtLeast(0L)
        val qualityJson=json.optJSONArray("quality_flags")?:org.json.JSONArray()
        val qualityFlags=buildList{for(i in 0 until qualityJson.length()){
            val v=qualityJson.optJSONObject(i)?:continue
            val kind=v.optString("kind");val start=v.optLong("start_ms");val end=v.optLong("end_ms").coerceAtMost(profileDuration)
            val rawScore=v.optDouble("score").toFloat();val rawConfidence=v.optDouble("confidence").toFloat()
            if(kind in setOf("BLUR_RISK","REPEATED_FRAME_CANDIDATE")&&start>=0L&&start<profileDuration&&end>start)
                add(VideoQualityFlag(kind,start,end,rawScore.takeIf{it.isFinite()}?:0f,rawConfidence.takeIf{it.isFinite()}?.coerceIn(0f,1f)?:0f))
        }}
        VideoStyleProfile(profileDuration,json.optLong("sample_interval_ms"),shots,speeds,audio,captions,transitions,limits,json.optJSONObject("frame_accuracy")?.optLong("coarse_recall_limit_ms",180L)?:180L,qualityFlags)
    }.getOrNull()
}

data class VideoClipSource(val uri: Uri, val durationMs: Long)
data class VideoStylePlan(val project: VideoEditProject, val summary: String, val needsPart2: List<String>, val sourceDurationMs: Long, val plannedDurationMs: Long)
data class JarvisPreparedEdit(val capCut: CapCutPreparedEdit, val nativePlan: VideoStylePlan?)

data class VideoSourceSlice(val sourceIndex: Int, val shotIndex: Int, val sourceStartMs: Long, val sourceEndMs: Long, val elapsedInShotMs: Long)

data class VideoTransitionMapping(val type:String,val durationMs:Long,val note:String?)

object VideoStyleMapping {
    fun transition(type:String?):VideoTransitionMapping = when(type){
        "FADE"->VideoTransitionMapping("CROSSFADE",360L,"Reference fade mapped to a 360 ms crossfade.")
        "HARD_CUT"->VideoTransitionMapping("NONE",0L,null)
        "ZOOM"->VideoTransitionMapping("ZOOM_IN",360L,"Detected zoom mapped to the closest zoom-in preset.")
        "SWIPE"->VideoTransitionMapping("SWIPE_LEFT",360L,"Detected swipe mapped to a left swipe preset.")
        "WHIP"->VideoTransitionMapping("WHIP",360L,"Detected whip mapped to the approximate whip preset.")
        "FLASH"->VideoTransitionMapping("FLASH",360L,"Detected flash mapped to a white flash preset.")
        "GLITCH"->VideoTransitionMapping("GLITCH",360L,"Detected glitch mapped to jitter; RGB-split distortion is not reproduced.")
        "UNKNOWN"->VideoTransitionMapping("NONE",0L,"Transition is unidentified. Do not substitute a guessed effect; ask Kingston to approve an alternative.")
        null->VideoTransitionMapping("NONE",0L,null)
        else->VideoTransitionMapping("NONE",0L,null)
    }

    fun speedKeyframes(change:VideoStyleSpeedChange,localStartMs:Long,clipDurationMs:Long):List<SpeedKeyframe>? {
        if(change.kind!="CONFIRMED_SPEED_RAMP_PITCH_AND_MOTION"||clipDurationMs-localStartMs<220L)return null
        val peak=(localStartMs+180L).coerceAtMost(clipDurationMs-1L)
        return listOf(SpeedKeyframe(localStartMs,1f),SpeedKeyframe(peak,change.speedFactor.coerceIn(0.5f,2f)),SpeedKeyframe(clipDurationMs,1f))
    }

    fun caption(c:VideoStyleCaption,startMs:Long,endMs:Long):TimedCaption {
        val pop=c.animationGuess=="POSSIBLE_POP"
        return TimedCaption(
            "Add caption",startMs,endMs,if(pop)"POP_BOUNCE" else "SLIDE_UP",
            ((c.box.left+c.box.right)-1f).coerceIn(-0.9f,0.9f),
            (1f-c.box.top-c.box.bottom).coerceIn(-0.9f,0.9f),
            c.estimatedFontScale.coerceIn(0.75f,2.1f),
            stylePreset=if(pop)"POP_BOUNCE_OUTLINE_SHADOW" else "SLIDE_UP_BOX",
            textColorArgb=c.estimatedColorArgb?:0xFFFFFFFF.toInt(),
            wordByWord=false
        )
    }
}

object VideoStyleApplier {
    fun planSourceSlices(profile: VideoStyleProfile, clipDurationsMs: List<Long>): Pair<List<VideoSourceSlice>, List<String>> {
        require(clipDurationsMs.isNotEmpty()) { "No source clips supplied." }
        require(clipDurationsMs.all { it > 0L }) { "Every source clip must have a positive duration." }
        val shots = profile.shots.ifEmpty { listOf(VideoStyleShot(0L, profile.durationMs)) }
        val slices = mutableListOf<VideoSourceSlice>()
        val warnings = linkedSetOf<String>()
        var clipIndex = 0
        var clipCursor = 0L
        shots.forEachIndexed { shotIndex, shot ->
            var remaining = shot.durationMs
            while (remaining > 0L && clipIndex < clipDurationsMs.size) {
                val available = (clipDurationsMs[clipIndex] - clipCursor).coerceAtLeast(0L)
                if (available == 0L) { clipIndex++; clipCursor = 0L; continue }
                val take = min(remaining, available)
                slices += VideoSourceSlice(clipIndex, shotIndex, clipCursor, clipCursor + take, shot.durationMs - remaining)
                remaining -= take
                clipCursor += take
                if (clipCursor >= clipDurationsMs[clipIndex]) { clipIndex++; clipCursor = 0L }
            }
            if (remaining > 0L) warnings += "Source clips ended before reference shot at ${shot.startMs} ms could be fully matched."
        }
        return slices to warnings.toList()
    }

    fun apply(profile: VideoStyleProfile, clips: List<VideoClipSource>, base: VideoEditProject): VideoStylePlan {
        require(clips.isNotEmpty()) { "No usable user clips were found in Chat attachments or Workspace." }
        val (slices, allocationWarnings) = planSourceSlices(profile, clips.map { it.durationMs })
        val shots = profile.shots.ifEmpty { listOf(VideoStyleShot(0L, profile.durationMs)) }
        val segments = mutableListOf<VideoSegment>()
        val needs = linkedSetOf<String>()
        needs.addAll(allocationWarnings)
        slices.forEach { slice ->
            val shot = shots[slice.shotIndex]
            val source = clips[slice.sourceIndex]
            val take = slice.sourceEndMs - slice.sourceStartMs
            val sliceStart = shot.startMs + slice.elapsedInShotMs
            val sliceEnd = sliceStart + take
            // Caption regions are only visual detections; OCR text is not available.
            // Never export fabricated placeholder text such as "Add caption".
            val captions = emptyList<TimedCaption>()
            if (profile.captions.isNotEmpty()) {
                needs += "Caption-like regions were detected, but exact words are unavailable; no placeholder captions were inserted. Add verified text in the editor."
            }
            val transition = if(slice.elapsedInShotMs==0L)profile.transitions.firstOrNull { abs(it.atMs - shot.startMs) <= profile.sampleIntervalMs * 2L } else null
            val mapping=VideoStyleMapping.transition(transition?.type)
            val transitionType=mapping.type
            val transitionDuration=transition?.durationMs?.takeIf{it>0L}?:mapping.durationMs
            mapping.note?.let{needs+=it}
            if (transitionType != "NONE" && segments.isNotEmpty()) {
                segments[segments.lastIndex] = segments.last().copy(transitionOutMs = transitionDuration, transitionTypeOut = transitionType)
            }
            if (transitionType != "NONE") needs += "Transition at ${transition?.atMs ?: shot.startMs} ms uses $transitionType for ${transitionDuration} ms; exact source effect is approximate."
            segments += VideoSegment(source.uri, slice.sourceStartMs, slice.sourceEndMs, timedCaptions = captions, transitionInMs = transitionDuration, transitionTypeIn = transitionType)
        }
        profile.speedChanges.forEach { change ->
            if (change.kind == "CONFIRMED_SPEED_RAMP_PITCH_AND_MOTION") {
                val targetIndex = slices.indexOfFirst { slice ->
                    val shot = shots[slice.shotIndex]
                    val start = shot.startMs + slice.elapsedInShotMs
                    change.startMs in start until (start + slice.sourceEndMs - slice.sourceStartMs)
                }
                if (targetIndex >= 0) {
                    val slice = slices[targetIndex]
                    val shot = shots[slice.shotIndex]
                    val local = (change.startMs - (shot.startMs + slice.elapsedInShotMs)).coerceAtLeast(0L)
                    val target = segments[targetIndex]
                    val keyframes=VideoStyleMapping.speedKeyframes(change,local,segments[targetIndex].let{(it.endMs?:it.startMs)-it.startMs})
                    if(keyframes!=null)segments[targetIndex]=target.copy(speedRamp=true,speedKeyframes=keyframes)
                    else needs+="Confirmed speed-ramp window at ${change.startMs} ms was too short for a safe ramp; left unchanged."
                } else needs += "Confirmed speed-ramp evidence at ${change.startMs} ms did not map to a source slice; not applied."
            } else needs += "Speed change at ${change.startMs} ms remains unconfirmed and was not applied."
        }
        if (profile.captions.isEmpty()) needs += "No reliable text-like caption windows were detected; no captions were fabricated."
        val project = base.copy(segments = segments, speed = 1f, speedRamp = false, beatBpm = profile.audio.bpm ?: base.beatBpm, meeshoMode = false, muteSourceAudio = false)
        val beatCuts = profile.shots.drop(1).count { it.cutOnBeat == true }
        val heading = if (profile.limitations.any { it.startsWith("No reference supplied") }) "Local fast-cut plan" else "Reference style"
        val summary = heading + ": " + profile.shots.size + " shots · " + profile.durationMs / 1000f + "s · " +
            (profile.audio.bpm?.let { "%.1f BPM".format(it) } ?: "BPM unknown") + " · " + beatCuts + "/" +
            (profile.shots.size - 1).coerceAtLeast(0) + " cuts near beats. Applied " + segments.size +
            " timeline segment(s), " + segments.sumOf { (it.endMs ?: it.startMs) - it.startMs } / 1000f + "s of source footage."
        return VideoStylePlan(project, summary, needs.toList(), clips.sumOf { it.durationMs }, segments.sumOf { (it.endMs ?: it.startMs) - it.startMs })
    }
}

object FastReelPreset {
    /**
     * Deterministic low-cost montage: 11 shots create exactly 10 cut boundaries.
     * Every boundary is an explicit hard-cut transition event; no synthetic BPM,
     * fake caption text, optical-flow analysis, or GPU effect is added.
     */
    fun profile(durationMs: Long, sampleIntervalMs: Long = 100L): VideoStyleProfile {
        val duration = durationMs.coerceIn(5_000L, 90_000L)
        val shotCount = 11
        val bounds = (0..shotCount).map { index -> duration * index / shotCount }
        val shots = bounds.zipWithNext().map { (start, end) -> VideoStyleShot(start, end) }
        val transitions = bounds.drop(1).dropLast(1).map { at ->
            VideoStyleTransition(at, "HARD_CUT", 1f, 0L)
        }
        return VideoStyleProfile(
            duration, sampleIntervalMs, shots, emptyList(),
            VideoAudioBeatMap(null, emptyList(), 0f), emptyList(), transitions,
            listOf("Extreme-fast local preset: 11 shots, 10 hard cuts; no beat map or caption text was fabricated.")
        )
    }
}

object NoReferenceReelRules {
    fun profile(durationMs: Long, sampleIntervalMs: Long = 100L): VideoStyleProfile {
        val duration = durationMs.coerceIn(5_000L, 90_000L)
        val cuts = mutableListOf<Long>(); var cursor = 0L; var i = 0
        val rhythm = listOf(850L, 1050L, 900L, 1200L, 750L)
        while (cursor < duration) { cursor += rhythm[i++ % rhythm.size]; if (cursor < duration) cuts += cursor }
        val bounds = listOf(0L) + cuts + duration
        val shots = bounds.zipWithNext().map { VideoStyleShot(it.first, it.second) }
        val captions = generateSequence(900L) { it + 2400L }.takeWhile { it < duration }.map {
            VideoStyleCaption(it, min(duration, it + 1100L), NormalizedTextBox(0.1f, 0.62f, 0.9f, 0.76f), 1f, "POP", 1f)
        }.toList()
        val beats = generateSequence(0L) { it + 500L }.takeWhile { it < duration }.toList()
        return VideoStyleProfile(duration, sampleIntervalMs, shots, emptyList(), VideoAudioBeatMap(120f, beats, 1f), captions, cuts.map { VideoStyleTransition(it, "HARD_CUT", 1f,0L) }, listOf("No reference supplied; deterministic local fast-cut rules were used."))
    }
}

object VideoEditChatIntent {
    fun isRequest(text: String): Boolean {
        val value = text.lowercase()
        return listOf("reference video", "same style", "same as this", "match this video", "copy this style", "edit my video", "make a reel", "create a reel", "fast cuts", "video edit", "reel from", "last uploaded video", "last video", "latest file", "most recent video", "last-aa potta video", "last ah potta video", "indha reference", "intha reference", "this reference", "capcut edit", "capcut-kulla", "capcut correction").any { it in value } || ("reference" in value && ("edit" in value || "style" in value))
    }

    fun requestsLatestReference(text: String): Boolean {
        val value = text.lowercase()
        return listOf("last uploaded", "last video", "latest file", "most recent video", "last-aa potta", "last ah potta", "latest reference", "most recent reference").any { it in value }
    }
    fun requestsExtremeFastMode(text: String): Boolean {
        val value = text.lowercase()
        return listOf("extreme fast", "super fast", "total fast", "totally fast", "10 cuts", "10 transitions", "10 cut", "10 transition").any { it in value }
    }
    fun requestedDurationMs(text: String): Long {
        val match = Regex("(\\d{1,3})\\s*(seconds?|secs?|s)\\b", RegexOption.IGNORE_CASE).find(text)
        return (match?.groupValues?.getOrNull(1)?.toLongOrNull()?.times(1000L) ?: 30_000L).coerceIn(5_000L, 90_000L)
    }
}

data class VideoSplitPoint(val leftEndMs: Long, val rightStartMs: Long, val localOffsetMs: Long)

object VideoTimelineEditor {
    fun splitPoint(startMs: Long, endMs: Long?, playheadMs: Long): VideoSplitPoint? {
        if (playheadMs <= startMs || (endMs != null && playheadMs >= endMs)) return null
        return VideoSplitPoint(playheadMs, playheadMs, playheadMs - startMs)
    }

    fun reorderIndices(size: Int, fromIndex: Int, toIndex: Int): List<Int>? {
        if (fromIndex !in 0 until size || toIndex !in 0 until size) return null
        val order = (0 until size).toMutableList()
        val moved = order.removeAt(fromIndex)
        order.add(toIndex, moved)
        return order
    }

    fun splitAtPlayhead(project: VideoEditProject, index: Int, playheadMs: Long): VideoEditProject? {
        val clip = project.segments.getOrNull(index) ?: return null
        val split = splitPoint(clip.startMs, clip.endMs, playheadMs) ?: return null
        val local = split.localOffsetMs
        val firstCaptions = clip.timedCaptions.mapNotNull { c -> val end = min(c.endMs, local); if (c.startMs >= end) null else c.copy(endMs = end) }
        val secondCaptions = clip.timedCaptions.mapNotNull { c -> val start = max(c.startMs, local); if (c.endMs <= start) null else c.copy(startMs = start - local, endMs = c.endMs - local) }
        val (firstGraphics, secondGraphics) = MotionGraphicTimelineSplit.split(clip.motionGraphics, local)
        val first = clip.copy(endMs = split.leftEndMs, motionKeyframes = clip.motionKeyframes.filter { it.timeMs < local }, timedCaptions = firstCaptions, motionGraphics = firstGraphics, transitionOutMs = 0L)
        val second = clip.copy(startMs = split.rightStartMs, motionKeyframes = clip.motionKeyframes.filter { it.timeMs >= local }.map { it.copy(timeMs = it.timeMs - local) }, timedCaptions = secondCaptions, motionGraphics = secondGraphics, transitionInMs = 0L)
        val list = project.segments.toMutableList().apply { removeAt(index); add(index, first); add(index + 1, second) }
        return project.copy(segments = list)
    }
    fun reorder(project: VideoEditProject, fromIndex: Int, toIndex: Int): VideoEditProject? {
        val order = reorderIndices(project.segments.size, fromIndex, toIndex) ?: return null
        return project.copy(segments = order.map { project.segments[it] })
    }
}


data class VideoEditMediaInputs(val referenceUri: Uri?, val clipUris: List<Uri>)

object VideoEditMediaResolver {
    fun resolve(context: Context, attachedUris: List<Uri>, referenceRequested: Boolean, preferWorkspaceReference: Boolean = false, latestReferenceRequested: Boolean = false): VideoEditMediaInputs {
        fun isVideo(uri: Uri): Boolean {
            val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
            val name = ChatAttachmentProcessor.displayName(context, uri)
            val extension = name.substringAfterLast('.', "").lowercase()
            return mime.startsWith("video/") || extension in setOf("mp4", "mov", "mkv", "webm", "m4v", "3gp", "avi")
        }
        val attached = attachedUris.distinct().filter(::isVideo)
        val workspaceClips = WorkspaceFolderStore.listWorkspaceVideos(context).map { it.uri }
        if (!referenceRequested) return VideoEditMediaInputs(null, (attached + workspaceClips).distinct())
        // Workspace references are ordered by last-modified time, newest first.
        // For "last uploaded" use that newest Workspace item, then the last selected attachment.
        val workspaceReference = WorkspaceFolderStore.listReferenceVideos(context).firstOrNull()?.uri
        val attachedReference = if (latestReferenceRequested) attached.lastOrNull() else attached.firstOrNull()
        val rememberedReference = CapCutReferenceStore(context).lastReference()
        val reference = when {
            preferWorkspaceReference -> workspaceReference ?: attachedReference ?: rememberedReference
            latestReferenceRequested -> workspaceReference ?: attachedReference ?: rememberedReference
            else -> attachedReference ?: workspaceReference ?: rememberedReference
        } ?: throw IllegalArgumentException("Attach a reference video in Chat or place one in Workspace/reference videos.")
        val clips = (if (attachedReference != null && reference == attachedReference) attached.drop(1) else attached) + workspaceClips
        return VideoEditMediaInputs(reference, clips.distinct().filterNot { it == reference })
    }
}

/** Builds a native JARVIS timeline from user-selected/workspace clips; never exports automatically. */
object NativeVideoEditWorkflow {
    fun prepare(context: Context, utterance: String, base: VideoEditProject, attachedUris: List<Uri> = emptyList()): VideoStylePlan {
        val referenceRequested = utterance.contains("reference", true) ||
            utterance.contains("same style", true) || utterance.contains("match this video", true) ||
            utterance.contains("copy this style", true) || VideoEditChatIntent.requestsLatestReference(utterance)
        val inputs = VideoEditMediaResolver.resolve(
            context,
            attachedUris = attachedUris,
            referenceRequested = referenceRequested,
            preferWorkspaceReference = referenceRequested,
            latestReferenceRequested = VideoEditChatIntent.requestsLatestReference(utterance),
        )
        val analyzer = ReferenceVideoAnalyzer(context)
        val clips = inputs.clipUris.mapNotNull { uri ->
            analyzer.durationMs(uri).takeIf { it > 0L }?.let { VideoClipSource(uri, it) }
        }
        require(clips.isNotEmpty()) { "No source clips found. Add a video in Workspace or attach one in Chat before asking JARVIS to edit." }
        inputs.referenceUri?.let { CapCutReferenceStore(context).remember(it) }
        val availableDuration = clips.sumOf { it.durationMs }.coerceIn(5_000L, 90_000L)
        val profile = if (inputs.referenceUri != null) {
            analyzer.analyze(inputs.referenceUri).also { analyzed ->
                VideoStyleProfileStore(context).save(analyzed)
            }
        } else {
            val targetDuration = min(VideoEditChatIntent.requestedDurationMs(utterance), availableDuration)
            if (VideoEditChatIntent.requestsExtremeFastMode(utterance)) {
                FastReelPreset.profile(targetDuration)
            } else {
                NoReferenceReelRules.profile(targetDuration)
            }
        }
        return VideoStyleApplier.apply(profile, clips, base)
    }
}


data class VideoUndoSnapshot(val project: VideoEditProject, val remainingHistory: List<VideoEditProject>)

object VideoEditUndoHistory {
    fun record(history: List<VideoEditProject>, current: VideoEditProject, next: VideoEditProject, limit: Int = 20): List<VideoEditProject> {
        if (current == next) return history
        return (history + current).takeLast(limit.coerceAtLeast(1))
    }

    fun undo(history: List<VideoEditProject>): VideoUndoSnapshot? =
        history.lastOrNull()?.let { VideoUndoSnapshot(it, history.dropLast(1)) }
}
