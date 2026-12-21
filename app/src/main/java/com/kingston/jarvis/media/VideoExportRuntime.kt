package com.kingston.jarvis.media

import android.app.ActivityManager
import android.content.Context
import android.util.AtomicFile
import android.media.MediaCodecList
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.security.MessageDigest

/** Runtime codec inventory; capabilities are queried from the device, never from a model allow-list. */
data class VideoCodecCapability(
    val name: String,
    val mime: String,
    val encoder: Boolean,
    val hardware: Boolean?,
    val maxWidth: Int,
    val maxHeight: Int,
    val maxFps: Int,
    val maxFps1080: Int = maxFps
)

data class DeviceVideoCapabilities(
    val codecs: List<VideoCodecCapability>,
    val memoryClassMb: Int,
    val totalRamBytes: Long,
    val availableRamBytes: Long
) {
    val h264Encoders get() = codecs.filter { it.encoder && it.mime == MediaFormat.MIMETYPE_VIDEO_AVC }
    val hevcEncoders get() = codecs.filter { it.encoder && it.mime == MediaFormat.MIMETYPE_VIDEO_HEVC }
    val h264Decoders get() = codecs.filter { !it.encoder && it.mime == MediaFormat.MIMETYPE_VIDEO_AVC }
    val hevcDecoders get() = codecs.filter { !it.encoder && it.mime == MediaFormat.MIMETYPE_VIDEO_HEVC }
    val videoDecoders get() = h264Decoders + hevcDecoders
}

data class VideoExportChoice(
    val mime: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val preferredHardware: Boolean?,
    val codecName: String,
    val qualityMode: String,
    val weakDevice: Boolean
)

object VideoExportPolicy {
    const val AUTO = "AUTO"
    const val FULL_HD_30 = "1080P30"
    const val FULL_HD_60 = "1080P60"
    const val HD_30 = "720P30"
    @Volatile private var codecInventory: List<VideoCodecCapability>? = null

    fun choose(capabilities: DeviceVideoCapabilities, aspectRatio: String, override: String = AUTO): VideoExportChoice {
        val all = capabilities.h264Encoders + capabilities.hevcEncoders
        require(all.isNotEmpty()) { "No compatible H.264 or HEVC video encoder was found. / H.264 அல்லது HEVC வீடியோ என்கோடர் கிடைக்கவில்லை." }
        val weak = capabilities.totalRamBytes in 1 until (3L * 1024L * 1024L * 1024L) || (capabilities.totalRamBytes <= 0L && capabilities.memoryClassMb < 192)
        val supports1080 = all.any { it.maxWidth >= 1920 && it.maxHeight >= 1080 } || all.any { it.maxWidth >= 1080 && it.maxHeight >= 1920 }
        val supports60 = all.any { it.maxFps1080 >= 60 && ((it.maxWidth >= 1920 && it.maxHeight >= 1080) || (it.maxWidth >= 1080 && it.maxHeight >= 1920)) }
        val mode = when (override) {
            FULL_HD_30 -> if (supports1080) FULL_HD_30 else HD_30
            FULL_HD_60 -> if (supports60) FULL_HD_60 else if (supports1080) FULL_HD_30 else HD_30
            HD_30 -> HD_30
            else -> when {
                weak || !supports1080 -> HD_30
                supports60 -> FULL_HD_60
                else -> FULL_HD_30
            }
        }
        val portrait = aspectRatio != "16:9"
        val width = if (mode == HD_30) if (portrait) 720 else 1280 else if (portrait) 1080 else 1920
        val height = if (mode == HD_30) if (portrait) 1280 else 720 else if (portrait) 1920 else 1080
        val fps = if (mode == FULL_HD_60) 60 else 30
        val candidate = all.filter { codec ->
            val sizeSupported = (codec.maxWidth >= width && codec.maxHeight >= height) || (codec.maxWidth >= height && codec.maxHeight >= width)
            val fpsSupported = if (mode == FULL_HD_60 || mode == FULL_HD_30) codec.maxFps1080 >= fps else codec.maxFps >= fps
            sizeSupported && fpsSupported
        }.sortedWith(compareByDescending<VideoCodecCapability> { it.hardware == true }.thenByDescending { it.mime == MediaFormat.MIMETYPE_VIDEO_AVC })
            .firstOrNull() ?: all.sortedWith(compareByDescending<VideoCodecCapability> { it.hardware == true }.thenByDescending { it.maxWidth.toLong() * it.maxHeight }.thenByDescending { it.maxFps }).first()
        val safeFps = minOf(fps, candidate.maxFps.coerceAtLeast(24))
        return VideoExportChoice(candidate.mime, width, height, safeFps, candidate.hardware, candidate.name, mode, weak)
    }

    fun detect(context: Context): DeviceVideoCapabilities {
        val cached = codecInventory ?: synchronized(this) {
            codecInventory ?: run {
                val found = mutableListOf<VideoCodecCapability>()
                val supported = setOf(MediaFormat.MIMETYPE_VIDEO_AVC, MediaFormat.MIMETYPE_VIDEO_HEVC)
                MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.forEach { info ->
                    info.supportedTypes.filter { it in supported }.forEach mimeLoop@ { mime ->
                        val caps = runCatching { info.getCapabilitiesForType(mime).videoCapabilities }.getOrNull() ?: return@mimeLoop
                        val width = runCatching { caps.supportedWidths.upper }.getOrDefault(0)
                        val height = runCatching { caps.supportedHeights.upper }.getOrDefault(0)
                        val candidateSizes = listOf(width to height, 3840 to 2160, 1920 to 1080, 1080 to 1920, 1280 to 720, 720 to 1280)
                        val fps = candidateSizes.distinct().mapNotNull { (w,h) -> runCatching { caps.getSupportedFrameRatesFor(w,h).upper.toInt() }.getOrNull() }.maxOrNull() ?: 30
                        val fps1080 = listOf(1920 to 1080,1080 to 1920).mapNotNull { (w,h) -> runCatching { caps.getSupportedFrameRatesFor(w,h).upper.toInt() }.getOrNull() }.maxOrNull() ?: 30
                        val hardware = if (Build.VERSION.SDK_INT >= 29) runCatching { info.isHardwareAccelerated }.getOrNull() else null
                        found += VideoCodecCapability(info.name, mime, info.isEncoder, hardware, width, height, fps, fps1080)
                    }
                }
                found.toList().also { codecInventory = it }
            }
        }
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
        return DeviceVideoCapabilities(cached, manager.memoryClass, memory.totalMem, memory.availMem)
    }
}

object VideoExportOverrideStore {
    fun get(context: Context): String = context.getSharedPreferences("jarvis_video_export_v1", Context.MODE_PRIVATE).getString("quality_override", VideoExportPolicy.AUTO) ?: VideoExportPolicy.AUTO
    fun set(context: Context, value: String) { context.getSharedPreferences("jarvis_video_export_v1", Context.MODE_PRIVATE).edit().putString("quality_override", value).apply() }
}

/** A pending export is replayed from the saved edit project after process death; Transformer has no frame checkpoint API. */
class VideoExportJournal(private val context: Context) {
    private val atomicFile = AtomicFile(File(context.applicationContext.filesDir, "jarvis-video-export-journal.json"))

    @Synchronized private fun read(): JSONObject? = runCatching {
        atomicFile.openRead().bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
    }.getOrNull()

    @Synchronized private fun write(json: JSONObject) {
        val stream = atomicFile.startWrite()
        try {
            stream.write(json.toString().toByteArray(Charsets.UTF_8))
            stream.fd.sync()
            atomicFile.finishWrite(stream)
        } catch (error: Exception) {
            atomicFile.failWrite(stream)
            throw error
        }
    }

    fun begin(outputPath: String, project: VideoEditProject) {
        if (needsRecovery()) outputPath()?.let { path -> File(path).takeIf { file -> file.isFile }?.delete() }
        EditProjectStore(context).saveRenderSnapshot(project)
        write(JSONObject().put("state", "RUNNING").put("output", outputPath).put("started_at", System.currentTimeMillis()).put("completed_at", 0L))
    }

    fun complete() { val json = read() ?: JSONObject(); write(json.put("state", "COMPLETE").put("completed_at", System.currentTimeMillis())) }
    fun cancel() { val json = read() ?: JSONObject(); write(json.put("state", "CANCELLED")) }
    fun fail() { val json = read() ?: JSONObject(); write(json.put("state", "FAILED")) }
    fun needsRecovery(): Boolean = VideoExportRecoveryPolicy.canResume(read()?.optString("state"))
    fun recoveryMessage(): String? = if (needsRecovery()) "A previous export was interrupted. Resume restarts the render from the beginning. / முந்தைய ஏற்றுமதி தடைப்பட்டது. Resume செய்தால் தொடக்கம் முதல் மீண்டும் உருவாக்கும்." else null
    fun outputPath(): String? = read()?.optString("output")?.takeIf { it.isNotBlank() }
    fun completedOutputPath(queuedAtMs: Long): String? {
        val json = read() ?: return null
        if (!VideoExportRecoveryPolicy.canReuseCompletedOutput(json.optString("state"), json.optLong("completed_at", 0L), queuedAtMs)) return null
        return outputPath()?.takeIf { path -> File(path).isFile && File(path).length() > 0L }
    }

    companion object { fun hasPending(context: Context) = VideoExportJournal(context).needsRecovery() }
}

object VideoExportPreflight {
    const val MIB = 1024L * 1024L
    fun requiredBytes(durationMs: Long, width: Int, height: Int, fps: Int): Long {
        val fullHd = maxOf(width,height) >= 1920 && minOf(width,height) >= 1080
        val bitsPerSecond = when { fullHd && fps >= 60 -> 18_000_000L; fullHd -> 10_000_000L; else -> 5_000_000L }
        val estimated = (durationMs.coerceAtLeast(1L) * bitsPerSecond / 8_000L)
        return maxOf(256L * MIB, estimated * 13L / 10L + 128L * MIB)
    }
    fun availableBytes(directory: File): Long = runCatching { StatFs(directory.absolutePath).availableBytes }.getOrDefault(0L)
    fun hasEnoughSpace(availableBytes: Long, requiredBytes: Long): Boolean = availableBytes >= requiredBytes
}

object VideoExportRecoveryPolicy {
    fun canResume(state: String?): Boolean = state == "RUNNING"
    fun canReuseCompletedOutput(state: String?, completedAtMs: Long, queuedAtMs: Long): Boolean = state == "COMPLETE" && queuedAtMs > 0L && completedAtMs > queuedAtMs
}

object VideoExportSafetyPolicy {
    const val MIN_AVAILABLE_MEMORY_BYTES = 72L * VideoExportPreflight.MIB
    fun stopReason(thermalApiAvailable: Boolean, thermalStatus: Int, availableMemoryBytes: Long): String? = when {
        thermalApiAvailable && thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE -> "THERMAL"
        availableMemoryBytes < MIN_AVAILABLE_MEMORY_BYTES -> "MEMORY"
        else -> null
    }
}

object VideoExportVerificationPolicy {
    fun error(expectedWidth: Int, expectedHeight: Int, expectedDurationMs: Long, encodedWidth: Int, encodedHeight: Int, rotationDegrees: Int, actualDurationMs: Long): String? {
        val displayWidth = if (rotationDegrees % 180 != 0) encodedHeight else encodedWidth
        val displayHeight = if (rotationDegrees % 180 != 0) encodedWidth else encodedHeight
        val durationPlausible = actualDurationMs > 0L && (expectedDurationMs <= 0L || actualDurationMs in (expectedDurationMs / 5L).coerceAtLeast(1L)..(expectedDurationMs * 5L))
        return when {
            !durationPlausible -> "Export verification failed: output duration $actualDurationMs ms is missing or implausible for an approximately $expectedDurationMs ms timeline."
            displayWidth != expectedWidth || displayHeight != expectedHeight -> "Export verification failed: expected ${expectedWidth}×${expectedHeight}, got ${displayWidth}×${displayHeight}."
            else -> null
        }
    }

    fun sampleTimes(durationMs:Long):List<Long>{
        if(durationMs<=0L)return emptyList()
        return listOf(0L,durationMs/2L,(durationMs-1L).coerceAtLeast(0L)).distinct().sorted()
    }

    fun streamError(hasVideoTrack:Boolean,expectedAudioTrack:Boolean,hasAudioTrack:Boolean,decodedSampleCount:Int,requestedSampleCount:Int):String?=when{
        !hasVideoTrack->"Export verification failed: the output has no video stream."
        expectedAudioTrack&&!hasAudioTrack->"Export verification failed: an audio track was expected from the selected SFX mix but is missing."
        requestedSampleCount<=0||decodedSampleCount<=0->"Export verification failed: no representative video frame could be decoded."
        else->null
    }
}

object VideoExportSafety {
    fun thermalStatus(context: Context): Int = if (Build.VERSION.SDK_INT >= 29) runCatching { (context.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus }.getOrDefault(PowerManager.THERMAL_STATUS_NONE) else PowerManager.THERMAL_STATUS_NONE
    fun availableMemoryBytes(context: Context): Long {
        val info = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        return info.availMem
    }
}

object VideoExportSpeedLog {
    fun write(context: Context, choice: VideoExportChoice, durationMs: Long, elapsedMs: Long, actualEncoderName: String?, actualHardware: Boolean? = null, status: String = "SUCCESS", actualFps: Int? = null, actualMime: String? = null): File? = runCatching {
        val folder = File(context.filesDir, "video-export-logs")
        check(folder.exists() || folder.mkdirs())
        val encoder = actualEncoderName?.takeIf { it.isNotBlank() } ?: choice.codecName
        val encoderType = when (actualHardware) { true -> "hardware"; false -> "software"; null -> when(choice.preferredHardware){true->"hardware-preferred-unverified";false->"software-preferred-unverified";null->"platform-selected-unverified"} }
        val encoderPreference = when(choice.preferredHardware){true->"hardware";false->"software";null->"platform-selector-hardware-first"}
        val json = JSONObject()
            .put("device_model", Build.MODEL)
            .put("device_manufacturer", Build.MANUFACTURER)
            .put("codec", when(actualMime ?: choice.mime){MediaFormat.MIMETYPE_VIDEO_HEVC->"HEVC";MediaFormat.MIMETYPE_VIDEO_AVC->"H.264";else->actualMime ?: choice.mime})
            .put("target_codec", if (choice.mime == MediaFormat.MIMETYPE_VIDEO_HEVC) "HEVC" else "H.264")
            .put("codec_verified", actualMime != null)
            .put("encoder_name", encoder)
            .put("encoder_type", encoderType)
            .put("encoder_preference", encoderPreference)
            .put("encoder_type_verified", actualHardware != null)
            .put("duration_ms", durationMs)
            .put("fps", actualFps ?: choice.fps)
            .put("target_fps", choice.fps)
            .put("fps_verified", actualFps != null)
            .put("width", choice.width)
            .put("height", choice.height)
            .put("time_taken_ms", elapsedMs)
            .put("status", status)
            .put("logged_at_ms", System.currentTimeMillis())
        File(folder, "export-${System.currentTimeMillis()}.json").apply { writeText(json.toString(2), Charsets.UTF_8) }
    }.getOrNull()
}

/** Content-URI identity cache key. It is local-only and includes available size metadata. */
object VideoAnalysisCacheKey {
    fun create(uri: Uri, durationMs: Long, sizeBytes: Long): String = create(uri.toString(), durationMs, sizeBytes)
    fun create(uriIdentity: String, durationMs: Long, sizeBytes: Long): String {
        val raw = "${uriIdentity}|${durationMs}|${sizeBytes}"
        return MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}

/** Prevents a stopped or timed-out WorkManager task from starting a late export on the main looper. */
object RenderWorkerGate {
    fun mayStart(isStopped: Boolean, abandoned: Boolean): Boolean = !isStopped && !abandoned
}

/** OS-level lock shared by the UI process and the dedicated render process. */
class VideoExportProcessLock private constructor(
    private val file: RandomAccessFile,
    private val channel: FileChannel,
    private val lock: FileLock
) : AutoCloseable {
    override fun close() {
        runCatching { lock.release() }
        runCatching { channel.close() }
        runCatching { file.close() }
    }

    companion object {
        fun acquire(directory: File): VideoExportProcessLock? {
            if (!directory.exists() && !directory.mkdirs()) return null
            val file = runCatching { RandomAccessFile(File(directory, "jarvis-video-export.lock"), "rw") }.getOrNull() ?: return null
            val channel = file.channel
            val lock = try { channel.tryLock() } catch (_: OverlappingFileLockException) { null } catch (_: Exception) { null }
            if (lock == null) { runCatching { channel.close() }; runCatching { file.close() }; return null }
            return VideoExportProcessLock(file, channel, lock)
        }
    }
}
