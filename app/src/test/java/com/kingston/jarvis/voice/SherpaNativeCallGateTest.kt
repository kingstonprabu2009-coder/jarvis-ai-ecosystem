package com.kingston.jarvis.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class SherpaNativeCallGateTest {
    @Test fun releaseCannotEnterNativeStateUntilInFlightDecodeLeavesGate() {
        val gate = SherpaNativeCallGate()
        val decodeStarted = CountDownLatch(1)
        val allowDecodeReturn = CountDownLatch(1)
        val releaseAttempted = CountDownLatch(1)
        val releaseFinished = CountDownLatch(1)
        val releaseEnteredWhileDecodeActive = AtomicBoolean(false)
        val decodeActive = AtomicBoolean(false)

        val decode = Thread {
            gate.call {
                decodeActive.set(true)
                decodeStarted.countDown()
                check(allowDecodeReturn.await(5, TimeUnit.SECONDS))
                decodeActive.set(false)
            }
        }
        val release = Thread {
            releaseAttempted.countDown()
            gate.call {
                releaseEnteredWhileDecodeActive.set(decodeActive.get())
                releaseFinished.countDown()
            }
        }
        decode.start()
        assertTrue("decode did not enter the native gate", decodeStarted.await(2, TimeUnit.SECONDS))
        release.start()
        assertTrue("release did not attempt the gate", releaseAttempted.await(2, TimeUnit.SECONDS))
        val blockedDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
        while (release.state != Thread.State.WAITING && System.nanoTime() < blockedDeadline) Thread.yield()
        assertTrue("release did not wait for the active native call", release.state == Thread.State.WAITING)
        assertFalse("release completed before decode returned", releaseFinished.await(100, TimeUnit.MILLISECONDS))
        allowDecodeReturn.countDown()
        assertTrue("release did not run after decode completed", releaseFinished.await(2, TimeUnit.SECONDS))
        assertFalse("release overlapped the native decode", releaseEnteredWhileDecodeActive.get())
        decode.join(2_000L)
        release.join(2_000L)
        assertFalse("decode thread did not finish", decode.isAlive)
        assertFalse("release thread did not finish", release.isAlive)
    }

    @Test fun oneNativeSessionCanNestItsIndividualNativeCalls() {
        val gate = SherpaNativeCallGate()
        val result = gate.call { gate.call { "session-and-decode" } }
        org.junit.Assert.assertEquals("session-and-decode", result)
    }
}
