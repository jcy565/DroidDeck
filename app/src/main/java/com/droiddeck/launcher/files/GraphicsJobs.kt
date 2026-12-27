package com.droiddeck.launcher.files

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.droiddeck.launcher.session.AppEventLog
import com.droiddeck.launcher.session.SessionState
import com.droiddeck.launcher.session.SessionPhase
import java.io.File
import java.util.concurrent.CancellationException

internal data class GraphicsTarget(val root: File, val prefix: File?, val gameId: String?)
internal data class GraphicsSnapshot(
    val resolution: GraphicsInventory.PrefixResolution,
    val report: GraphicsInventory.Report,
    val runtime: List<GraphicsOptimizationCoordinator.RuntimeOption>,
    val evidence: GraphicsRunEvidence,
    val backup: Boolean?,
    val backupIssue: GraphicsBackupIssue? = null
)
internal data class GraphicsReview(val snapshot: GraphicsSnapshot, val changes: List<GraphicsInventory.Recommendation>?, val limited: Boolean = false,
    val coverage: List<GraphicsProfileScoring.Evaluation>? = null, val measure: Boolean = false,
    val aiReviewed: Int? = null, val aiFallback: Boolean = false, val aiFallbackCause: String? = null)
internal typealias GraphicsTask = LocalJobCoordinator<GraphicsTarget, GraphicsReview>.Task

internal object GraphicsJobs {
    val jobs = LocalJobCoordinator<GraphicsTarget, GraphicsReview>(sharedAi = true) { thread ->
        AiGameGate.cancelWorker(thread)
        AiWorkerClient.cancelOwnedBy(thread)
    }
    const val CANCELLED = "분석을 중단했어요. 설정은 변경하지 않았어요."
    const val MEMORY = "여유 RAM이 부족해 분석을 중단했어요. 설정은 변경하지 않았어요."
    const val START_FAILED = "백그라운드 분석을 시작하지 못했어요. 앱을 열고 다시 시도하세요."
    private const val SCAN = "게임 설정 파일 분석 중"
    private const val MODEL = "내장 AI가 설정을 분석하고 있어요."

    // Until the worker actually reports LOAD the original five-minute scan limit applies.
    // Native limits are 180 s idle / 600 s total. Allow 30 s for IPC and teardown.
    private const val BEFORE_LOAD = 300_000L
    private const val IPC_IDLE = 210_000L
    private const val IPC_TOTAL = 630_000L
    const val SERVICE_LIMIT = BEFORE_LOAD + IPC_TOTAL

    internal fun stopReason(running: Boolean, lowMemory: Boolean, available: Long, threshold: Long,
                            elapsedMs: Long, log: WorkLog? = null, now: Long = System.nanoTime()): String? {
        if (running) return CANCELLED
        if (lowMemory || available <= threshold) return MEMORY
        val timeout = "분석 시간 초과 · 설정 변경 없음"
        if (elapsedMs >= SERVICE_LIMIT) return timeout
        val load = log?.entries?.firstOrNull { it.stage == WorkStage.LOAD }
            ?: return timeout.takeIf { elapsedMs >= BEFORE_LOAD }
        // Log timestamps and now use nanoTime. The service cap also counts device sleep.
        if (now - load.started >= IPC_TOTAL * 1_000_000L) return timeout
        val last = log.entries.last()
        return if (now - last.confirmed >= IPC_IDLE * 1_000_000L)
            "${last.stage.label} · 210초 동안 새 진행을 확인하지 못했어요. 설정 변경 없음"
        else null
    }

    private fun prefs(context: Context) = context.getSharedPreferences("graphics-work-v1", Context.MODE_PRIVATE)
    private fun marker(key: GraphicsTarget) =
        KoreanProperties.digest(listOf(key.root.absolutePath,key.prefix?.absolutePath,key.gameId).joinToString("\u0000"))

    fun interrupted(context: Context, key: GraphicsTarget) =
        jobs.states.value[key] == null && runCatching {
            prefs(context).getString("running", null) == marker(key)
        }.getOrDefault(true)

    private fun clearMarker(context: Context) {
        runCatching { prefs(context).edit().remove("running").apply() }
    }

    fun start(context: Context, key: GraphicsTarget, visible: Boolean, previous: GraphicsSnapshot?,
              goal: GraphicsGoal?, localAnalysis: ((String,String) -> String)?): String? =
        start(context,key,visible,previous,goal,localAnalysis,false)

    fun start(context: Context, key: GraphicsTarget, visible: Boolean, previous: GraphicsSnapshot?,
              goal: GraphicsGoal?, localAnalysis: ((String,String) -> String)?, fastProfile: Boolean, measure: Boolean = false, hybrid: Boolean = false): String? {
        val app = context.applicationContext
        val epoch = AiGameGate.epoch()
        val idle = !SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE, SessionPhase.FAILED)
        val task = jobs.reserve(key, visible, idle, SCAN) { task ->
            AiGameGate.work {
                fun check() { task.checkActive(); AiGameGate.check(epoch) }
                check()
                task.event(WorkStage.READ)
                val selected = UnitySetup.resolve(key.root, app.filesDir)
                val resolution = resolveGraphicsPrefix(app, selected, key.prefix, key.gameId)
                val discovered = resolution.path
                val fresh = GraphicsInventory.inspect(selected,discovered,key.gameId,::check)
                check()
                task.event(WorkStage.FILES,fresh.examined.toLong())
                task.event(WorkStage.RUNTIME)
                val runtime = GraphicsOptimizationCoordinator.options(app,key.gameId,fresh.fields.size+1)
                val profile = RuntimeReview.evidence(app,key.gameId)
                val backup = GraphicsOptimizationCoordinator.inspectBackup(app,selected,resolution,key.gameId,key.prefix)
                val snapshot = GraphicsSnapshot(resolution,fresh,runtime,profile,backup.present,backup.issue)
                check()
                if (goal != null) task.progress("추천 대상 설정 재확인 중")
                if (goal == null) {
                    if (measure && snapshot != previous)
                        throw AppEventLog.ModelFailure(AppEventLog.Hint.GRAPHICS_STALE)
                    return@work GraphicsReview(snapshot,null,measure=measure)
                }
                // Backup metadata controls writes, never the read-only ranking.
                // All input files, prefix, runtime fields and evidence must still match.
                if (previous?.copy(backup=snapshot.backup,backupIssue=snapshot.backupIssue) != snapshot)
                    throw AppEventLog.ModelFailure(AppEventLog.Hint.GRAPHICS_STALE)
                val originals = runtime.map { it.field } + fresh.fields
                if (fastProfile) {
                    task.progress("모든 확인된 그래픽 설정의 목표 적합도 계산 중")
                    task.event(WorkStage.PREPARE)
                    val plan = AppEventLog.modelCheck(AppEventLog.Hint.GRAPHICS_PLAN) {
                        GraphicsProfileScoring.plan(originals,goal,GraphicsProfileScoring.observations(app))
                    }
                    check()
                    task.event(WorkStage.VALIDATE)
                    return@work GraphicsReview(snapshot,plan.changes,fresh.partial,plan.evaluations)
                }
                if (hybrid) {
                    task.progress("모든 확인된 그래픽 설정의 목표 적합도 계산 중")
                    task.event(WorkStage.PREPARE)
                    val baseline = AppEventLog.modelCheck(AppEventLog.Hint.GRAPHICS_PLAN) {
                        GraphicsProfileScoring.plan(originals,goal,GraphicsProfileScoring.observations(app))
                    }
                    check()
                    val directed = fresh.copy(fields = GraphicsProfileScoring.refinementFields(baseline,originals,goal))
                    val compact = OfflineAi.availableRam(app) < 3_500_000_000L
                    val evidence = if (compact) RuntimeReview.compactOptimization(app,profile)
                        else RuntimeReview.inspect(app,key.gameId,GraphicsInventory.verifiedPrefix(discovered,key.gameId),profile)
                    val (excerpt,offered) = GraphicsInventory.actionableExcerpt(directed,evidence,compact)
                        ?: return@work GraphicsReview(snapshot,baseline.changes,fresh.partial,baseline.evaluations,aiReviewed=0)
                    task.progress("전체 평가 완료 · 우선순위 ${offered.size}개 AI 보완 중")
                    val refined = try {
                        val query = "${goal.title} 게임 그래픽 최적화"
                        val output = localAnalysis?.invoke(query,excerpt)
                            ?: OfflineAi.analyze(app, query, excerpt, graphicsOptimization = true, progress = task::event)
                        check()
                        task.event(WorkStage.VALIDATE)
                        AppEventLog.modelCheck(AppEventLog.Hint.GRAPHICS_PLAN) {
                            GraphicsProfileScoring.refine(baseline,originals,goal,offered,output)
                        }
                    } catch (cancelled: CancellationException) { throw cancelled }
                      catch (error: OutOfMemoryError) {
                          // Local allocation failure is not a worker kill. The completed
                          // read-only baseline is already available; never start another inference.
                          check()
                          val cause = runCatching { GraphicsDiagnostics.fail(app,AppEventLog.Step.GRAPHICS_RECOMMEND,error) }
                              .getOrDefault("메모리 부족 [DD-GRAPHICS-GRAPHICS_RECOMMEND-MEMORY]")
                          return@work GraphicsReview(snapshot,baseline.changes,fresh.partial,baseline.evaluations,
                              aiReviewed=0,aiFallback=true,aiFallbackCause=cause)
                      } catch (error: Exception) {
                          check()
                          val cause = GraphicsDiagnostics.fail(app,AppEventLog.Step.GRAPHICS_RECOMMEND,error)
                          return@work GraphicsReview(snapshot,baseline.changes,fresh.partial,baseline.evaluations,
                              aiReviewed=0,aiFallback=true,aiFallbackCause=cause)
                      }
                    check()
                    return@work GraphicsReview(snapshot,refined.changes,fresh.partial,refined.evaluations,aiReviewed=offered.size)
                }
                val directed = fresh.copy(fields = GraphicsInventory.choicesForGoal(originals,goal))
                val compact = OfflineAi.availableRam(app) < 3_500_000_000L
                val evidence = if (compact) RuntimeReview.compactOptimization(app,profile)
                    else RuntimeReview.inspect(app,key.gameId,GraphicsInventory.verifiedPrefix(discovered,key.gameId),profile)
                val (excerpt,offered) = GraphicsInventory.actionableExcerpt(directed,evidence,compact)
                    ?: return@work GraphicsReview(snapshot,emptyList())
                val limited = offered.size < directed.fields.count { it.choices.isNotEmpty() }
                task.progress(if (limited) "$MODEL 우선순위 후보 ${offered.size}개만 검토 중" else MODEL)
                check()
                val query = "${goal.title} 게임 그래픽 최적화"
                task.event(WorkStage.PREPARE)
                val output = localAnalysis?.invoke(query,excerpt)
                    ?: OfflineAi.analyze(app, query, excerpt, graphicsOptimization = true, progress = task::event)
                check()
                task.event(WorkStage.VALIDATE)
                task.progress("추천값과 변경 범위 확인 중")
                val changes = AppEventLog.modelCheck(AppEventLog.Hint.GRAPHICS_PLAN) {
                    GraphicsInventory.parseProposal(output,offered,strictChoices=true).map { change ->
                        change.copy(field = originals.single { it.id == change.field.id })
                    }
                }
                check()
                GraphicsReview(snapshot, changes, limited)
            }
        } ?: return if (!visible || !idle) START_FAILED else "다른 분석이 진행 중이에요. 완료 후 다시 시도하세요."
        if (localAnalysis != null) {
            execute(app, task) {}
            return null
        }
        try {
            prefs(app).edit().putString("running",marker(key)).apply()
            app.startForegroundService(Intent(app,GraphicsAnalysisService::class.java).setAction(task.id))
            Handler(Looper.getMainLooper()).postDelayed({
                if (jobs.pending(task.id) === task) failStart(app,task)
            }, 15_000)
        } catch (_: Exception) { failStart(app, task) }
        return null
    }

    fun failStart(context: Context, task: GraphicsTask) {
        clearMarker(context)
        jobs.finish(task,null,START_FAILED)
    }

    fun execute(context: Context, task: GraphicsTask, finished: () -> Unit) {
        val thread = Thread({
            var review: GraphicsReview? = null
            val message = try {
                val value = task.work(task)
                task.checkActive()
                review = value
                when {
                    value.changes == null -> ""
                    value.aiFallback -> "AI 보완 실패 · 전체 빠른 평가 결과만 표시해요. 설정 변경 없음." +
                        value.aiFallbackCause?.let { "\n$it" }.orEmpty()
                    value.aiReviewed != null -> "전체 평가 완료 · AI 보완 검토 ${value.aiReviewed}개 · 아직 변경하지 않았어요."
                    value.coverage != null -> if (value.changes.isEmpty()) "확인된 모든 설정 검토 완료 · 변경안 없음" else "확인된 모든 설정 추천 완료 · 아직 변경하지 않았어요."
                    value.changes.isEmpty() -> "확실한 변경안을 찾지 못했어요."
                    value.limited -> "우선순위 후보 추천 완료 · 아직 변경하지 않았어요."
                    else -> "추천안 생성 완료 · 아직 변경하지 않았어요."
                }
            } catch (_: CancellationException) { CANCELLED }
            catch (error: OutOfMemoryError) {
                val step = if (jobs.states.value[task.key]?.message == SCAN) AppEventLog.Step.GRAPHICS_SCAN
                    else AppEventLog.Step.GRAPHICS_RECOMMEND
                val diagnostic = runCatching { GraphicsDiagnostics.fail(context,step,error) }
                    .getOrDefault("[DD-GRAPHICS-${step.name}-MEMORY]")
                "$MEMORY\n$diagnostic"
            }
            catch (error: Exception) {
                val step = if (jobs.states.value[task.key]?.message == SCAN) AppEventLog.Step.GRAPHICS_SCAN
                    else AppEventLog.Step.GRAPHICS_RECOMMEND
                "분석 실패 · 설정 변경 없음. " + runCatching {
                    GraphicsDiagnostics.fail(context,step,error)
                }.getOrDefault("다시 분석하세요.")
            }
            clearMarker(context)
            // Commit measurement state only when the coordinator accepts the finished scan.
            synchronized(jobs) {
                if (review != null && review.changes == null && task.cancellation == null && !SessionState.running) {
                    GraphicsFeedback.local.recheck(task.key,review.snapshot)
                    if (review.measure) GraphicsFeedback.local.arm(task.key,review.snapshot)
                }
                jobs.finish(task,review,message, when {
                    message == CANCELLED -> WorkStage.CANCELLED
                    review == null -> WorkStage.FAILED
                    review.snapshot.backup == false && review.changes.orEmpty().any { !it.field.kind.startsWith("runtime_") } -> WorkStage.REVIEW
                    else -> WorkStage.DONE
                })
            }
            finished()
        }, "graphics-analysis")
        if (jobs.attach(task, thread)) thread.start()
    }
}
