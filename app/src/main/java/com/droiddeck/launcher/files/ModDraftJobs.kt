package com.droiddeck.launcher.files

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import java.io.File
import java.util.concurrent.CancellationException

internal data class ModTarget(val root: File, val path: String, val identity: String)
internal class ModTurn(val target: ModTarget, val request: String, val epoch: Long, val draft: ModStudio.Draft? = null)
internal typealias ModTask = LocalJobCoordinator<ModTarget,ModTurn>.Task

/** In-memory only. No credentials, consent, external providers or write actions in this job. */
internal object ModDraftJobs {
    const val CANCELLED = "모드 초안 제작을 중지했어요."
    const val STALE = "원본이 변경됐거나 읽을 수 없어요. 원본을 다시 불러오세요."
    const val MEMORY = "여유 RAM이 부족해 모드 초안 제작을 중지했어요."
    const val GAME = "게임 실행으로 모드 초안 제작을 중지했어요."
    val jobs = LocalJobCoordinator<ModTarget,ModTurn>(sharedAi = true,retainPrevious = false) {
        AiGameGate.cancelWorker(it)
        AiWorkerClient.cancelOwnedBy(it)
    }

    private fun unchanged(target: ModTarget, expected: String) = try {
        ModStudio.readSource(target.root,target.path) == expected
    } catch (_: Exception) { false }

    fun review(target: ModTarget, turn: ModTurn): ModStudio.Draft? = turn.draft?.takeIf {
        turn.target == target && it.path == target.path && unchanged(target,it.preview.original)
    }

    fun start(context: Context, target: ModTarget, visible: Boolean, request: String, original: String,
              local: (() -> String)? = null): String? {
        if (original.length > 2200) return "내장 AI는 2,200자 이하의 모드 원본만 지원해요."
        val app = context.applicationContext
        val turn = ModTurn(target,request,AiGameGate.epoch())
        val idle = !SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE,SessionPhase.FAILED)
        val task = jobs.reserveWithInitial(target,visible,idle && request.isNotBlank() && request.length <= 1000 &&
            GameAgent.safe(target.path) && ModStudio.supports(target.path),"모드 원본 확인 중",turn) { task ->
            AiGameGate.work {
                fun checkpoint() {
                    task.checkActive()
                    AiGameGate.check(turn.epoch)
                }
                checkpoint()
                task.event(WorkStage.READ)
                if (!unchanged(target,original)) throw Stale()
                GameAgent.allowContent(original)
                checkpoint()
                task.event(WorkStage.MOD_PLAN)
                task.progress(WorkStage.MOD_PLAN.label)
                val draft = ModStudio.generate(app,target.root,target.path,request,original,localInference = {
                    checkpoint()
                    local?.invoke() ?: OfflineAi.analyze(app,request,original,mod = true,progress = { stage,count ->
                        synchronized(jobs) {
                            if (task.cancellation == null) {
                                task.event(stage,count)
                                task.progress(stage.label + (count?.let { " $it${stage.unit}" } ?: ""))
                            }
                        }
                    })
                })
                checkpoint()
                task.event(WorkStage.VALIDATE)
                if (!unchanged(target,original)) throw Stale()
                ModTurn(target,request,turn.epoch,draft)
            }
        } ?: return "원본과 게임 실행 상태를 확인하고 다른 AI 작업이 끝난 뒤 다시 시도하세요."
        try {
            val id = task.id
            app.startForegroundService(Intent(app,GraphicsAnalysisService::class.java).setAction(id))
            Handler(Looper.getMainLooper()).postDelayed({ jobs.pending(id)?.let(::fail) },15_000)
        } catch (_: Exception) { fail(task) }
        return null
    }

    private class Stale : Exception()

    fun fail(task: ModTask) = synchronized(jobs) {
        if (jobs.pending(task.id) === task) jobs.finish(task,null,"백그라운드 작업을 시작하지 못했어요.")
    }

    fun execute(task: ModTask, finished: () -> Unit) {
        val thread = Thread({
            try {
                val result = task.work(task)
                synchronized(SessionState.startLock) {
                    task.checkActive()
                    AiGameGate.check(result.epoch)
                    jobs.finish(task,result,"내장 AI 초안 · 변경 내용을 확인하세요.",WorkStage.REVIEW)
                }
            } catch (_: CancellationException) {
                jobs.finish(task,null,GAME,WorkStage.CANCELLED)
            } catch (_: Stale) {
                jobs.finish(task,null,STALE)
            } catch (_: OutOfMemoryError) {
                jobs.finish(task,null,MEMORY)
            } catch (_: Exception) {
                jobs.finish(task,null,"내장 AI 초안을 만들지 못했어요. 원본과 모델 상태를 확인하세요.")
            } finally {
                jobs.finish(task,null,"모드 초안 제작이 중단됐어요.")
                finished()
            }
        },"local-mod-draft")
        if (jobs.attach(task,thread)) thread.start()
    }
}
