package com.droiddeck.launcher.files

import java.util.UUID
import java.util.concurrent.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A service owns execution. Screens only observe and may detach without cancelling. */
internal class LocalJobCoordinator<K : Any, R : Any>(private val stop: (Thread) -> Unit) {
    data class State<R>(val id: String?, val message: String, val result: R?, val stopping: Boolean = false)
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

        fun progress(message: String) = synchronized(this@LocalJobCoordinator) {
            checkActive()
            if (current === this) publish(key, State(id, message, entries.value[key]?.result))
        }
    }

    private fun publish(key: K, state: State<R>) {
        val updated = (entries.value - key) + (key to state)
        entries.value = if (updated.size > 8) updated - updated.keys.first() else updated
    }

    @Synchronized fun reserve(key: K, visible: Boolean, allowed: Boolean, message: String, work: (Task) -> R): Task? {
        if (!visible || !allowed || current != null) return null
        return Task(key, work).also {
            current = it
            publish(key, State(it.id, message, entries.value[key]?.result))
        }
    }

    @Synchronized fun pending(id: String?) = current?.takeIf { it.id == id && it.worker == null }

    @Synchronized fun attach(task: Task, thread: Thread): Boolean {
        if (pending(task.id) !== task) return false
        task.worker = thread
        return true
    }

    fun cancel(id: String?, reason: String) {
        val thread = synchronized(this) {
            val task = current?.takeIf { it.id == id && it.cancellation == null } ?: return
            task.cancellation = reason
            publish(task.key, State(task.id, reason, entries.value[task.key]?.result, true))
            task.worker
        }
        if (thread != null) stop(thread)
    }

    @Synchronized fun finish(task: Task, result: R?, message: String) {
        if (current !== task) return
        current = null
        val accepted = result?.takeIf { task.cancellation == null }
        publish(task.key, State(null, task.cancellation ?: message, accepted ?: entries.value[task.key]?.result))
    }

    @Synchronized fun forget(key: K) {
        if (current?.key != key) entries.value = entries.value - key
    }
}
