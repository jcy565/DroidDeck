package com.droiddeck.launcher.files

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.droiddeck.launcher.session.AppEventLog
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.UUID

internal enum class ModelAction(val label: String) {
    UPDATE("설치 / 업데이트 확인"), VERIFY("저장된 모델 검증"),
    LIGHT("경량 모델 선택"), STANDARD("기존 모델로 돌아가기"), DELETE("선택한 미사용 모델 삭제"),
    CONVERSATION("내장 AI 실제 대화 시험")
}

/** The service admits the lazy process-scoped transfer only after foreground promotion.
 * The blocking download, hash and inference run on one IO thread for scoped cancellation. */
internal class ModelForeground(private val owner: ModelTransfer) {
    internal class Ticket(val id: String, val action: ModelAction) {
        lateinit var job: Job
        var dispatched = false
        var worker: Thread? = null
        var committing = false
    }

    private var active: Ticket? = null
    private var lastCompletion: Long? = null

    @Synchronized fun request(context: Context, action: ModelAction, automatic: Boolean, visible: Boolean,
                              launch: (Context,Ticket) -> Unit = ::foreground,
                              work: ModelTransfer.(Job,Long,() -> Unit) -> Unit): Boolean {
        val app = context.applicationContext
        if (active != null || owner.state.value.busy) return false
        // Reopening settings must not immediately replace a completed result with another check.
        if (automatic && lastCompletion?.let { System.nanoTime() - it < 15 * 60_000_000_000L } == true) return false
        if (automatic && (action != ModelAction.UPDATE || interrupted(app) != null || owner.state.value.paused)) return false
        if (!visible || SessionState.running || SessionState.phase !in setOf(SessionPhase.IDLE,SessionPhase.FAILED)) {
            if (!automatic) owner.status("게임 종료 후 AI 설정 화면에서 다시 시작하세요.")
            return false
        }
        val ticket = Ticket(UUID.randomUUID().toString(),action)
        if (!LocalAiSlot.reserve(ticket.id)) {
            if (!automatic) owner.status("다른 AI 작업이 끝나면 다시 시작하세요.")
            return false
        }
        val epoch = AiGameGate.epoch()
        val prepared = owner.prepare(automatic,ticket.id) {
            val job = requireNotNull(currentCoroutineContext()[Job])
            synchronized(this@ModelForeground) {
                job.ensureActive()
                ticket.worker = Thread.currentThread()
                LocalAiSlot.attach(ticket.id,Thread.currentThread())
            }
            try {
                // Flush the pending operation on IO before any network or file operation.
                check(prefs(app).edit().putString(KEY,action.name).commit())
                AiGameGate.work {
                    job.ensureActive()
                    AiGameGate.check(epoch)
                    work(job,epoch) {
                        synchronized(this@ModelForeground) {
                            job.ensureActive()
                            AiGameGate.check(epoch)
                            check(active === ticket)
                            ticket.committing = true
                        }
                    }
                }
                job.ensureActive()
                prefs(app).edit().remove(KEY).apply()
            } catch (e: CancellationException) { throw e }
            catch (_: OutOfMemoryError) { status(MEMORY) }
            catch (_: Exception) { status("모델 작업이 중단됐어요. 저장된 파일을 다시 확인하세요.") }
            finally { synchronized(this@ModelForeground) { ticket.worker = null } }
        }
        if (prepared == null) {
            LocalAiSlot.release(ticket.id)
            return false
        }
        active = ticket
        ticket.job = prepared
        prepared.invokeOnCompletion {
            synchronized(this) {
                LocalAiSlot.release(ticket.id)
                if (active === ticket) {
                    active = null
                    lastCompletion = System.nanoTime()
                }
            }
        }
        try {
            prefs(app).edit().putString(KEY,action.name).apply()
            launch(app,ticket)
        } catch (_: Exception) { fail(ticket) }
        return true
    }

    // Use the same admitted foreground/AI slot as model verification. The fixed
    // local-only probe remains independent of the user's saved chats and credentials.
    internal fun conversation(context: Context, visible: Boolean,
                              launch: (Context,Ticket) -> Unit = ::foreground,
                              selected: (Context) -> AiModelCatalog.Model = AiModelCatalog::selected,
                              tested: (Context,AiModelCatalog.Model) -> Boolean = HighQualityAiModel::tested,
                              infer: (Context,String,String,(WorkStage,Long?) -> Unit) -> String =
                                  { app,q,excerpt,progress ->
                                      OfflineAi.analyze(app,q,excerpt,chat=true,answerOnly=true,brief=true,progress=progress)
                                  }): Boolean {
        val app = context.applicationContext
        val model = selected(app)
        return request(app,ModelAction.CONVERSATION,false,visible,launch) { job,epoch,_ ->
            target(model)
            status("${model.name} · 내장 AI 실제 대화 시험 중")
            fun checkpoint() { job.ensureActive(); AiGameGate.check(epoch) }
            fun failure(hint: AppEventLog.Hint) {
                checkpoint()
                inferenceEvent(WorkStage.FAILED)
                AppEventLog.record(app,AppEventLog.Work.CHAT,AppEventLog.Step.LOCAL_TEST,AppEventLog.Result.FAILED,hint)
                val code = AppEventLog.errorCode(AppEventLog.Work.CHAT,AppEventLog.Step.LOCAL_TEST,AppEventLog.Result.FAILED,hint)
                status("${model.name} · 실제 대화 시험 실패 [$code] · ${hint.title}")
            }
            try {
                checkpoint()
                if (selected(app) != model || !tested(app,model))
                    throw AppEventLog.ModelFailure(AppEventLog.Hint.NO_MODEL)
                inferenceEvent(WorkStage.PREPARE)
                val answer = LocalAiConversationProbe.answer { q,excerpt ->
                    infer(app,q,excerpt) { stage,count -> inferenceEvent(stage,count) }
                }
                checkpoint()
                inferenceEvent(WorkStage.ANSWER)
                AppEventLog.record(app,AppEventLog.Work.CHAT,AppEventLog.Step.LOCAL_TEST,AppEventLog.Result.DONE)
                status("${model.name} · 실제 기기 대화 시험 성공\n$answer")
                inferenceEvent(WorkStage.DONE)
            } catch (e: CancellationException) {
                AppEventLog.record(app,AppEventLog.Work.CHAT,AppEventLog.Step.LOCAL_TEST,AppEventLog.Result.STOPPED)
                throw e
            } catch (_: OutOfMemoryError) {
                failure(AppEventLog.Hint.MEMORY)
            } catch (e: Exception) {
                failure(AppEventLog.hint(e))
            }
        }
    }

    private fun foreground(app: Context, ticket: Ticket) {
        app.startForegroundService(Intent(app,GraphicsAnalysisService::class.java).setAction(ticket.id))
        Handler(Looper.getMainLooper()).postDelayed({ fail(ticket) },15_000)
    }

    @Synchronized fun pending(id: String?) = active?.takeIf { it.id == id && !it.dispatched }

    @Synchronized fun execute(ticket: Ticket, finished: () -> Unit) {
        if (pending(ticket.id) !== ticket) { finished(); return }
        ticket.dispatched = true
        ticket.job.invokeOnCompletion { finished() }
        ticket.job.start()
    }

    @Synchronized fun fail(ticket: Ticket) {
        if (pending(ticket.id) === ticket) cancel(ticket.id,START_FAILED)
    }

    @Synchronized fun pauseCurrent(): Boolean {
        val ticket = active ?: return false
        cancel(ticket.id,null)
        return true
    }

    @Synchronized fun cancel(id: String?, reason: String?) {
        val ticket = active?.takeIf { it.id == id && !it.committing && !owner.state.value.paused } ?: return
        owner.pause(reason ?: PAUSED)
        ticket.worker?.let {
            AiGameGate.cancelWorker(it)
            AiWorkerClient.cancelOwnedBy(it)
        }
    }

    @Synchronized fun notification(ticket: Ticket, now: Long): LocalJobCoordinator.State<Unit>? {
        if (active !== ticket) return null
        val state = owner.state.value
        val message = when {
            state.paused -> "모델 작업 중지 중"
            state.verification != null -> state.verification.label(now) +
                (state.percent?.takeIf { state.verification.step == VerificationStep.FILE }?.let { " · $it%" } ?: "") +
                (state.log?.entries?.lastOrNull()?.takeIf {
                    it.stage in setOf(WorkStage.LOAD, WorkStage.INPUT, WorkStage.CONTEXT, WorkStage.PROMPT, WorkStage.GENERATE)
                }?.let { " · " + it.stage.label + (it.count?.let { count -> " $count${it.stage.unit}" } ?: "") } ?: "")
            state.percent != null -> "모델 다운로드 · ${state.percent}%"
            state.downloading -> "모델 파일 확인 및 다운로드 준비 중"
            ticket.action == ModelAction.CONVERSATION -> state.log?.entries?.lastOrNull()?.let {
                it.stage.label + (it.count?.let { count -> " $count${it.stage.unit}" } ?: "")
            } ?: ticket.action.label
            else -> ticket.action.label
        }
        return LocalJobCoordinator.State(ticket.id,message,null,state.paused || ticket.committing)
    }

    companion object {
        const val MEMORY = "여유 RAM 부족으로 중단했어요. 기존 모델과 저장된 파일은 유지돼요."
        const val START_FAILED = "백그라운드 작업을 시작하지 못했어요. AI 설정에서 다시 시도하세요."
        const val PAUSED = "일시중지됨 · 같은 작업을 선택하면 저장된 파일을 확인해요."
        const val LIMIT = 3 * 60 * 60_000L
        private const val KEY = "pending"
        private fun prefs(context: Context) = context.getSharedPreferences("model-work-v1",Context.MODE_PRIVATE)
        fun interrupted(context: Context): ModelAction? {
            val saved = prefs(context).getString(KEY,null) ?: return null
            return ModelAction.values().firstOrNull { it.name == saved }
        }
        fun stopReason(running: Boolean, low: Boolean, available: Long, threshold: Long, elapsed: Long) = when {
            running -> "게임 실행으로 모델 작업을 중단했어요."
            low || available <= threshold -> MEMORY
            elapsed >= LIMIT -> "작업 시간 초과 · 같은 작업을 선택하면 저장된 파일을 확인해요."
            else -> null
        }
    }
}
