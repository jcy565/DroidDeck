package com.droiddeck.launcher.files

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.droiddeck.launcher.session.AppEventLog
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import java.util.concurrent.CancellationException

// The intent contains only the random job ID. A stopped process cannot replay a turn.
internal class ChatTurn(val store: ConversationStore, val epoch: Long, val question: String,
                        val answer: String? = null, val code: String = "", val saved: Boolean = false,
                        val game: GameReply? = null)
internal typealias ChatTask = LocalJobCoordinator<String,ChatTurn>.Task

internal object ChatJobs {
    const val LIMIT = 10 * 60_000L
    const val CANCELLED = "대화를 중단했어요."
    const val MEMORY = "여유 RAM이 부족해 대화를 중단했어요."
    private const val GAME = "게임 실행으로 대화를 중단했어요."
    val jobs = LocalJobCoordinator<String,ChatTurn>(sharedAi = true, retainPrevious = false) {
        AiGameGate.cancelWorker(it)
        AiWorkerClient.cancelOwnedBy(it)
    }

    fun stopReason(running: Boolean, low: Boolean, available: Long, threshold: Long, elapsed: Long) = when {
        running -> GAME
        low || available <= threshold -> MEMORY
        elapsed >= LIMIT -> "대화 작업 시간이 초과됐어요."
        else -> null
    }

    fun start(context: Context, store: ConversationStore, visible: Boolean, input: String, previous: String,
              brief: Boolean, local: ((String,String) -> String)?, game: GameQuestion? = null): String? {
        val app = context.applicationContext
        val turn = ChatTurn(store,AiGameGate.epoch(),input)
        val idle = !SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE,SessionPhase.FAILED)
        val task = jobs.reserveWithInitial(store.key,visible,idle && input.isNotBlank() && input.length <= 1000,
            "내장 AI 답변 준비 중",turn) { task ->
            AiGameGate.work {
                task.checkActive()
                AiGameGate.check(turn.epoch)
                if (game != null) {
                    val reply = game.run(app,task,turn,previous,brief,local)
                    return@work ChatTurn(store,turn.epoch,input,reply.answer.text,game = reply)
                }
                task.event(WorkStage.PREPARE)
                val answer = GeneralAiChat.reply(input,previous) { question, history ->
                    val raw = local?.invoke(question,history) ?: OfflineAi.analyze(app,question,history,
                        chat = true, answerOnly = true, brief = brief, generalConversation = true,
                        progress = { stage,count ->
                            // Late Binder callbacks must not throw into a cancelling worker.
                            synchronized(jobs) {
                                if (task.cancellation == null) {
                                    task.event(stage,count)
                                    task.progress(stage.label + (count?.let { " $it${stage.unit}" } ?: ""))
                                }
                            }
                        })
                    task.checkActive()
                    task.event(WorkStage.ANSWER)
                    raw
                }
                ChatTurn(store,turn.epoch,input,answer)
            }
        } ?: return "화면에서 게임과 다른 AI 작업이 끝난 뒤 다시 보내세요."
        try {
            store.pending = true
            app.startForegroundService(Intent(app,GraphicsAnalysisService::class.java).setAction(task.id))
            val id = task.id
            Handler(Looper.getMainLooper()).postDelayed({ jobs.pending(id)?.let(::fail) },15_000)
        } catch (_: Exception) { fail(task) }
        return null
    }

    fun dismiss(key: String, expected: ChatTurn?) = synchronized(jobs) {
        if (jobs.states.value[key]?.result === expected) jobs.forget(key)
    }

    fun fail(task: ChatTask) = synchronized(jobs) {
        if (jobs.pending(task.id) === task) {
            jobs.states.value[task.key]?.result?.store?.pending = false
            jobs.finish(task,null,"백그라운드 대화를 시작하지 못했어요. 다시 보내세요.")
        }
    }

    fun execute(app: Context, task: ChatTask, finished: () -> Unit) {
        val thread = Thread({
            val turn = requireNotNull(jobs.states.value[task.key]?.result)
            val store = turn.store
            try {
                val result = task.work(task)
                synchronized(SessionState.startLock) {
                    synchronized(jobs) {
                        task.checkActive()
                        AiGameGate.check(turn.epoch)
                        val review = result.game?.answer?.review != null
                        val saved = if (result.game != null)
                            store.saveReply(turn.question.trim(),requireNotNull(result.answer),result.game.role)
                        else store.saveReply(turn.question.trim(),requireNotNull(result.answer))
                        val accepted = if (!saved) result else if (result.game != null)
                            ChatTurn(store,turn.epoch,turn.question,saved = true,game = result.game)
                        else ChatTurn(store,turn.epoch,"",saved = true)
                        if (review) jobs.finish(task,accepted,"변경 전 검토 대기",WorkStage.REVIEW)
                        else jobs.finish(task,accepted,"답변 완료")
                    }
                }
            } catch (_: CancellationException) {
                // A cancellation from the model is not proof that a game started.
                // Explicit service cancellation reasons remain authoritative in finish().
                val reason = if (SessionState.running || AiGameGate.epoch() != turn.epoch) GAME else CANCELLED
                jobs.finish(task,null,reason,WorkStage.CANCELLED)
            } catch (_: OutOfMemoryError) {
                // Local JVM allocation failure is distinct from Android killing the worker.
                // Persist only the typed diagnostic, never the question or the exception text.
                val hint = AppEventLog.Hint.MEMORY
                val code = AppEventLog.errorCode(AppEventLog.Work.CHAT,AppEventLog.Step.REPLY,AppEventLog.Result.FAILED,hint)
                AppEventLog.record(app,AppEventLog.Work.CHAT,AppEventLog.Step.REPLY,AppEventLog.Result.FAILED,hint)
                jobs.finish(task,ChatTurn(store,turn.epoch,turn.question,code = code.orEmpty()),MEMORY,WorkStage.FAILED)
            } catch (e: Exception) {
                val hint = GeneralAiChat.failureHint(e) { OfflineAi.available(app) }
                val code = AppEventLog.errorCode(AppEventLog.Work.CHAT,AppEventLog.Step.REPLY,AppEventLog.Result.FAILED,hint)
                AppEventLog.record(app,AppEventLog.Work.CHAT,AppEventLog.Step.REPLY,AppEventLog.Result.FAILED,hint)
                jobs.finish(task,ChatTurn(store,turn.epoch,turn.question,code = code.orEmpty()),hint.title,WorkStage.FAILED)
            } finally {
                synchronized(jobs) {
                    jobs.finish(task,null,"대화를 완료하지 못했어요.")
                    if (jobs.states.value[task.key]?.id == null) store.pending = false
                }
                finished()
            }
        },"local-chat")
        if (jobs.attach(task,thread)) thread.start()
    }
}
