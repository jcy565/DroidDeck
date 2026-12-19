package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog.Hint
import com.droiddeck.launcher.session.AppEventLog.ModelFailure
import com.droiddeck.launcher.session.AppEventLog.modelCheck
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

internal object AiWorkerClient {
    data class Result(val output: ByteArray?, val peakRss: Long, val error: String?)

    private class Worker : ServiceConnection {
        val ready = CountDownLatch(1)
        val dead = CountDownLatch(1)
        @Volatile var endpoint: IBinder? = null
        @Volatile var cancelled = false

        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            endpoint = service
            try { service.linkToDeath({ dead.countDown() }, 0) }
            catch (_: android.os.RemoteException) { dead.countDown() }
            ready.countDown()
            if (cancelled) stopAsync()
        }

        override fun onServiceDisconnected(name: ComponentName) { ready.countDown() }
        override fun onBindingDied(name: ComponentName) { ready.countDown() }
        override fun onNullBinding(name: ComponentName) { ready.countDown() }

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

    fun cancel() { active?.stopAsync() }
    fun awaitStopped(timeoutMs: Long): Boolean = active?.stopped(timeoutMs) ?: true

    @Synchronized
    fun generate(context: Context, path: File, prompt: ByteArray, contextSize: Int, quantized: Boolean): Result {
        check(Looper.myLooper() != Looper.getMainLooper()) { "AI inference must run off the main thread" }
        if (active?.stopped(0) == false) throw ModelFailure(Hint.WORKER_STOP)
        val app = context.applicationContext
        val worker = Worker()
        synchronized(SessionState.startLock) {
            if (SessionState.running) throw CancellationException("게임 실행 중 AI 중지")
            active = worker
        }
        var bound = false
        try {
            bound = modelCheck(Hint.WORKER_START) { app.bindService(Intent(app, AiInferenceService::class.java), worker, Context.BIND_AUTO_CREATE) }
            if (!bound) throw ModelFailure(Hint.WORKER_START)
            if (!worker.ready.await(15, TimeUnit.SECONDS)) throw ModelFailure(Hint.WORKER_TIMEOUT)
            if (worker.cancelled || SessionState.running) throw CancellationException("게임 실행으로 AI 중지")
            val binder = worker.endpoint ?: throw ModelFailure(Hint.WORKER_LOST)
            val request = Parcel.obtain()
            val response = Parcel.obtain()
            try {
                request.writeInterfaceToken(AiWorkerProtocol.DESCRIPTOR)
                request.writeString(path.absolutePath)
                request.writeByteArray(prompt)
                request.writeInt(contextSize)
                request.writeInt(if (quantized) 1 else 0)
                if (!binder.transact(AiWorkerProtocol.GENERATE, request, response, 0)) throw ModelFailure(Hint.WORKER_LOST)
                response.readException()
                val peak = response.readLong()
                val error = response.readString()
                val output = response.createByteArray()
                if (worker.cancelled || SessionState.running) throw CancellationException("게임 실행으로 AI 중지")
                return Result(output, peak, error)
            } finally { request.recycle(); response.recycle() }
        } catch (e: Exception) {
            if (worker.cancelled || SessionState.running) throw CancellationException("게임 실행으로 AI 중지")
            if (e is android.os.DeadObjectException) throw ModelFailure(Hint.WORKER_LOST)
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
}
