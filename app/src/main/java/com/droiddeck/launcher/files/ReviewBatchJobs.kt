package com.droiddeck.launcher.files

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

internal data class ReviewBatchTarget(val root: File,val path: String)
internal typealias ReviewBatchTask = LocalJobCoordinator<ReviewBatchTarget,ReviewBatchRunner.Result>.Task

/** Foreground-owned continuation of the reviewed file, never an automatic game edit. */
internal object ReviewBatchJobs {
    val jobs = LocalJobCoordinator<ReviewBatchTarget,ReviewBatchRunner.Result>(sharedAi = true,retainPrevious = false) {
        AiGameGate.cancelWorker(it)
        AiWorkerClient.cancelOwnedBy(it)
    }
    private val stops = ConcurrentHashMap<String,AtomicBoolean>()
    const val CANCELLED = "한패 초안 중단 · 저장된 초안은 유지돼요. 다시 열어 이어가세요."
    const val START_FAILED = "화면을 연 상태에서 AI 초안 만들기를 다시 시작하세요."
    private const val FAILED = "한패 초안 작업 실패 · 원문과 저장 공간을 확인하세요. 저장된 초안은 유지돼요."
    private fun prefs(app: Context) = app.getSharedPreferences("review-batch-v1",Context.MODE_PRIVATE)
    private fun marker(key: ReviewBatchTarget) = KoreanProperties.digest(key.root.absolutePath + "\u0000" + key.path)
    private fun mark(app: Context,key: ReviewBatchTarget,status: String?) {
        runCatching { prefs(app).edit().putString(marker(key),status).apply() }
    }

    fun previous(app: Context,key: ReviewBatchTarget) = when (prefs(app).getString(marker(key),null)) {
        "running" -> "이전 초안 작업의 완료를 확인하지 못했어요. 저장된 초안을 확인한 뒤 이어가세요."
        "review" -> "이전 초안 작업의 저장본을 불러왔어요. 필요한 항목을 검토하세요."
        "stopped" -> CANCELLED
        else -> ""
    }

    fun dismiss(app: Context,key: ReviewBatchTarget) = synchronized(jobs) {
        if (jobs.states.value[key]?.id == null) {
            jobs.forget(key)
            mark(app,key,null)
        }
    }

    fun requestStop(id: String?) { id?.let { stops[it]?.set(true) } }

    fun start(context: Context,key: ReviewBatchTarget,visible: Boolean,expected: String,
              initial: KoreanProperties.Project,start: Int,modelReady: Boolean,
              local: (String) -> String,observed: ((String,(WorkStage,Long?) -> Unit) -> String)?,
              launch: (Context,ReviewBatchTask) -> Unit = ::foreground): String? {
        val app = context.applicationContext
        val epoch = AiGameGate.epoch()
        val idle = !SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE,SessionPhase.FAILED)
        val stop = AtomicBoolean(false)
        val task = jobs.reserve(key,visible,idle,"번역할 내용을 확인하고 있어요.") { worker ->
            worker.event(WorkStage.SCAN)
            ReviewBatchRunner.run(app,key.root,key.path,expected,initial,start,epoch,modelReady,
                checkActive = worker::checkActive,stopAfterRow = stop::get,progress = worker::progress) { part ->
                worker.checkActive()
                if (observed == null) local(part) else {
                    worker.event(WorkStage.PREPARE)
                    val observer = HanpaInferenceObserver(worker::event)
                    try { observed(part,observer::report) }
                    finally { observer.close(); worker.event(WorkStage.ENDED) }
                }
            }
        } ?: return if (!visible || !idle) START_FAILED else "다른 AI 작업이 진행 중이에요. 완료 후 다시 시도하세요."
        stops[task.id] = stop
        mark(app,key,"running")
        try { launch(app,task) }
        catch (_: Exception) { failStart(app,task) }
        return null
    }

    private fun foreground(app: Context,task: ReviewBatchTask) {
        app.startForegroundService(Intent(app,GraphicsAnalysisService::class.java).setAction(task.id))
        Handler(Looper.getMainLooper()).postDelayed({
            jobs.pending(task.id)?.let { failStart(app,it) }
        },15_000)
    }

    fun failStart(app: Context,task: ReviewBatchTask) = synchronized(jobs) {
        if (jobs.pending(task.id) !== task) return@synchronized
        stops.remove(task.id)
        mark(app,task.key,"stopped")
        jobs.finish(task,null,START_FAILED)
    }

    fun execute(app: Context,task: ReviewBatchTask,finished: () -> Unit) {
        val thread = Thread({
            var result: ReviewBatchRunner.Result? = null
            val message = try {
                val review = task.work(task)
                task.checkActive()
                result = review
                review.message
            } catch (_: CancellationException) { CANCELLED }
            catch (_: OutOfMemoryError) { HanpaJobs.MEMORY }
            catch (_: Exception) { FAILED }
            stops.remove(task.id)
            mark(app,task.key,if (result == null || task.cancellation != null) "stopped" else "review")
            jobs.finish(task,result,message,when {
                message == CANCELLED -> WorkStage.CANCELLED
                result == null -> WorkStage.FAILED
                else -> WorkStage.DONE
            })
            finished()
        },"hanpa-review-batch")
        if (jobs.attach(task,thread)) thread.start()
    }
}
