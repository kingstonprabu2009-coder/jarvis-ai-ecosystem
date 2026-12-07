package com.kingston.jarvis.media

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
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
data class VideoFrameSignature(val timeMs: Long, val histogram: FloatArray, val spatialLuma: FloatArray, val averageLuma: Float, val motionEnergy: Float, val textBox: NormalizedTextBox? = null, val textConfidence: Float = 0f)
data class VideoStyleShot(val startMs: Long, val endMs: Long, val cutOnBeat: Boolean? = null) { val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L) }
data class VideoStyleTransition(val atMs: Long, val type: String, val confidence: Float)
data class VideoStyleSpeedChange(val startMs: Long, val endMs: Long, val kind: String, val confidence: Float)
data class VideoStyleCaption(val startMs: Long, val endMs: Long, val box: NormalizedTextBox, val estimatedFontScale: Float, val animationGuess: String, val confidence: Float)
data class VideoAudioBeatMap(val bpm: Float?, val beatTimesMs: List<Long>, val confidence: Float)

data class VideoStyleProfile(
    val durationMs: Long, val sampleIntervalMs: Long, val shots: List<VideoStyleShot>,
    val speedChanges: List<VideoStyleSpeedChange>, val audio: VideoAudioBeatMap,
    val captions: List<VideoStyleCaption>, val transitions: List<VideoStyleTransition>,
    val limitations: List<String>
) {
    fun toJson(): String = buildString {
        append("{\n  \"version\": 1,\n")
        append("  \"duration_ms\": " + durationMs + ",\n")
        append("  \"sample_interval_ms\": " + sampleIntervalMs + ",\n")
        append("  \"audio\": {\"bpm\": " + (audio.bpm?.toString() ?: "null") + ", \"confidence\": " + audio.confidence + ", \"beats_ms\": [" + audio.beatTimesMs.joinToString(", ") + "]},\n")
        append("  \"shots\": [\n")
        append(shots.mapIndexed { i, s ->
            "    {\"start_ms\": " + s.startMs + ", \"end_ms\": " + s.endMs + ", \"duration_ms\": " + s.durationMs +
                ", \"cut_on_beat\": " + (s.cutOnBeat?.toString() ?: "null") + "}" + if (i < shots.lastIndex) "," else ""
        }.joinToString("\n"))
        append("\n  ],\n  \"speed_changes\": [")
        append(speedChanges.joinToString(", ") { "{\"start_ms\":" + it.startMs + ",\"end_ms\":" + it.endMs + ",\"kind\":" + jsonString(it.kind) + ",\"confidence\":" + it.confidence + "}" })
        append("],\n  \"captions\": [")
        append(captions.joinToString(", ") { c ->
            "{\"start_ms\":" + c.startMs + ",\"end_ms\":" + c.endMs + ",\"text\":null,\"position\":{\"left\":" + c.box.left +
                ",\"top\":" + c.box.top + ",\"right\":" + c.box.right + ",\"bottom\":" + c.box.bottom + "},\"font_scale\":" +
                c.estimatedFontScale + ",\"animation_guess\":" + jsonString(c.animationGuess) + ",\"confidence\":" + c.confidence + "}"
        })
        append("],\n  \"transitions\": [")
        append(transitions.joinToString(", ") { "{\"at_ms\":" + it.atMs + ",\"type\":" + jsonString(it.type) + ",\"confidence\":" + it.confidence + "}" })
        append("],\n  \"limitations\": [" + limitations.joinToString(", ") { jsonString(it) } + "]\n}")
    }
    private fun jsonString(v: String) = "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r") + "\""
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

    fun buildProfile(durationMs: Long, sampleIntervalMs: Long, signatures: List<VideoFrameSignature>, audio: VideoAudioBeatMap = VideoAudioBeatMap(null, emptyList(), 0f)): VideoStyleProfile {
        require(durationMs > 0L) { "Reference video duration is unavailable." }
        val frames = signatures.sortedBy { it.timeMs }
        val cuts = mutableListOf<Long>()
        var lastCut = 0L
        for (i in 1 until frames.size) {
            if (frames[i].timeMs - lastCut >= 250L && visualDistance(frames[i - 1], frames[i]) >= 0.42f) {
                cuts += frames[i].timeMs.coerceIn(1L, durationMs - 1L)
                lastCut = frames[i].timeMs
            }
        }
        val boundaries = (listOf(0L) + cuts.distinct().sorted() + durationMs).distinct()
        val shots = boundaries.zipWithNext().filter { it.second > it.first }.mapIndexed { index, p ->
            val onBeat = if (index == 0 || audio.bpm == null || audio.beatTimesMs.isEmpty()) null
                else audio.beatTimesMs.minOf { abs(it - p.first) } <= max(70L, sampleIntervalMs)
            VideoStyleShot(p.first, p.second, onBeat)
        }
        val transitions = cuts.map { cut ->
            val nearby = frames.filter { abs(it.timeMs - cut) <= 450L }
            val fade = nearby.size >= 3 && nearby.count { it.averageLuma < 0.10f } >= 2
            val boundaryMotion = frames.minByOrNull { abs(it.timeMs - cut) }?.motionEnergy ?: 0f
            val type = when { fade -> "FADE"; boundaryMotion >= 0.18f -> "UNKNOWN"; else -> "HARD_CUT" }
            VideoStyleTransition(cut, type, when (type) { "FADE" -> 0.50f; "HARD_CUT" -> 0.68f; else -> 0.20f })
        }
        val captionCandidates = frames.filter { it.textBox != null && it.textConfidence >= 0.20f }
        val groups = mutableListOf<MutableList<VideoFrameSignature>>()
        captionCandidates.forEach { f ->
            val prev = groups.lastOrNull()?.lastOrNull()
            val a = f.textBox
            val b = prev?.textBox
            if (a != null && b != null && abs(a.left - b.left) < 0.18f && abs(a.top - b.top) < 0.16f && f.timeMs - prev.timeMs <= sampleIntervalMs * 2L) groups.last().add(f)
            else groups.add(mutableListOf(f))
        }
        val captions = groups.mapNotNull { g ->
            if (g.size < 2) return@mapNotNull null
            val boxes = g.mapNotNull { it.textBox }
            val box = NormalizedTextBox(boxes.map { it.left }.average().toFloat(), boxes.map { it.top }.average().toFloat(), boxes.map { it.right }.average().toFloat(), boxes.map { it.bottom }.average().toFloat())
            val pop = boxes.first().height > 0.01f && boxes.last().height / boxes.first().height > 1.28f
            VideoStyleCaption(g.first().timeMs, min(g.last().timeMs + sampleIntervalMs, g.last().timeMs + 500L), box, (box.height / 0.13f).coerceIn(0.55f, 1.8f), if (pop) "POSSIBLE_POP" else "UNKNOWN", (g.map { it.textConfidence }.average().toFloat() * 0.75f).coerceIn(0.1f, 0.45f))
        }
        val windows = frames.groupBy { it.timeMs / 500L }.toSortedMap().mapNotNull { (w, values) -> if (values.size < 2) null else w to values.map { it.motionEnergy }.average().toFloat() }
        val motionChanges = mutableListOf<VideoStyleSpeedChange>()
        for (i in 1 until windows.size) {
            val before = windows[i - 1].second.coerceAtLeast(0.002f)
            val current = windows[i].second.coerceAtLeast(0.002f)
            if (current / before >= 2.4f || before / current >= 2.4f) motionChanges += VideoStyleSpeedChange(windows[i].first * 500L, windows[i].first * 500L + 500L, "MOTION_CHANGE_NOT_CONFIRMED_SPEED", 0.25f)
        }
        val limits = mutableListOf(
            "Shot boundaries are sampled estimates, not frame-exact; nominal uncertainty is about ±" + sampleIntervalMs + " ms and depends on decoder seek accuracy.",
            "Visual motion changes are not proof of playback-speed changes; camera and subject movement can produce the same signal.",
            "Caption boxes are text-like regions only. Exact words, fonts, strokes, stickers and animation identity are not extracted.",
            "Only probable fades and likely hard cuts are classified. High-motion transitions are marked UNKNOWN; zoom, swipe and whip are not differentiated."
        )
        if (audio.bpm == null) limits += "Audio beat/BPM could not be estimated confidently from local audio decode."
        if (durationMs > 20_000L) limits += "Audio beat analysis is limited to the first 20 seconds of the reference."
        return VideoStyleProfile(durationMs, sampleIntervalMs, shots, motionChanges, audio, captions, transitions, limits)
    }
}

class ReferenceVideoAnalyzer(private val context: Context) {
    fun durationMs(uri: Uri): Long {
        val r = MediaMetadataRetriever()
        return try { r.setDataSource(context, uri); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L }
        finally { runCatching { r.release() } }
    }

    fun analyze(uri: Uri): VideoStyleProfile {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            val duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            require(duration > 0L) { "Could not read reference video duration." }
            val interval = max(100L, (duration / 1800L).coerceAtLeast(1L))
            val frames = mutableListOf<VideoFrameSignature>()
            var previous: ByteArray? = null
            var time = 0L
            while (time < duration) {
                val bitmap = r.getFrameAtTime(time * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
                if (bitmap != null) {
                    val pair = signature(bitmap, time, previous)
                    frames += pair.first
                    previous = pair.second
                    bitmap.recycle()
                }
                time += interval
            }
            val audio = runCatching { LocalAudioBeatAnalyzer(context).analyze(uri) }.getOrDefault(VideoAudioBeatMap(null, emptyList(), 0f))
            return VideoStyleAnalyzerLogic.buildProfile(duration, interval, frames, audio)
        } finally { runCatching { r.release() } }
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
            if (start != null) {
                val end = min(35, start + 5)
                textScore = (start until end).map { rowScores[it] }.average().toFloat()
                var minX = 63
                var maxX = 0
                for (y in start until end) for (x in 1 until 63) {
                    if (abs((luma[y * 64 + x - 1].toInt() and 255) - (luma[y * 64 + x].toInt() and 255)) > 42) { minX = min(minX, x); maxX = max(maxX, x) }
                }
                if (textScore >= 0.22f && maxX - minX >= 10) textBox = NormalizedTextBox(minX / 64f, start / 36f, maxX / 64f, end / 36f)
            }
            return VideoFrameSignature(time, hist, spatial, avg, motion, textBox, textScore.coerceAtMost(0.45f)) to luma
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
            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            val info = MediaCodec.BufferInfo()
            val energy = mutableListOf<Double>()
            var inputDone = false
            var outputDone = false
            var rate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
            var pcmEncoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) format.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
            var count = 0
            var sum = 0.0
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
                                    repeat(channels) { amp += if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) abs(out.float.toDouble()).coerceAtMost(1.0) else abs(out.short.toInt()).toDouble() / 32768.0 }
                                    sum += amp / channels
                                    count++
                                    if (count >= windowSamples) { energy += sum / count; count = 0; sum = 0.0 }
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
            if (energy.size < 500) return VideoAudioBeatMap(null, emptyList(), 0f)
            val onset = DoubleArray(energy.size) { i -> max(0.0, energy[i] - energy.subList(max(0, i - 8), i + 1).average()) }
            var bestLag = 0
            var best = 0.0
            for (lag in 30..100) {
                var cross = 0.0; var left = 0.0; var right = 0.0
                for (i in lag until onset.size) { cross += onset[i] * onset[i - lag]; left += onset[i] * onset[i]; right += onset[i - lag] * onset[i - lag] }
                val score = cross / sqrt((left * right).coerceAtLeast(1e-12))
                if (score > best) { best = score; bestLag = lag }
            }
            if (bestLag == 0 || best < 0.12) return VideoAudioBeatMap(null, emptyList(), best.toFloat())
            val beats = mutableListOf<Long>()
            var expected = onset.indices.maxByOrNull { onset[it] } ?: 0
            val radius = max(2, bestLag / 4)
            while (expected < onset.size) {
                val peak = (max(0, expected - radius)..min(onset.lastIndex, expected + radius)).maxByOrNull { onset[it] } ?: expected
                if (onset[peak] > onset.average() * 1.2) beats += peak * 10L
                expected = peak + bestLag
            }
            return VideoAudioBeatMap((6000.0 / bestLag).toFloat().coerceIn(60f, 200f), beats.distinct(), best.toFloat().coerceIn(0f, 1f))
        } finally {
            runCatching { codec?.stop() }; runCatching { codec?.release() }; runCatching { extractor.release() }
        }
    }
}

class VideoStyleProfileStore(context: Context) {
    private val folder = File(context.filesDir, "video-style-profiles")
    fun save(profile: VideoStyleProfile): File {
        check(folder.exists() || folder.mkdirs()) { "Could not create local style profile folder." }
        return File(folder, "last-reference-style.json").apply { writeText(profile.toJson(), Charsets.UTF_8) }
    }
}

data class VideoClipSource(val uri: Uri, val durationMs: Long)
data class VideoStylePlan(val project: VideoEditProject, val summary: String, val needsPart2: List<String>, val sourceDurationMs: Long, val plannedDurationMs: Long)

data class VideoSourceSlice(val sourceIndex: Int, val shotIndex: Int, val sourceStartMs: Long, val sourceEndMs: Long, val elapsedInShotMs: Long)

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
            val captions = profile.captions.mapNotNull { c ->
                val start = max(c.startMs, sliceStart)
                val end = min(c.endMs, sliceEnd)
                if (end <= start) null else TimedCaption(
                    "Add caption", start - sliceStart, end - sliceStart, "POP",
                    ((c.box.left + c.box.right) - 1f).coerceIn(-0.9f, 0.9f),
                    (1f - c.box.top - c.box.bottom).coerceIn(-0.9f, 0.9f),
                    c.estimatedFontScale.coerceIn(0.55f, 1.8f)
                )
            }
            val transition = profile.transitions.firstOrNull { abs(it.atMs - shot.startMs) <= profile.sampleIntervalMs * 2L }
            val fadeIn = if (transition?.type == "FADE" && slice.elapsedInShotMs == 0L) 300L else 0L
            if (transition?.type == "FADE" && fadeIn > 0L) {
                if (segments.isNotEmpty()) segments[segments.lastIndex] = segments.last().copy(transitionOutMs = 300L)
                needs += "Reference fade is approximated as a dip-to-black using the existing fade effect; exact crossfade needs Part 2."
            }
            if (transition != null && transition.type !in setOf("FADE", "HARD_CUT")) needs += "Transition at ${transition.atMs} ms needs Part 2 (${transition.type})."
            segments += VideoSegment(source.uri, slice.sourceStartMs, slice.sourceEndMs, timedCaptions = captions, transitionInMs = fadeIn)
            if (captions.isNotEmpty()) needs += "Exact caption words, font and sticker treatment need Part 2; POP timing/position is approximate."
        }
        if (profile.speedChanges.isNotEmpty()) needs += "Possible motion/speed changes were detected but not applied because camera/subject movement cannot be separated reliably."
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
        return VideoStyleProfile(duration, sampleIntervalMs, shots, emptyList(), VideoAudioBeatMap(120f, beats, 1f), captions, cuts.map { VideoStyleTransition(it, "HARD_CUT", 1f) }, listOf("No reference supplied; deterministic local fast-cut rules were used."))
    }
}

object VideoEditChatIntent {
    fun isRequest(text: String): Boolean {
        val value = text.lowercase()
        return listOf("reference video", "same style", "same as this", "match this video", "copy this style", "edit my video", "make a reel", "create a reel", "fast cuts", "video edit", "reel from").any { it in value } || ("reference" in value && ("edit" in value || "style" in value))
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
        val first = clip.copy(endMs = split.leftEndMs, motionKeyframes = clip.motionKeyframes.filter { it.timeMs < local }, timedCaptions = firstCaptions, transitionOutMs = 0L)
        val second = clip.copy(startMs = split.rightStartMs, motionKeyframes = clip.motionKeyframes.filter { it.timeMs >= local }.map { it.copy(timeMs = it.timeMs - local) }, timedCaptions = secondCaptions, transitionInMs = 0L)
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
    fun resolve(context: Context, attachedUris: List<Uri>, referenceRequested: Boolean, preferWorkspaceReference: Boolean = false): VideoEditMediaInputs {
        fun isVideo(uri: Uri): Boolean {
            val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
            val name = ChatAttachmentProcessor.displayName(context, uri)
            val extension = name.substringAfterLast('.', "").lowercase()
            return mime.startsWith("video/") || extension in setOf("mp4", "mov", "mkv", "webm", "m4v", "3gp", "avi")
        }
        val attached = attachedUris.distinct().filter(::isVideo)
        val workspaceClips = WorkspaceFolderStore.listWorkspaceVideos(context).map { it.uri }
        if (!referenceRequested) return VideoEditMediaInputs(null, (attached + workspaceClips).distinct())
        val workspaceReference = WorkspaceFolderStore.listReferenceVideos(context).firstOrNull()?.uri
        val attachedReference = if (preferWorkspaceReference && workspaceReference != null) null else attached.firstOrNull()
        val reference = (if (preferWorkspaceReference) workspaceReference ?: attachedReference else attachedReference ?: workspaceReference)
            ?: throw IllegalArgumentException("Attach a reference video in Chat or place one in Workspace/reference videos.")
        val clips = (if (attachedReference != null && reference == attachedReference) attached.drop(1) else attached) + workspaceClips
        return VideoEditMediaInputs(reference, clips.distinct().filterNot { it == reference })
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
