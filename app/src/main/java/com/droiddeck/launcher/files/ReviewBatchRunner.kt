package com.droiddeck.launcher.files

import android.content.Context
import com.droiddeck.launcher.session.AppEventLog
import java.io.File
import kotlinx.coroutines.CancellationException

/** An offline batch owns only immutable input and private, durable draft rows.
 * No Compose state, Activity, external provider, or game-file write is needed. */
internal object ReviewBatchRunner {
    const val SOURCE_CHANGED = "게임 언어 파일이 바뀌었습니다. 원문을 확인한 뒤 다시 미리보세요."
    const val PROJECT_CHANGED = "다른 화면에서 초안이 변경됐어요. 최신 초안을 확인하고 다시 시도하세요."
    data class Result(val next: Int, val message: String, val refreshFromStart: Boolean = false,
                      val outcome: WorkStage = WorkStage.DONE)
    private class Changed(val label: String) : Exception(label)

    private fun readSource(root: File, path: String) =
        LocalGameAdvisor.decode(GamePatchStore.readTarget(GamePatchStore.source(root,path)))

    fun readProject(file: File, path: String): KoreanProperties.Project =
        if (file.exists()) file.inputStream().use { KoreanProperties.decode(it,path) }
        else KoreanProperties.Project(path,emptyMap())

    fun run(app: Context, root: File, path: String, expected: String, initial: KoreanProperties.Project,
            start: Int, epoch: Long, modelReady: Boolean, checkActive: () -> Unit,
            stopAfterRow: () -> Boolean, progress: (String) -> Unit,
            local: (String) -> String): Result = AiGameGate.work {
        val file = KoreanBuild.projectFile(app.filesDir,root,path)
        var project = initial
        fun check() { checkActive(); AiGameGate.check(epoch) }
        fun revalidate() {
            check()
            if (readSource(root,path) != expected) throw Changed(SOURCE_CHANGED)
            if (readProject(file,path) != project) throw Changed(PROJECT_CHANGED)
        }
        try {
            revalidate()
            val entries = LanguageTable.parse(path,expected)
            val pending = KoreanDrafts.pending(entries,project,start,automatic = true)
            val memory = KoreanDrafts.memory(entries,project)
            var next = start
            var success = 0
            var failed = 0
            var generated = 0
            var firstFailure: AppEventLog.Hint? = null
            var blockedRemaining: AppEventLog.Hint? = null
            fun failedRow(hint: AppEventLog.Hint, position: Int, hasMore: Boolean): Boolean {
                if (firstFailure == null) firstFailure = hint
                failed++
                if (!KoreanAiTranslator.blocksBatch(hint)) return false
                next = position
                if (hasMore) blockedRemaining = hint
                return true
            }
            fun counts(): String {
                val saved = KoreanDrafts.review(entries,project).ready.size
                return "이번 작업 · AI 생성 ${generated}개 · 새로 저장 ${success}개 · 실패 ${failed}개\n이 파일 · 유효한 저장본 ${saved}개 · 검토 필요 ${entries.size - saved}개"
            }
            for ((i, position) in pending.withIndex()) {
                if (stopAfterRow()) break
                revalidate()
                val item = entries[position]
                next = (position + 1) % entries.size
                progress("오프라인 번역 ${i + 1} / ${pending.size}\n${counts()}")
                val line = memory.line(entries,position)
                val sense = memory.sense(entries,position)
                val suggestion = memory.suggest(item.source,sense) ?: line.suggestion
                val translated = try {
                    val candidate = suggestion?.let { KoreanAiTranslator.Draft(it,"번역 메모리 · 용어집") }
                        ?: if (modelReady) KoreanAiTranslator.translateLocal(item.source,{ part ->
                            check()
                            val input = if (part == item.source) line.input else part
                            val output = local(input)
                            require(line.required.all { output.contains(it) })
                            if (line.required.isNotEmpty() && line.input.any { it in 'A'..'Z' || it in 'a'..'z' })
                                require(output.trim() != line.input)
                            output
                        }) else throw AppEventLog.ModelFailure(AppEventLog.Hint.NO_MODEL)
                    LanguageTable.validateReplacement(path,item.source,candidate.text)
                    if (suggestion == null) generated++
                    candidate
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    val hint = AppEventLog.hint(e).takeUnless { it == AppEventLog.Hint.UNKNOWN }
                        ?: AppEventLog.Hint.NO_DRAFT
                    if (failedRow(hint,position,i < pending.lastIndex)) break
                    continue
                } catch (_: OutOfMemoryError) {
                    failedRow(AppEventLog.Hint.MEMORY,position,i < pending.lastIndex)
                    break
                }
                revalidate()
                val updated = project.copy(rows = project.rows + (item.key to
                    KoreanProperties.Translation(KoreanProperties.digest(item.source),translated.text)))
                try {
                    check()
                    KoreanProperties.saveCurrent(file,project,updated)
                } catch (e: IllegalStateException) {
                    if (readProject(file,path) != project) throw Changed(PROJECT_CHANGED)
                    throw e
                }
                project = updated
                // Learn only after validation and the durable compare-and-save.
                if (line.suggestion == null) memory.remember(item.source,translated.text,sense)
                memory.term(item,translated.text)
                success++
            }
            revalidate()
            val stopped = stopAfterRow()
            val result = when {
                stopped -> AppEventLog.Result.STOPPED
                failed == 0 -> AppEventLog.Result.DONE
                success > 0 -> AppEventLog.Result.PARTIAL
                else -> AppEventLog.Result.FAILED
            }
            val hint = if (failed == 0) AppEventLog.Hint.NONE else firstFailure ?: AppEventLog.Hint.NO_DRAFT
            AppEventLog.record(app,AppEventLog.Work.PATCH,AppEventLog.Step.TRANSLATE,result,hint)
            val failureCode = AppEventLog.errorCode(AppEventLog.Work.PATCH,AppEventLog.Step.TRANSLATE,result,hint)
            val blocked = blockedRemaining
            val blockedCode = blocked?.let {
                if (it != hint) AppEventLog.record(app,AppEventLog.Work.PATCH,AppEventLog.Step.TRANSLATE,result,it)
                AppEventLog.errorCode(AppEventLog.Work.PATCH,AppEventLog.Step.TRANSLATE,result,it)
            }
            Result(next,counts() + (failureCode?.let { "\n번역 첫 실패 [$it] · ${hint.title}" } ?: "") + "\n" + when {
                stopped -> "중단했어요. 다음 작업에서 저장되지 않은 항목을 이어갈 수 있어요."
                blocked != null -> "AI 작업 중단 [$blockedCode] · 저장된 초안은 유지돼요. 이후 남은 항목을 이어갈 수 있어요."
                failed > 0 && !modelReady -> "내장 모델을 설치하거나 직접 입력하세요."
                failed > 0 -> "실패한 항목은 다시 시도하거나 직접 편집하세요."
                else -> "설치 전에 번역 품질을 확인하세요."
            },outcome = when {
                stopped -> WorkStage.CANCELLED
                failed > 0 -> WorkStage.FAILED
                else -> WorkStage.DONE
            })
        } catch (changed: Changed) {
            Result(0,changed.label,refreshFromStart = true,outcome = WorkStage.FAILED)
        }
    }
}
