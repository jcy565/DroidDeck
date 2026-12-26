package com.droiddeck.launcher.files

import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LocalJobCoordinatorTest {
    @Test fun detachedObserverReturnsToSameReviewAndNoSecondWorker() {
        val jobs = LocalJobCoordinator<String, String> { error("unexpected cancellation") }
        val calls = AtomicInteger()
        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val task = requireNotNull(jobs.reserve("game",true,true,"scan") {
            calls.incrementAndGet()
            it.progress("recommend")
            entered.countDown()
            check(finish.await(5,TimeUnit.SECONDS))
            "review only"
        })
        val worker = Thread { jobs.finish(task, task.work(task), "ready") }
        assertTrue(jobs.attach(task,worker))
        assertFalse(jobs.attach(task,Thread()))
        worker.start()
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            assertEquals("recommend",runBlocking { jobs.states.first() }["game"]?.message)
            assertNull(jobs.reserve("game",true,true,"scan") { "duplicate" })
            assertNull(jobs.reserve("other",true,true,"scan") { "concurrent" })
            assertNull(jobs.pending(task.id))
        } finally { finish.countDown(); worker.join(5000) }
        val reopened = runBlocking { jobs.states.first() }
        assertEquals("review only",reopened["game"]?.result)
        assertNull(reopened["other"])
        assertEquals(1,calls.get())
        jobs.forget("game")
        assertTrue(jobs.states.value.isEmpty())
    }

    @Test fun refusedStartsDoNotReserveAndPendingCancellationCannotPublishSuccess() {
        val jobs = LocalJobCoordinator<String, String> { error("no worker attached") }
        assertNull(jobs.reserve("a",false,true,"scan") { "hidden" })
        assertNull(jobs.reserve("a",true,false,"scan") { "game running" })
        assertTrue(jobs.states.value.isEmpty())
        val task = requireNotNull(jobs.reserve("a",true,true,"scan") { "late" })
        jobs.cancel(task.id,"stopped")
        assertThrows(CancellationException::class.java) { task.checkActive() }
        jobs.finish(task, "late", "ready")
        assertNull(jobs.states.value["a"]?.result)
        assertEquals("stopped",jobs.states.value["a"]?.message)
    }

    @Test fun onlyMatchingNotificationCanStopTheWorkerAndReservationLastsThroughCleanup() {
        val stopped = mutableListOf<Thread>()
        val jobs = LocalJobCoordinator<String, String> { stopped.add(it) }
        val old = requireNotNull(jobs.reserve("a",true,true,"scan") { "prior" })
        jobs.finish(old,"prior","ready")
        val task = requireNotNull(jobs.reserve("b",true,true,"scan") { "late" })
        val owner = Thread()
        assertTrue(jobs.attach(task,owner))
        jobs.cancel(old.id,"stale")
        assertTrue(stopped.isEmpty())
        jobs.cancel(task.id,"low memory")
        jobs.cancel(task.id,"repeat")
        assertEquals(listOf(owner),stopped)
        assertThrows(CancellationException::class.java) { task.progress("late") }
        assertNull(jobs.reserve("a",true,true,"scan") { "duplicate" })
        jobs.finish(task,"late","ready")
        assertEquals("prior",jobs.states.value["a"]?.result)
        assertEquals("low memory",jobs.states.value["b"]?.message)
        assertNull(jobs.states.value["b"]?.result)
        assertNotNull(jobs.reserve("a",true,true,"scan") { "retry" })
    }
}
