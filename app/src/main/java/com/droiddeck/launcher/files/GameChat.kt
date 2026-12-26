package com.droiddeck.launcher.files

import android.content.Context
import java.io.File

/** Immutable inputs only. No Activity, UI scope, apply callback or external provider. */
internal data class GameQuestion(val root: File, val identity: String, val title: String,
                                val launchId: String?, val prefix: File?) {
    fun run(app: Context, task: ChatTask, turn: ChatTurn, previous: String, brief: Boolean,
            local: ((String,String) -> String)?): GameReply {
        fun check() {
            task.checkActive()
            AiGameGate.check(turn.epoch)
        }
        val question = turn.question.trim()
        fun progress(stage: WorkStage, count: Long?) = synchronized(ChatJobs.jobs) {
            if (task.cancellation == null) {
                task.event(stage,count)
                task.progress(stage.label + (count?.let { " $it${stage.unit}" } ?: ""))
            }
        }
        fun infer(data: String, plain: Boolean): String {
            check()
            task.event(WorkStage.PREPARE)
            return local?.invoke(question,data) ?: OfflineAi.analyze(app,question,data,
                chat = true, answerOnly = plain, brief = plain && brief,
                progress = ::progress)
        }
        val device = "${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.SDK_INT}"
        task.event(WorkStage.READ)
        task.progress("게임 환경 확인 중")
        // Agent traces may contain paths or search terms. Only emit fixed stage codes.
        val answer = GameAgent.run(root,"$identity $title $device\n$previous",::check,
            { trace ->
                check()
                when (trace.substringBefore(" · ")) {
                    "read_text","read_log","inspect_archive_metadata" -> task.event(WorkStage.READ)
                    "list_files","search_files","identify_engine" -> task.event(WorkStage.INVENTORY)
                }
            }, {
                check()
                task.event(WorkStage.RUNTIME)
                RuntimeReview.inspect(app,launchId,prefix)
            }, { infer(it,true) }, { infer(it,false) })
        check()
        task.event(WorkStage.ANSWER)
        val fingerprint = answer.path?.let { sourceHash(it) }
        val plan = if (answer.review in setOf("propose_data_mod","propose_config_patch")) {
            val path = requireNotNull(answer.path)
            val original = ModStudio.readSource(root,path)
            GameAgent.allowContent(original)
            check()
            task.event(WorkStage.MOD_PLAN)
            ModStudio.generate(app,root,path,question,original,localInference = {
                check()
                local?.invoke(question,original) ?: OfflineAi.analyze(app,question,original,
                    mod = true,progress = ::progress)
            })
        } else null
        val cap = if (answer.review in setOf("propose_fps_limit","restore_fps_limit")) {
            check()
            task.event(WorkStage.RUNTIME)
            RuntimeReview.preview(app,launchId,answer.fps)
        } else null
        check()
        return GameReply(this,answer,plan,cap,fingerprint).also { require(it.current(app,this)) }
    }

    fun sourceHash(path: String): String {
        val bytes = if (path.substringAfterLast('.').lowercase() in setOf("png","bundle","unity3d","assets","pak"))
            ContentTransactions.read(ContentTransactions.target(root,path))
        else GamePatchStore.readTarget(GamePatchStore.source(root,path))
        return ContentTransactions.hash(bytes)
    }
}

internal class GameReply(val target: GameQuestion, val answer: GameAgent.Result,
                         val draft: ModStudio.Draft?, val limit: RuntimeReview.Limit?,
                         private val fingerprint: String?) {
    val role get() = if (answer.review == null) "DroidDeck AI · 답변" else "AI 제안 · 미적용"
    fun current(app: Context, game: GameQuestion): Boolean = try {
        target == game && (answer.path?.let { target.sourceHash(it) } == fingerprint) &&
            (draft == null || ModStudio.readSource(target.root,draft.path) == draft.preview.original) &&
            (limit == null || RuntimeReview.preview(app,target.launchId,answer.fps) == limit)
    } catch (_: Exception) { false }
}
