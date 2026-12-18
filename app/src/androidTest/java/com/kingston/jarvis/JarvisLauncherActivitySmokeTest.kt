package com.kingston.jarvis

import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** CI gate proving the actual launcher Activity opens and draws on an Android emulator. */
@RunWith(AndroidJUnit4::class)
class JarvisLauncherActivitySmokeTest {
    @Test
    fun mainActivityLaunchesAndAttachesComposeContent() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            instrumentation.waitForIdleSync()
            val attached = CountDownLatch(1)
            scenario.onActivity { activity ->
                assertTrue("MainActivity is finishing after launch", !activity.isFinishing)
                assertTrue("MainActivity did not reach RESUMED", activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
                val content = requireNotNull(activity.window.decorView.findViewById<View>(android.R.id.content)) {
                    "Activity content view missing"
                }
                if (content.isAttachedToWindow && content.width > 0 && content.height > 0) attached.countDown()
                content.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                    if (view.isAttachedToWindow && view.width > 0 && view.height > 0) attached.countDown()
                }
            }
            assertTrue("MainActivity Compose content never attached/measured", attached.await(20, TimeUnit.SECONDS))
        } finally {
            scenario.close()
        }
    }
}
