package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.SessionState
import java.net.HttpURLConnection
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

internal object AiGameGate {
    private class Work {
        val worker = Thread.currentThread()
        val done = CountDownLatch(1)
        @Volatile var cancelled = false
        val connections = mutableSetOf<HttpURLConnection>()
    }
    private val lock = Any()
    private val active = mutableSetOf<Work>()
    private val current = ThreadLocal<Work>()
    @Volatile private var generation = 0L

    fun epoch(): Long = generation

    fun check(epoch: Long = generation) {
        if (SessionState.running || epoch != generation || current.get()?.cancelled == true)
            throw CancellationException("게임 실행으로 AI 작업 중단")
    }

    fun <T> work(block: () -> T): T {
        if (current.get() != null) {
            check()
            return block().also { check() }
        }
        val ticket = synchronized(SessionState.startLock) {
            check()
            Work().also { synchronized(lock) { active.add(it) } }
        }
        current.set(ticket)
        try {
            check()
            return block().also { check() }
        } catch (e: Exception) {
            check()
            throw e
        } finally {
            current.remove()
            synchronized(lock) { active.remove(ticket); ticket.done.countDown() }
        }
    }

    fun track(connection: HttpURLConnection): HttpURLConnection {
        val ticket = current.get() ?: return connection
        synchronized(lock) {
            check()
            ticket.connections.add(connection)
        }
        return connection
    }

    fun release(connection: HttpURLConnection) {
        synchronized(lock) { current.get()?.connections?.remove(connection) }
    }

    // Cancel only this service worker, never concurrent model work.
    fun cancelWorker(worker: Thread) {
        val connections = synchronized(lock) {
            val work = active.singleOrNull { it.worker === worker } ?: return
            work.cancelled = true
            work.connections.toList()
        }
        Thread({ connections.forEach { runCatching { it.disconnect() } } }, "update-disconnect").start()
    }

    // Called while holding SessionState.startLock; disconnect off the main thread.
    fun cancelForGame() {
        val connections = synchronized(lock) {
            generation++
            active.forEach { it.cancelled = true }
            active.flatMap { it.connections }.distinct()
        }
        for (connection in connections) {
            Thread({ runCatching { connection.disconnect() } }, "ai-network-cancel").start()
        }
    }

    fun awaitIdle(timeoutMs: Long): Boolean {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        val tickets = synchronized(lock) { active.toList() }
        return tickets.all {
            it.done.await((deadline - System.nanoTime()).coerceAtLeast(0), TimeUnit.NANOSECONDS)
        }
    }
}
