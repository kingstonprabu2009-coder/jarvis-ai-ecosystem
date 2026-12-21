package com.kingston.jarvis.media

import android.media.MediaFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoExportRuntimeTest {
    private fun strong(codecs: List<VideoCodecCapability> = listOf(
        VideoCodecCapability("vendor.avc.encoder", MediaFormat.MIMETYPE_VIDEO_AVC, true, true, 3840, 2160, 60),
        VideoCodecCapability("vendor.hevc.encoder", MediaFormat.MIMETYPE_VIDEO_HEVC, true, true, 3840, 2160, 60),
        VideoCodecCapability("vendor.avc.decoder", MediaFormat.MIMETYPE_VIDEO_AVC, false, true, 3840, 2160, 60)
    )) = DeviceVideoCapabilities(codecs, 384, 6L * 1024L * 1024L * 1024L, 2L * 1024L * 1024L * 1024L)

    @Test fun strongDeviceKeepsFullHdAndUsesSixtyWhenSupported() {
        val choice = VideoExportPolicy.choose(strong(), "9:16")
        assertEquals(1080, choice.width)
        assertEquals(1920, choice.height)
        assertEquals(60, choice.fps)
        assertFalse(choice.weakDevice)
    }

    @Test fun weakDeviceUsesConservativeHdWithoutChangingManualOverride() {
        val weak = strong().copy(totalRamBytes = 2L * 1024L * 1024L * 1024L)
        val automatic = VideoExportPolicy.choose(weak, "9:16")
        assertEquals(720, automatic.width)
        assertEquals(1280, automatic.height)
        assertEquals(30, automatic.fps)
        val override = VideoExportPolicy.choose(weak, "9:16", VideoExportPolicy.FULL_HD_30)
        assertEquals(1080, override.width)
        assertEquals(1920, override.height)
    }

    @Test fun sixtyFpsAtHdDoesNotForceFullHdSixty() {
        val caps = strong(listOf(VideoCodecCapability("avc", MediaFormat.MIMETYPE_VIDEO_AVC, true, true, 3840, 2160, 60, 30)))
        val choice = VideoExportPolicy.choose(caps, "16:9")
        assertEquals(1920, choice.width)
        assertEquals(1080, choice.height)
        assertEquals(30, choice.fps)
    }

    @Test fun unsupportedSixtyFpsOverrideFallsBackToThirty() {
        val caps = strong(listOf(VideoCodecCapability("avc", MediaFormat.MIMETYPE_VIDEO_AVC, true, true, 1920, 1920, 30)))
        val choice = VideoExportPolicy.choose(caps, "16:9", VideoExportPolicy.FULL_HD_60)
        assertEquals(30, choice.fps)
        assertEquals(1920, choice.width)
        assertEquals(1080, choice.height)
    }

    @Test fun hevcIsAvailableWhenNoH264EncoderExists() {
        val caps = strong(listOf(VideoCodecCapability("hevc", MediaFormat.MIMETYPE_VIDEO_HEVC, true, true, 3840, 2160, 30)))
        val choice = VideoExportPolicy.choose(caps, "16:9")
        assertEquals(MediaFormat.MIMETYPE_VIDEO_HEVC, choice.mime)
    }

    @Test fun exportStorageEstimateHasSafetyReserve() {
        assertTrue(VideoExportPreflight.requiredBytes(30_000L, 1080, 1920, 30) >= 256L * VideoExportPreflight.MIB)
    }

    @Test fun recoveryIsOfferedOnlyForInterruptedRunningExports() {
        assertTrue(VideoExportRecoveryPolicy.canResume("RUNNING"))
        assertFalse(VideoExportRecoveryPolicy.canResume("COMPLETE"))
        assertFalse(VideoExportRecoveryPolicy.canResume("CANCELLED"))
        assertTrue(VideoExportRecoveryPolicy.canReuseCompletedOutput("COMPLETE", 200L, 100L))
        assertFalse(VideoExportRecoveryPolicy.canReuseCompletedOutput("COMPLETE", 100L, 100L))
        assertFalse(VideoExportRecoveryPolicy.canReuseCompletedOutput("COMPLETE", 90L, 100L))
        assertFalse(VideoExportRecoveryPolicy.canReuseCompletedOutput("RUNNING", 200L, 100L))
    }

    @Test fun thermalAndMemoryGuardsStopOnlyAtSafetyThresholds() {
        assertEquals("THERMAL", VideoExportSafetyPolicy.stopReason(true, 4, 512L * VideoExportPreflight.MIB))
        assertEquals("MEMORY", VideoExportSafetyPolicy.stopReason(false, 0, 32L * VideoExportPreflight.MIB))
        assertTrue(VideoExportSafetyPolicy.stopReason(false, 0, 512L * VideoExportPreflight.MIB) == null)
    }

    @Test fun outputVerificationAcceptsPortraitRotationAndRejectsWrongDurationOrSize() {
        assertTrue(VideoExportVerificationPolicy.error(1080,1920,10_000,1920,1080,90,9_500) == null)
        assertTrue(VideoExportVerificationPolicy.error(1080,1920,10_000,1280,720,0,9_500)!!.contains("expected"))
        assertTrue(VideoExportVerificationPolicy.error(1080,1920,10_000,1920,1080,90,0)!!.contains("duration"))
    }

    @Test fun outputSampleTimesCoverStartMiddleAndEndWithoutDuplicates() {
        assertEquals(listOf(0L,5_000L,9_999L),VideoExportVerificationPolicy.sampleTimes(10_000L))
        assertEquals(listOf(0L),VideoExportVerificationPolicy.sampleTimes(1L))
        assertTrue(VideoExportVerificationPolicy.sampleTimes(0L).isEmpty())
    }

    @Test fun outputStreamValidationRequiresVideoAndDecodableFrame() {
        assertTrue(VideoExportVerificationPolicy.streamError(false,false,false,1,3)!!.contains("video stream"))
        assertTrue(VideoExportVerificationPolicy.streamError(true,false,false,0,3)!!.contains("frame could be decoded"))
        assertNull(VideoExportVerificationPolicy.streamError(true,false,false,1,3))
    }

    @Test fun outputStreamValidationRequiresAudioOnlyForAnExplicitSfxMix() {
        assertTrue(VideoExportVerificationPolicy.streamError(true,true,false,2,3)!!.contains("audio track"))
        assertNull(VideoExportVerificationPolicy.streamError(true,false,false,2,3))
        assertNull(VideoExportVerificationPolicy.streamError(true,true,true,2,3))
    }

    @Test fun lowStoragePreflightRejectsInsufficientSpace() {
        assertFalse(VideoExportPreflight.hasEnoughSpace(100L,101L))
        assertTrue(VideoExportPreflight.hasEnoughSpace(101L,101L))
    }

    @Test fun analysisCacheKeyChangesWithSourceMetadata() {
        assertEquals(VideoAnalysisCacheKey.create("content://media/external/video/7", 12_000L, 500L), VideoAnalysisCacheKey.create("content://media/external/video/7", 12_000L, 500L))
        assertFalse(VideoAnalysisCacheKey.create("content://media/external/video/7", 12_000L, 500L) == VideoAnalysisCacheKey.create("content://media/external/video/7", 12_000L, 501L))
    }
}

class RenderWorkerGateTest {
    @org.junit.Test fun stoppedOrAbandonedWorkersCannotStartLateExports() {
        org.junit.Assert.assertTrue(RenderWorkerGate.mayStart(false, false))
        org.junit.Assert.assertFalse(RenderWorkerGate.mayStart(true, false))
        org.junit.Assert.assertFalse(RenderWorkerGate.mayStart(false, true))
        org.junit.Assert.assertFalse(RenderWorkerGate.mayStart(true, true))
    }
}

class VideoExportProcessLockTest {
    @org.junit.Test fun onlyOneProcessCanOwnTheExportLockAtATime() {
        val directory = java.nio.file.Files.createTempDirectory("jarvis-render-lock").toFile()
        val first = VideoExportProcessLock.acquire(directory)
        org.junit.Assert.assertNotNull(first)
        org.junit.Assert.assertNull(VideoExportProcessLock.acquire(directory))
        first!!.close()
        val second = VideoExportProcessLock.acquire(directory)
        org.junit.Assert.assertNotNull(second)
        second!!.close()
        directory.deleteRecursively()
    }
}
