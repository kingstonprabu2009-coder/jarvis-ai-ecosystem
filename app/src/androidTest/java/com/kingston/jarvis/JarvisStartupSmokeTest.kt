package com.kingston.jarvis

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kingston.jarvis.voice.LiveVoiceForegroundService
import com.kingston.jarvis.voice.MicrophoneCapture
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Minimal device-startup proof, independent of network login and legacy local-ASR tests. */
@RunWith(AndroidJUnit4::class)
class JarvisStartupSmokeTest {
    @get:Rule
    val microphonePermission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)

    @Test
    fun launcherActivityResumesAndDrawsWithoutStartingLegacyAsr() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val declared = packageInfo.requestedPermissions.orEmpty().toSet()
        assertTrue("RECORD_AUDIO missing from merged manifest", Manifest.permission.RECORD_AUDIO in declared)
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            assertTrue("FOREGROUND_SERVICE_MICROPHONE missing from merged manifest", "android.permission.FOREGROUND_SERVICE_MICROPHONE" in declared)
        }
        context.packageManager.getServiceInfo(android.content.ComponentName(context, LiveVoiceForegroundService::class.java), PackageManager.GET_META_DATA)

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            instrumentation.waitForIdleSync()
            val attached = CountDownLatch(1)
            scenario.onActivity { activity ->
                assertTrue("MainActivity is finishing after launch", !activity.isFinishing)
                assertTrue("MainActivity did not reach RESUMED", activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
                val content = activity.window.decorView.findViewById<View>(android.R.id.content)
                assertNotNull("Activity content view missing", content)
                if (content!!.isAttachedToWindow && content.width > 0 && content.height > 0) attached.countDown()
                content.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                    if (view.isAttachedToWindow && view.width > 0 && view.height > 0) attached.countDown()
                }
            }
            assertTrue("MainActivity content never attached/measured", attached.await(15, TimeUnit.SECONDS))
        } finally {
            scenario.close()
        }
    }

    @Test
    fun directPcmMicrophoneInitializesAndStopsCleanly() {
        val capture = MicrophoneCapture()
        val failure = AtomicReference<Throwable?>(null)
        try {
            capture.startPcmLiveSession(
                configuredSilenceMs = { 1200L },
                onPcm = {},
                onAudioEnd = { _ -> },
                onFailure = { failure.set(it) },
            )
            val deadline = SystemClock.elapsedRealtime() + 10_000L
            while (!capture.isLiveSessionRunning && failure.get() == null && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(50)
            }
            failure.get()?.let { throw AssertionError("Direct PCM microphone initialization failed", it) }
            assertTrue("AudioRecord never entered active 16 kHz PCM capture", capture.isLiveSessionRunning)
        } finally {
            capture.stopLiveSession()
            capture.shutdown()
        }
        assertTrue("Microphone session remained active after shutdown", !capture.isLiveSessionRunning)
    }
}
