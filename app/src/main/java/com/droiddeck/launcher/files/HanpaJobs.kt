package com.droiddeck.launcher.files

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.droiddeck.launcher.session.AppEventLog
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import java.io.File
import java.util.concurrent.CancellationException

internal data class HanpaTarget(val root: File, val identity: String)
internal data class HanpaReview(
    val id: String,
    val scan: KoreanBuild.Scan,
    val alreadyKorean: Boolean,
    val needsModel: Boolean,
    val summaries: List<KoreanBuild.Summary>
)
internal typealias HanpaTask = LocalJobCoordinator<HanpaTarget, HanpaReview>.Task

/** Only private draft rows are written. The existing review dialog owns every game edit. */
internal object HanpaJobs {
    val jobs = LocalJobCoordinator<HanpaTarget, HanpaReview>(sharedAi = true, retainPrevious = false) {
        AiGameGate.cancelWorker(it)
        AiWorkerClient.cancelOwnedBy(it)
    }
    const val SCAN = "번역할 내용을 확인하고 있어요."
    const val CANCELLED = "한패 제작 중단 · 저장된 초안은 유지돼요. 한패 만들기로 다시 확인하세요."
    const val MEMORY = "여유 RAM 부족 · 저장된 초안은 유지돼요."
    const val TIMEOUT = "한패 제작 시간 초과 · 한패 만들기로 저장된 초안부터 이어가세요."
    private const val START_FAILED = "화면을 연 상태에서 한패 만들기를 다시 시작하세요."
    const val LIMIT = 30 * 60_000L
    private const val FAILED = "한패 제작 중단 · 원문과 저장 공간을 확인하세요. 저장된 초안은 유지돼요."

    fun stopReason(running: Boolean, lowMemory: Boolean, available: Long, threshold: Long, elapsed: Long) = when {
        running -> CANCELLED
        lowMemory || available <= threshold -> MEMORY
        elapsed >= LIMIT -> TIMEOUT
        else -> null
    }

    private fun prefs(app: Context) = app.getSharedPreferences("hanpa-work-v1",Context.MODE_PRIVATE)
    private fun marker(key: HanpaTarget) = KoreanProperties.digest(key.root.absolutePath + "\u0000" + key.identity)

    // No game path, text or model input goes into the service intent or status record.
    private fun mark(app: Context, key: HanpaTarget, status: String?) {
        runCatching { prefs(app).edit().putString(marker(key), status).apply() }
    }
    fun previous(app: Context, key: HanpaTarget): String = when (prefs(app).getString(marker(key), null)) {
        "running" -> "이전 한패 제작 완료를 확인하지 못했어요. 한패 만들기로 원문과 저장된 초안을 다시 확인하세요."
        "review" -> "이전 검사를 마쳤어요. 한패 만들기로 원문과 저장된 초안을 다시 확인하세요."
        "stopped" -> CANCELLED
        else -> ""
    }
    fun dismiss(app: Context, key: HanpaTarget) {
        if (jobs.states.value[key]?.id == null) {
            jobs.forget(key)
            mark(app,key,null)
        }
    }

    fun start(context: Context, key: HanpaTarget, visible: Boolean, translate: ((String) -> String)?,
              launch: (Context, HanpaTask) -> Unit = ::foreground): String? {
        val app = context.applicationContext
        val epoch = AiGameGate.epoch()
        val idle = !SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE,SessionPhase.FAILED)
        val task = jobs.reserve(key,visible,idle,SCAN) { task ->
            AiGameGate.work {
                fun check() { task.checkActive(); AiGameGate.check(epoch) }
                check()
                val root = key.root
                val backups = File(app.filesDir,"game-patch-backups")
                task.event(WorkStage.SCAN)
                val scan = KoreanBuild.scan(root,"",backups,::check)
                check()
                val tables = scan.tables
                val already = !scan.incomplete && scan.rejected == 0 && scan.koreanTextFound &&
                    scan.unityTables.isEmpty() && scan.gettextTables.isEmpty() && tables.none { it.applied } &&
                    (tables.isEmpty() || tables.all { it.covered } ||
                        (tables.size == 1 && scan.existing.size == 1 && tables.single().reference == null))
                val batch = if (already) emptyList() else KoreanBuild.automaticSources(scan)
                val missing = batch.isNotEmpty() && translate == null && batch.none { it.reference != null }
                // A model resource failure applies to the whole run, not just this row.
                val guarded = translate?.let { infer ->
                    { source: String ->
                        check()
                        try { infer(source) } catch (error: AppEventLog.ModelFailure) {
                            val reason = when (error.reason) {
                                AppEventLog.Hint.MEMORY, AppEventLog.Hint.WORKER_LOW_MEMORY -> MEMORY
                                AppEventLog.Hint.WORKER_TIMEOUT, AppEventLog.Hint.ENGINE_DEADLINE -> TIMEOUT
                                else -> throw error
                            }
                            jobs.cancel(task.id, "$reason [DD-PATCH-TRANSLATE-${error.reason.name}]")
                            throw CancellationException()
                        }
                    }
                }
                val completed = mutableListOf<KoreanBuild.Summary>()
                val total = batch.sumOf { it.count }
                if (!missing) for ((index, target) in batch.withIndex()) {
                    check()
                    require(GamePatchStore.findMatchingBackup(root,target.path,backups) == null)
                    val ready = completed.sumOf { it.ready }
                    val failures = completed.sumOf { it.failed }
                    completed += KoreanBuild.draftWithCounts(root,app.filesDir,scan,target,::check,{},guarded) { saved, failed ->
                        check()
                        task.event(WorkStage.DRAFT,(ready+saved).toLong())
                        task.progress("오프라인 초안 ${index+1}/${batch.size} · 검토 가능 ${ready+saved}/$total · 실패 ${failures+failed}")
                    }
                }
                check()
                HanpaReview(task.id,scan,already,missing,completed)
            }
        } ?: return if (!idle || !visible) START_FAILED else "다른 AI 작업이 진행 중이에요. 완료 후 다시 시도하세요."
        mark(app,key,"running")
        try { launch(app,task) }
        catch (_: Exception) { failStart(app,task) }
        return null
    }

    private fun foreground(app: Context, task: HanpaTask) {
        app.startForegroundService(Intent(app,GraphicsAnalysisService::class.java).setAction(task.id))
        Handler(Looper.getMainLooper()).postDelayed({
            if (jobs.pending(task.id) === task) failStart(app,task)
        },15_000)
    }

    fun failStart(app: Context, task: HanpaTask) {
        mark(app,task.key,"stopped")
        jobs.finish(task,null,START_FAILED)
    }

    fun execute(app: Context, task: HanpaTask, finished: () -> Unit) {
        val thread = Thread({
            var result: HanpaReview? = null
            val message = try {
                val review = task.work(task)
                task.checkActive()
                result = review
                val rows = review.summaries
                if (rows.isEmpty()) "" else
                    "검토 가능 ${rows.sumOf { it.ready }}/${rows.sumOf { it.total }} · 실패 ${rows.sumOf { it.failed }} · 게임 파일 변경 없음"
            } catch (_: CancellationException) { CANCELLED }
            catch (_: OutOfMemoryError) { MEMORY }
            catch (_: Exception) { FAILED }
            mark(app,task.key,if (result == null || task.cancellation != null) "stopped" else "review")
            jobs.finish(task,result,message, when {
                message == CANCELLED -> WorkStage.CANCELLED
                result == null -> WorkStage.FAILED
                else -> WorkStage.DONE
            })
            finished()
        },"hanpa-draft")
        if (jobs.attach(task,thread)) thread.start()
    }
}
