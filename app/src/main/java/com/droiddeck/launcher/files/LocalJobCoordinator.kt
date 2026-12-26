package com.droiddeck.launcher.files

import java.util.UUID
import java.util.concurrent.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A service owns execution. Screens only observe and may detach without cancelling. */
internal class LocalJobCoordinator<K : Any, R : Any>(private val sharedAi: Boolean = false, private val retainPrevious: Boolean = true, private val stop: (Thread) -> Unit) {
    data class State<R>(val id: String?, val message: String, val result: R?, val stopping: Boolean = false, val log: WorkLog? = null)
    private val entries = MutableStateFlow<Map<K, State<R>>>(emptyMap())
    val states = entries.asStateFlow()
    private var current: Task? = null

    inner class Task(val key: K, val work: (Task) -> R) {
        val id = UUID.randomUUID().toString()
        @Volatile var cancellation: String? = null
            internal set
        var worker: Thread? = null
            internal set

        fun checkActive() {
            if (cancellation != null) throw CancellationException()
        }

        internal var log = WorkLog(id).record(WorkStage.QUEUED)
            private set

        fun event(stage: WorkStage, count: Long? = null) = synchronized(this@LocalJobCoordinator) {
            if (current === this && cancellation == null) {
                log = log.record(stage,count)
                publish(key, entries.value.getValue(key).copy(log = log))
            }
        }

        fun progress(message: String) = synchronized(this@LocalJobCoordinator) {
            checkActive()
            if (current === this) publish(key, State(id, message, entries.value[key]?.result, log = log))
        }
    }

    private fun publish(key: K, state: State<R>) {
        val updated = (entries.value - key) + (key to state)
        entries.value = if (updated.size > 8) updated - updated.keys.first() else updated
    }

    @Synchronized fun reserve(key: K, visible: Boolean, allowed: Boolean, message: String, work: (Task) -> R): Task? =
        reserveWithInitial(key,visible,allowed,message,null,work)

    @Synchronized fun reserveWithInitial(key: K, visible: Boolean, allowed: Boolean, message: String,
                                         initial: R?, work: (Task) -> R): Task? {
        if (!visible || !allowed || current != null) return null
        return Task(key, work).also {
            if (sharedAi && !LocalAiSlot.reserve(it.id)) return null
            current = it
            publish(key, State(it.id, message, if (retainPrevious) entries.value[key]?.result else initial, log = it.log))
        }
    }

    @Synchronized fun pending(id: String?) = current?.takeIf { it.id == id && it.worker == null }

    @Synchronized fun attach(task: Task, thread: Thread): Boolean {
        if (pending(task.id) !== task) return false
        if (sharedAi) LocalAiSlot.attach(task.id, thread)
        task.worker = thread
        return true
    }

    fun cancel(id: String?, reason: String) {
        val thread = synchronized(this) {
            val task = current?.takeIf { it.id == id && it.cancellation == null } ?: return
            task.cancellation = reason
            publish(task.key, State(task.id, reason, entries.value[task.key]?.result, true, task.log.record(WorkStage.STOPPING)))
            task.worker
        }
        if (thread != null) stop(thread)
    }

    @Synchronized fun finish(task: Task, result: R?, message: String, outcome: WorkStage = if (result == null) WorkStage.FAILED else WorkStage.DONE) {
        if (current !== task) return
        if (sharedAi) LocalAiSlot.release(task.id)
        current = null
        val accepted = result?.takeIf { task.cancellation == null }
        val stage = when {
            task.cancellation != null || outcome == WorkStage.CANCELLED -> WorkStage.CANCELLED
            accepted == null -> WorkStage.FAILED
            else -> outcome
        }
        val history = entries.value.getValue(task.key).log?.record(stage)
        publish(task.key, State(null, task.cancellation ?: message, accepted ?: entries.value[task.key]?.result, log = history))
    }

    @Synchronized fun forget(key: K) {
        if (current?.key != key) entries.value = entries.value - key
    }
}

// Hold the slot for the whole scan/batch, including gaps between individual model calls.
// Interactive inference can take it only when neither foreground job is reserved.
internal object LocalAiSlot {
    private var reservation: String? = null
    private var owner: Thread? = null

    @Synchronized fun reserve(id: String): Boolean {
        if (reservation != null || owner != null) return false
        reservation = id
        return true
    }
    @Synchronized fun attach(id: String, thread: Thread) {
        check(reservation == id && owner == null)
        owner = thread
    }
    @Synchronized fun release(id: String) {
        if (reservation == id) {
            owner = null
            reservation = null
        }
    }
    @Synchronized fun background(thread: Thread) = reservation != null && owner === thread
    fun <T> inference(busy: () -> Nothing, block: () -> T): T {
        val thread = Thread.currentThread()
        val interactive = synchronized(this) {
            when {
                background(thread) -> false
                reservation != null || owner != null -> busy()
                else -> { owner = thread; true }
            }
        }
        try { return block() }
        finally { if (interactive) synchronized(this) { owner = null } }
    }
}
