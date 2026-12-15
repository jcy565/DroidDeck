package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.SessionState
import kotlinx.coroutines.CancellationException
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class AiGameGateTest {
    @Before fun reset() { SessionState.running = false }
    @After fun cleanup() { SessionState.running = false }

    @Test fun gameRunningRejectsNewAiWork() {
        SessionState.running = true
        assertThrows(CancellationException::class.java) {
            AiGameGate.work { fail("AI must not start during a game") }
        }
    }

    @Test fun interruptedEpochRemainsInvalidAfterGameEnds() {
        val epoch = AiGameGate.epoch()
        synchronized(SessionState.startLock) {
            SessionState.running = true
            AiGameGate.cancelForGame()
        }
        SessionState.running = false
        assertThrows(CancellationException::class.java) { AiGameGate.check(epoch) }
        assertEquals("new request", AiGameGate.work { "new request" })
    }

    @Test fun gameStartCancelsActiveNestedWork() {
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>()
        val worker = Thread {
            try {
                AiGameGate.work {
                    started.countDown()
                    check(finish.await(5, TimeUnit.SECONDS))
                    AiGameGate.work { fail("Cancelled nested work must not execute") }
                }
            } catch (e: Throwable) { failure.set(e) }
        }
        worker.start()
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
            synchronized(SessionState.startLock) {
                SessionState.running = true
                AiGameGate.cancelForGame()
            }
            assertFalse(AiGameGate.awaitIdle(1))
            SessionState.running = false
            finish.countDown()
            assertTrue(AiGameGate.awaitIdle(5000))
            worker.join(5000)
            assertTrue(failure.get() is CancellationException)
        } finally {
            finish.countDown()
            worker.join(5000)
        }
    }
}
