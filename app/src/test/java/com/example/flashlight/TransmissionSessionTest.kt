package com.example.flashlight

import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class TransmissionSessionTest {
    private val pulses = AbsoluteTransmitter.prepare("0", 10, 9)
    private fun await(latch: CountDownLatch) = assertTrue("Worker timeout", latch.await(3, TimeUnit.SECONDS))

    @Test fun cameraErrorsAreDeliveredAsResultsAndGateIsReleased() {
        val delivered = CountDownLatch(1)
        val error = SecurityException("Camera blocked")
        var result: TransmissionSession.Result? = null
        val session = TransmissionSession({ _, _ -> throw error }, { it() }, { result = it; delivered.countDown() })
        assertTrue(session.start(pulses, 0))
        await(delivered)
        assertSame(error, (result as TransmissionSession.Result.Failed).error)
        assertFalse(session.isRunning)
        val nextDone = CountDownLatch(1)
        val next = TransmissionSession({ _, _ -> }, { it() }, { nextDone.countDown() })
        assertTrue(next.start(pulses, 0)); await(nextDone)
    }

    @Test fun newActivityCannotStartUntilOldHardwareCallActuallyEnds() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val done = CountDownLatch(1)
        val first = TransmissionSession({ _, _ ->
            entered.countDown()
            while (release.count > 0) try { release.await() } catch (_: InterruptedException) { }
        }, { it() }, { done.countDown() })
        val second = TransmissionSession({ _, _ -> }, { it() }, { })
        try {
            assertTrue(first.start(pulses, 0)); await(entered)
            first.cancel()
            assertFalse(second.start(pulses, 0))
        } finally { release.countDown() }
        await(done)
    }

    @Test fun cancelledWaitReportsCancellation() {
        val entered = CountDownLatch(1)
        val done = CountDownLatch(1)
        var result: TransmissionSession.Result? = null
        val session = TransmissionSession({ _, _ -> entered.countDown(); CountDownLatch(1).await() },
            { it() }, { result = it; done.countDown() })
        assertTrue(session.start(pulses, 0)); await(entered)
        session.cancel(); await(done)
        assertSame(TransmissionSession.Result.Cancelled, result)
    }

    @Test fun failedCleanupDuringCancellationIsReportedAsError() {
        val done = CountDownLatch(1)
        val cleanup = SecurityException("LED OFF failed")
        var result: TransmissionSession.Result? = null
        val session = TransmissionSession({ _, _ -> throw InterruptedException().apply { addSuppressed(cleanup) } },
            { it() }, { result = it; done.countDown() })
        assertTrue(session.start(pulses, 0)); await(done)
        assertSame(cleanup, (result as TransmissionSession.Result.Failed).error)
    }

    @Test fun queuedCompletionDoesNotCallDestroyedUi() {
        val posts = LinkedBlockingQueue<() -> Unit>()
        var called = false
        val session = TransmissionSession({ _, _ -> }, { posts.add(it) }, { called = true })
        assertTrue(session.start(pulses, 0))
        val completion = posts.poll(3, TimeUnit.SECONDS)
        assertNotNull(completion)
        session.detach()
        completion!!()
        assertFalse(called)
    }

    @Test fun failedThreadCreationDoesNotLeaveHardwareGateLocked() {
        val bad = TransmissionSession({ _, _ -> }, { it() }, { }, { throw IllegalStateException("Thread failed") })
        try { bad.start(pulses, 0); fail("Expected failure") } catch (_: IllegalStateException) { }
        val done = CountDownLatch(1)
        val next = TransmissionSession({ _, _ -> }, { it() }, { done.countDown() })
        assertTrue(next.start(pulses, 0)); await(done)
    }
}
