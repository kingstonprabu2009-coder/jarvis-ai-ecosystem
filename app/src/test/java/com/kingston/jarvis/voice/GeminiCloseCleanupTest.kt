package com.kingston.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class GeminiCloseCleanupTest {
    @Test
    fun networkCleanupRunsOnDedicatedBackgroundThread() {
        val caller = Thread.currentThread()
        val completed = CountDownLatch(1)
        var cleanupThread: Thread? = null

        val worker = dispatchGeminiCloseCleanup {
            cleanupThread = Thread.currentThread()
            completed.countDown()
        }

        assertTrue("close cleanup did not complete", completed.await(2, TimeUnit.SECONDS))
        assertNotSame(caller, worker)
        assertEquals("JarvisGeminiLiveClose", worker.name)
        assertNotSame(caller, cleanupThread)
        assertEquals(worker, cleanupThread)
    }
}
