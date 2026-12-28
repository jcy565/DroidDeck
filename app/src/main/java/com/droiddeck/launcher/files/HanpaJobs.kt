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
internal sealed class HanpaRequest {
    object Automatic : HanpaRequest()
    object ReviewOnly : HanpaRequest()
    class Selected(val previous: HanpaReview, val table: KoreanBuild.Table) : HanpaRequest()
    class Question(val text: String) : HanpaRequest()
}

internal enum class HanpaMode { AUTOMATIC, REVIEW, SELECTED, QUESTION, STALE }

internal data class HanpaReview(
    val id: String,
    val scan: KoreanBuild.Scan,
    val alreadyKorean: Boolean,
    val needsModel: Boolean,
    val summaries: List<KoreanBuild.Summary>,
    val mode: HanpaMode
) {
    // Main-thread presentation state only. No prompt or approval is persisted.
    var reported = false
    var reviewing: String? = null
    var remaining = emptyList<String>()
    var opened = emptySet<String>()
}
internal typealias HanpaTask = LocalJobCoordinator<HanpaTarget, HanpaReview>.Task

/** A single translation invocation. Native monitor provides only phase and count. */
internal class HanpaInferenceObserver(private val event: (WorkStage,Long?) -> Unit) : AutoCloseable {
    private var active = true
    private var phase = 0
    private var count = -1L

    @Synchronized fun report(stage: WorkStage, measured: Long?) {
        val step = when (stage) {
            // Local hash progress precedes native load. It is not an output token count.
            WorkStage.INTEGRITY -> 0
            WorkStage.LOAD -> 1
            WorkStage.INPUT -> 2
            WorkStage.CONTEXT -> 3
            WorkStage.PROMPT -> 4
            WorkStage.GENERATE -> 5
            else -> return
        }
        val value = measured ?: 0L
        if (!active || step < phase || value < 0 ||
            (step == 0 && (measured == null || value > 100)) ||
            (step == 1 && value > 100) || (step in 2..3 && value != 0L) ||
            (step == 4 && value > 4096) || (step == 5 && value > 384) ||
            (step == phase && value <= count)) return
        phase = step
        count = value
        event(stage, measured)
    }

    @Synchronized override fun close() { active = false }
}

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
        "manual" -> "이전 작업 완료를 확인하지 못했어요. AI 설정의 기존 한패 검토 · 가져오기에서 원문을 다시 선택하세요."
        "manual-review" -> "AI 설정의 기존 한패 검토 · 가져오기에서 원문과 저장된 초안을 다시 확인하세요."
        "running" -> "이전 한패 제작 완료를 확인하지 못했어요. 한패 만들기로 원문과 저장된 초안을 다시 확인하세요."
        "review" -> "이전 검사를 마쳤어요. 한패 만들기로 원문과 저장된 초안을 다시 확인하세요."
        "stopped" -> CANCELLED
        else -> ""
    }
    fun dismiss(app: Context, key: HanpaTarget, expected: HanpaReview? = null) = synchronized(jobs) {
        val state = jobs.states.value[key]
        if (state?.id == null && (expected == null || state?.result === expected)) {
            jobs.forget(key)
            mark(app,key,null)
        }
    }

    fun start(context: Context, key: HanpaTarget, visible: Boolean, translate: ((String) -> String)?,
              request: HanpaRequest = HanpaRequest.Automatic,
              observedTranslate: ((String, (WorkStage,Long?) -> Unit) -> String)? = null,
              launch: (Context, HanpaTask) -> Unit = ::foreground): String? {
        val app = context.applicationContext
        val epoch = AiGameGate.epoch()
        val idle = !SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE,SessionPhase.FAILED)
        val work: (HanpaTask) -> HanpaReview = { task ->
            AiGameGate.work {
                fun check() { task.checkActive(); AiGameGate.check(epoch) }
                check()
                val root = key.root
                val backups = File(app.filesDir,"game-patch-backups")
                task.event(WorkStage.SCAN)
                val question = when (request) {
                    is HanpaRequest.Question -> request.text
                    is HanpaRequest.Selected -> if (request.previous.scan.namedOnly) request.table.path else ""
                    else -> ""
                }
                val scan = KoreanBuild.scan(root,question,backups,::check)
                check()
                val tables = scan.tables
                fun review(mode: HanpaMode) = HanpaReview(task.id,scan,false,false,emptyList(),mode)
                if (request === HanpaRequest.ReviewOnly) return@work review(HanpaMode.REVIEW)
                val already = request === HanpaRequest.Automatic && !scan.incomplete && scan.rejected == 0 && scan.koreanTextFound &&
                    scan.unityTables.isEmpty() && scan.gettextTables.isEmpty() && tables.none { it.applied } &&
                    (tables.isEmpty() || tables.all { it.covered })
                val mode = when (request) {
                    is HanpaRequest.Selected -> HanpaMode.SELECTED
                    is HanpaRequest.Question -> HanpaMode.QUESTION
                    else -> HanpaMode.AUTOMATIC
                }
                val batch = when (request) {
                    is HanpaRequest.Selected -> {
                        val selected = request.table
                        val before = request.previous.scan
                        if (selected !in tables || before.installation != scan.installation ||
                            listOfNotNull(selected.path,selected.reference).any {
                                before.fingerprints[it] == null || before.fingerprints[it] != scan.fingerprints[it]
                            }) return@work review(HanpaMode.STALE)
                        listOf(selected)
                    }
                    is HanpaRequest.Question -> {
                        if (tables.isEmpty() || tables.any { it.applied } || scan.existing.isNotEmpty() ||
                            scan.requiresSelection) return@work review(mode)
                        val picked = tables.singleOrNull() ?: if (translate == null) null else {
                            task.event(WorkStage.SELECT_SOURCE)
                            task.progress(WorkStage.SELECT_SOURCE.label)
                            try {
                                KoreanBuild.select(scan) { inventory ->
                                    check()
                                    OfflineAi.analyze(app,question + "\n원문 파일의 propose_translation 도구 호출 JSON 하나만 출력해.",
                                        inventory,chat = true,progress = task::event)
                                }
                            } catch (e: CancellationException) { throw e }
                            catch (e: AppEventLog.ModelFailure) {
                                check()
                                stopOnPressure(app,task,e,AppEventLog.Step.LOOKUP)
                                null
                            } catch (e: OutOfMemoryError) {
                                check()
                                stopOnPressure(app,task,AppEventLog.ModelFailure(AppEventLog.Hint.MEMORY),AppEventLog.Step.LOOKUP)
                                throw e
                            } catch (_: Exception) { null }
                        }
                        check()
                        listOfNotNull(picked)
                    }
                    else -> if (already) emptyList() else KoreanBuild.automaticSources(scan)
                }
                // Revalidate durable rows and local references before deciding a model is
                // needed; a missing model must not hide an already saved draft.
                // A model resource failure applies to the whole run, not just this row.
                val guarded = translate?.let { infer ->
                    { source: String ->
                        check()
                        try {
                            if (observedTranslate == null) infer(source) else {
                                // Each actual model call owns its own callback. Keep the saved-row
                                // counter separate and never let an old callback overwrite another row.
                                val observer = HanpaInferenceObserver(task::event)
                                try { observedTranslate(source, observer::report) }
                                finally { observer.close() }
                            }
                        } catch (error: AppEventLog.ModelFailure) {
                            check()
                            stopOnPressure(app,task,error)
                            throw error
                        } catch (error: OutOfMemoryError) {
                            check()
                            stopOnPressure(app,task,AppEventLog.ModelFailure(AppEventLog.Hint.MEMORY))
                            throw error
                        }
                    }
                }
                val completed = mutableListOf<KoreanBuild.Summary>()
                val total = batch.sumOf { it.count }
                for ((index, target) in batch.withIndex()) {
                    check()
                    require(GamePatchStore.findMatchingBackup(root,target.path,backups) == null)
                    // Without a model, automatic recovery can inspect a previously saved
                    // project or exact reference, but must not seed a new glossary-only draft.
                    if (mode == HanpaMode.AUTOMATIC && translate == null && target.reference == null &&
                        !KoreanBuild.projectFile(app.filesDir,root,target.path).isFile) continue
                    val ready = completed.sumOf { it.ready }
                    val failures = completed.sumOf { it.failed }
                    completed += KoreanBuild.draftWithCounts(root,app.filesDir,scan,target,::check,{},guarded) { saved, failed ->
                        check()
                        task.event(WorkStage.DRAFT,(ready+saved).toLong())
                        task.progress("오프라인 초안 ${index+1}/${batch.size} · 검토 가능 ${ready+saved}/$total · 실패 ${failures+failed}")
                    }
                }
                check()
                if (mode != HanpaMode.AUTOMATIC) for (summary in completed) {
                    KoreanBuild.reviewedText(root,scan,summary.path)
                    check()
                }
                val missing = mode == HanpaMode.AUTOMATIC && translate == null &&
                    (completed.size < batch.size || completed.any { it.ready < it.total })
                HanpaReview(task.id,scan,already,missing,completed,mode)
            }
        }
        val task = synchronized(jobs) {
            // Bind an explicit choice to the published review for this exact installation and identity.
            if (request is HanpaRequest.Selected && (jobs.states.value[key]?.result !== request.previous ||
                request.table !in request.previous.scan.tables || request.table.applied || request.table.covered))
                return STALE
            jobs.reserve(key,visible,idle,SCAN,work)
        } ?: return if (!idle || !visible) START_FAILED else "다른 AI 작업이 진행 중이에요. 완료 후 다시 시도하세요."
        mark(app,key,if (request === HanpaRequest.Automatic) "running" else "manual")
        try { launch(app,task) }
        catch (_: Exception) { failStart(app,task) }
        return null
    }

    const val STALE = KoreanBuild.STALE

    private fun stopOnPressure(app: Context, task: HanpaTask, error: AppEventLog.ModelFailure,
                               step: AppEventLog.Step = AppEventLog.Step.TRANSLATE) {
        val reason = when (error.reason) {
            AppEventLog.Hint.MEMORY, AppEventLog.Hint.WORKER_LOW_MEMORY -> MEMORY
            AppEventLog.Hint.WORKER_TIMEOUT, AppEventLog.Hint.ENGINE_DEADLINE -> TIMEOUT
            else -> {
                if (!KoreanAiTranslator.blocksBatch(error.reason)) return
                "한패 제작 중단 · ${error.reason.title} 저장된 초안은 유지돼요."
            }
        }
        task.checkActive()
        val code = AppEventLog.errorCode(AppEventLog.Work.PATCH,step,AppEventLog.Result.FAILED,error.reason)
        AppEventLog.record(app,AppEventLog.Work.PATCH,step,AppEventLog.Result.FAILED,error.reason)
        jobs.cancel(task.id, "$reason [$code]")
        throw CancellationException()
    }

    private fun foreground(app: Context, task: HanpaTask) {
        app.startForegroundService(Intent(app,GraphicsAnalysisService::class.java).setAction(task.id))
        val id = task.id
        Handler(Looper.getMainLooper()).postDelayed({
            jobs.pending(id)?.let { failStart(app,it) }
        },15_000)
    }

    fun failStart(app: Context, task: HanpaTask) = synchronized(jobs) {
        if (jobs.pending(task.id) !== task) return@synchronized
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
            mark(app,task.key,when {
                result == null || task.cancellation != null -> "stopped"
                result.mode == HanpaMode.AUTOMATIC -> "review"
                else -> "manual-review"
            })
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
