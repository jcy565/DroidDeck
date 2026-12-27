package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog.Hint
import com.droiddeck.launcher.session.AppEventLog.ModelFailure
import com.droiddeck.launcher.session.AppEventLog.modelCheck
import com.droiddeck.launcher.session.AppEventLog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import com.droiddeck.launcher.session.SessionState
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

// Verification can keep moving beyond the old wall-clock cutoff, but neither
// repeated/stale callbacks nor a stuck native call may revive an expired sample.
internal class VerificationDeadline(private val idleMs: Long, private val maxMs: Long,
                                    private val start: Long) {
    private var last = start
    private var phase = 1
    private var count = 0L

    @Synchronized fun expired(at: Long): Boolean =
        at - start >= maxMs || at - last >= idleMs

    @Synchronized fun observe(stage: WorkStage, measured: Long?, at: Long): Boolean {
        val step = when (stage) {
            WorkStage.INPUT -> 2
            WorkStage.CONTEXT -> 3
            WorkStage.PROMPT -> 4
            WorkStage.GENERATE -> 5
            else -> return false  // Retained model loading has no measured progress.
        }
        val value = measured ?: 0L
        if (expired(at) || at < last || step < phase || value < 0 ||
            (step in 2..3 && value != 0L) || (step == 4 && value > 4096) ||
            (step == 5 && value > 384) || (step == phase && value <= count)) return false
        phase = step
        count = value
        last = at
        return true
    }
}

// The worker is never shared with a later request. STOP targets this binding only.
internal class VerificationWatch(
    private val checkpoint: () -> Unit,
    private val stopWorker: () -> Unit,
    private val timeoutMs: Long = 210_000L
) : AutoCloseable {
    private val elapsed = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) }
    private val deadline = VerificationDeadline(timeoutMs, 630_000L, elapsed())
    private val done = CountDownLatch(1)
    fun observe(stage: WorkStage, count: Long?) { deadline.observe(stage, count, elapsed()) }

    @Volatile var timedOut = false
        private set
    private val watcher = Thread({
        while (!done.await(200, TimeUnit.MILLISECONDS)) {
            try { checkpoint() }
            catch (_: CancellationException) { stopWorker(); break }
            if (deadline.expired(elapsed())) {
                timedOut = true
                stopWorker()
                break
            }
        }
    }, "ai-verify-watch").apply { isDaemon = true; start() }

    override fun close() {
        done.countDown()
        try { watcher.join() } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
    }
}

internal object AiWorkerClient {
    data class Result(val output: ByteArray?, val peakRss: Long, val error: String?)

    private class Worker : ServiceConnection {
        val owner = Thread.currentThread()
        val ready = CountDownLatch(1)
        val dead = CountDownLatch(1)
        @Volatile var endpoint: IBinder? = null
        @Volatile var cancelled = false
        @Volatile var bindingFailed = false

        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            // A reconnect belongs to a different process. Never replace the binder being drained.
            if (endpoint != null || bindingFailed) return
            endpoint = service
            try { service.linkToDeath({ dead.countDown() }, 0) }
            catch (_: android.os.RemoteException) { dead.countDown() }
            ready.countDown()
            if (cancelled) stopAsync()
        }

        override fun onServiceDisconnected(name: ComponentName) { ready.countDown() }
        override fun onBindingDied(name: ComponentName) { bindingFailed = true; ready.countDown() }
        override fun onNullBinding(name: ComponentName) { bindingFailed = true; ready.countDown() }

        fun stopAsync() {
            cancelled = true
            val binder = endpoint ?: return
            Thread({
                val request = Parcel.obtain()
                try {
                    request.writeInterfaceToken(AiWorkerProtocol.DESCRIPTOR)
                    binder.transact(AiWorkerProtocol.STOP, request, null, IBinder.FLAG_ONEWAY)
                } catch (_: android.os.RemoteException) {
                    if (!binder.isBinderAlive) dead.countDown()
                } finally { request.recycle() }
            }, "ai-worker-stop").start()
        }

        fun stopped(timeoutMs: Long): Boolean {
            val binder = endpoint ?: return true
            if (!binder.isBinderAlive) return true
            return dead.await(timeoutMs.coerceAtLeast(0), TimeUnit.MILLISECONDS) && !binder.isBinderAlive
        }
    }

    @Volatile private var active: Worker? = null

    fun cancelInteractive() { active?.takeUnless { LocalAiSlot.background(it.owner) }?.stopAsync() }
    fun cancel() { active?.stopAsync() }
    fun cancelOwnedBy(thread: Thread) { active?.takeIf { it.owner === thread }?.stopAsync() }
    fun awaitStopped(timeoutMs: Long): Boolean = active?.stopped(timeoutMs) ?: true

    fun interface Request {
        fun generate(path: File, prompt: ByteArray, contextSize: Int, quantized: Boolean): Result
    }

    fun generate(context: Context, path: File, prompt: ByteArray, contextSize: Int, quantized: Boolean,
                 progress: ((WorkStage,Long?) -> Unit)? = null): Result =
        withWorker(context, null, progress) { it.generate(path, prompt, contextSize, quantized) }

    fun verify(context: Context, checkpoint: () -> Unit,
               progress: ((WorkStage,Long?) -> Unit)? = null, samples: (Request) -> Long): Long =
        recoverVerification(checkpoint, onRetry = {
            AppEventLog.record(context,
                AppEventLog.Work.MODEL,
                AppEventLog.Step.VERIFY,
                AppEventLog.Result.WAIT, it)
        }) { completed ->
            withWorker(context, checkpoint, progress) { request ->
                samples(Request { path, prompt, size, quantized ->
                    request.generate(path, prompt, size, quantized).also { completed() }
                })
            }
        }

    @Synchronized
    private fun <T> withWorker(context: Context, verificationCheck: (() -> Unit)?, progress: ((WorkStage,Long?) -> Unit)? = null, block: (Request) -> T): T =
        LocalAiSlot.inference({ throw ModelFailure(Hint.WORKER_START) }) {
            runWorker(context, verificationCheck, progress, block)
        }

    private fun <T> runWorker(context: Context, verificationCheck: (() -> Unit)?, progress: ((WorkStage,Long?) -> Unit)?, block: (Request) -> T): T {
        check(Looper.myLooper() != Looper.getMainLooper()) { "AI inference must run off the main thread" }
        if (active?.stopped(0) == false) throw ModelFailure(Hint.WORKER_STOP)
        val app = context.applicationContext
        val worker = Worker()
        synchronized(SessionState.startLock) {
            if (SessionState.running) throw CancellationException("게임 실행 중 AI 중지")
            active = worker
            try { AiGameGate.check() } catch (e: CancellationException) { active = null; throw e }
        }
        var bound = false
        try {
            bound = modelCheck(Hint.WORKER_START) { app.bindService(Intent(app, AiInferenceService::class.java), worker, Context.BIND_AUTO_CREATE) }
            if (!bound) throw ModelFailure(Hint.WORKER_START)
            if (!worker.ready.await(15, TimeUnit.SECONDS)) throw ModelFailure(Hint.WORKER_TIMEOUT)
            if (worker.cancelled || SessionState.running) throw CancellationException("게임 실행으로 AI 중지")
            if (worker.bindingFailed) throw ModelFailure(Hint.WORKER_BINDING)
            val binder = worker.endpoint ?: throw ModelFailure(Hint.WORKER_LOST)
            val process = app.packageName + AiInferenceService.PROCESS_SUFFIX
            val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            val pid = if (android.os.Build.VERSION.SDK_INT >= 30) runCatching {
                manager?.runningAppProcesses?.singleOrNull { it.processName == process && it.uid == android.os.Process.myUid() }?.pid
            }.getOrNull() else null
            val thread = Thread.currentThread()
            return block(Request { path, prompt, contextSize, quantized ->
                check(Thread.currentThread() === thread && active === worker)
                if (worker.cancelled || SessionState.running) throw CancellationException("게임 실행으로 AI 중지")
                if (worker.bindingFailed) throw ModelFailure(Hint.WORKER_BINDING)
                if (!binder.isBinderAlive) throw ModelFailure(Hint.WORKER_DIED)
                val started = System.currentTimeMillis()
                try {
                    send(worker, binder, path, prompt, contextSize, quantized, verificationCheck, progress)
                } catch (failure: ModelFailure) {
                    if (failure.reason != Hint.WORKER_DIED || pid == null || android.os.Build.VERSION.SDK_INT < 30)
                        throw failure
                    val reason = runCatching {
                        manager?.getHistoricalProcessExitReasons(app.packageName, pid, 1)?.singleOrNull()?.takeIf {
                            it.pid == pid && it.processName == process && it.timestamp >= started
                        }?.reason
                    }.getOrNull()
                    throw ModelFailure(workerExitHint(reason))
                }
            })
        } catch (e: Exception) {
            if (e is ModelFailure && e.reason == Hint.VERIFY_TIMEOUT) throw e
            if (worker.cancelled || SessionState.running) throw CancellationException("게임 실행으로 AI 중지")
            if (e is android.os.DeadObjectException) throw ModelFailure(Hint.WORKER_DIED)
            throw e
        } finally {
            worker.stopAsync()
            try { if (bound) app.unbindService(worker) }
            finally {
                if (worker.stopped(5_000)) active = null
                else throw ModelFailure(Hint.WORKER_STOP)
            }
        }
    }

    private fun send(worker: Worker, binder: IBinder, path: File, prompt: ByteArray, contextSize: Int,
                     quantized: Boolean, verificationCheck: (() -> Unit)?, progress: ((WorkStage,Long?) -> Unit)?): Result {
        var watch: VerificationWatch? = null
        try {
            val request = Parcel.obtain()
            val response = Parcel.obtain()
            try {
                request.writeInterfaceToken(AiWorkerProtocol.DESCRIPTOR)
                request.writeString(path.absolutePath)
                request.writeByteArray(prompt)
                request.writeInt(contextSize)
                request.writeInt(if (quantized) 1 else 0)
                request.writeInt(if (verificationCheck != null) 1 else 0)
                val sampleWatch = verificationCheck?.let {
                    it()
                    VerificationWatch(it, worker::stopAsync)
                }
                watch = sampleWatch
                if (sampleWatch != null || progress != null) {
                    request.writeStrongBinder(InferenceProgress { stage, count ->
                        sampleWatch?.observe(stage, count)
                        progress?.invoke(stage, count)
                    })
                }
                if (!binder.transact(AiWorkerProtocol.GENERATE, request, response, 0)) throw ModelFailure(Hint.WORKER_PROTOCOL)
                watch?.close()
                if (watch?.timedOut == true) throw ModelFailure(Hint.VERIFY_TIMEOUT)
                response.readException()
                val peak = response.readLong()
                val error = response.readString()
                val output = response.createByteArray()
                if (worker.cancelled || SessionState.running) throw CancellationException("게임 실행으로 AI 중지")
                return Result(output, peak, error)
            } finally { request.recycle(); response.recycle() }
        } catch (e: Exception) {
            if (watch?.timedOut == true && !SessionState.running) throw ModelFailure(Hint.VERIFY_TIMEOUT)
            if (worker.cancelled || SessionState.running) throw CancellationException("게임 실행으로 AI 중지")
            if (e is android.os.DeadObjectException) throw ModelFailure(Hint.WORKER_DIED)
            throw e
        } finally {
            watch?.close()
        }
    }
}
