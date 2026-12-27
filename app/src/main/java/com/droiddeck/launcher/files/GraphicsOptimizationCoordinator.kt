package com.droiddeck.launcher.files

import android.content.Context
import com.droiddeck.launcher.session.SessionPrefs
import com.droiddeck.launcher.session.SessionService
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import com.droiddeck.launcher.session.AppEventLog.Hint
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import org.json.JSONArray
import org.json.JSONObject

internal enum class GraphicsBackupIssue(val guidance: String) {
    PREFIX("게임 전용 프로필이 불명확해요. 등록한 저장소와 Proton 경로를 확인하세요."),
    LOCATION("이전 백업의 설정 경로가 현재 경로와 달라요. 원래 설치 위치와 프로필을 연결하세요."),
    STORAGE("백업 폴더를 안전하게 읽지 못했어요. 저장소 연결과 접근 권한을 확인하세요."),
    JOURNAL("백업 기록이나 원본 사본을 검증하지 못했어요. 기존 백업을 삭제하지 마세요."),
    TARGET("적용 후 설정이 바뀌었어요. 다른 편집을 확인하고 기존 백업을 보존하세요."),
    RUNTIME("이전 실행 설정 기록과 현재 값을 확인할 수 없어요. 게임별 해상도와 FPS 상한을 확인하세요.")
}
internal class BackupBlocked(val issue: GraphicsBackupIssue) : IllegalStateException(issue.guidance)
internal data class GraphicsBackupCheck(val present: Boolean?, val issue: GraphicsBackupIssue? = null)

/** Joins local graphics file recommendations to existing, verified per-game runtime adapters.
 * Never changes global driver/compositor settings. The FPS field is a cap, not measured speed.
 */
internal object GraphicsOptimizationCoordinator {
    data class RuntimeOption(val field: GraphicsInventory.Field, val resolution: GameRenderReview.Plan? = null)
    data class RuntimePlan(val resolution: GameRenderReview.Plan?, val fps: RuntimeReview.Limit?)
    private const val RUNTIME = "DroidDeck 실행 설정"
    private const val FPS = "FPS 상한"
    private const val RES = "고정 실행 해상도"

    private fun validId(id: String?) = id?.takeIf { it.isNotBlank() && it.length <= 96 && it.none(Char::isISOControl) }
    private fun digest(id: String, key: String, before: String, choices: List<String>) =
        KoreanProperties.digest("$id|$key|$before|${choices.joinToString(",")}")
    private fun field(index: Int, id: String, key: String, before: String, kind: String, choices: List<String>) =
        GraphicsInventory.Field(index,RUNTIME,key,key,before,kind,digest(id,key,before,choices),choices)

    fun options(context: Context, gameId: String?, start: Int): List<RuntimeOption> {
        val id = validId(gameId) ?: return emptyList()
        val out = mutableListOf<RuntimeOption>()
        val numericId = id.toIntOrNull()?.takeIf { it > 0 }
        val resolution = runCatching { GameRenderReview.preview(context,numericId) }.getOrNull()?.takeUnless { it.restoring }
        if (resolution != null) {
            val choices = listOf(resolution.after.height.toString())
            out += RuntimeOption(field(start+out.size,id,RES,resolution.before.height.toString(),"runtime_resolution",choices),resolution)
        }
        val key = SessionPrefs.fpsLimitKey(SessionService.MODE_RUN,id)
        if (key != null) {
            val prefs = context.getSharedPreferences("session",Context.MODE_PRIVATE)
            // Respect a previously saved manual FPS operation rather than overwrite its backup.
            if (!prefs.contains("ai.before.$key") && !prefs.contains("ai.after.$key")) {
                val before = SessionPrefs.savedFpsLimit(context,key)
                val choices = listOf(0,30,40,45,60,90,120).filter { target ->
                    runCatching { RuntimeReview.preview(context,id,target) }.isSuccess
                }.map(Int::toString)
                if (choices.isNotEmpty()) out += RuntimeOption(field(start+out.size,id,FPS,before.toString(),"runtime_fps_limit",choices))
            }
        }
        return out
    }

    private fun receipt(context: Context, root: File, gameId: String?) =
        File(UniversalGraphicsChanges.anchor(context.noBackupFilesDir),"graphics-runtime-" + KoreanProperties.digest(root.canonicalPath+"|"+gameId.orEmpty()))
    private fun load(context: Context, root: File, gameId: String?): JSONObject? {
        val file=receipt(context,root,gameId)
        if (Files.notExists(file.toPath(),NOFOLLOW_LINKS)) return null
        require(Files.isRegularFile(file.toPath(),NOFOLLOW_LINKS) && file.length() in 1..8192L)
        return JSONObject(ContentTransactions.read(file,8192).decodeToString(throwOnInvalidSequence=true)).also {
            require(it.has("resolution") || it.has("fps"))
            if (it.has("resolution")) it.getJSONObject("resolution")
            if (it.has("fps")) it.getJSONObject("fps")
            require(it.getString("root") == root.canonicalPath && it.getString("id") == gameId.orEmpty())
        }
    }
    private fun save(context: Context, root: File, id: String, plan: RuntimePlan) {
        val file=receipt(context,root,id)
        check(Files.notExists(file.toPath(),NOFOLLOW_LINKS))
        val record=JSONObject().put("root",root.canonicalPath).put("id",id)
        plan.resolution?.let { p ->
            record.put("resolution",JSONObject().put("before",p.before.height).put("after",p.after.height))
        }
        plan.fps?.let { p -> record.put("fps",JSONObject().put("key",p.key).put("before",p.before).put("after",p.after)) }
        ContentTransactions.atomic(file,record.toString().toByteArray()) { check(Files.notExists(file.toPath(),NOFOLLOW_LINKS)) }
    }

    private fun idle() {
        check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE,SessionPhase.FAILED))
    }
    fun hasBackup(context: Context, root: File, prefix: File?, id: String?): Boolean {
        // Invalid/changed paths throw rather than silently hiding a backup.
        val fileBackup=UniversalGraphicsChanges.hasBackup(context.noBackupFilesDir,root,prefix,id)
        val receipt = load(context,root,id)
        return fileBackup || receipt != null
    }

    fun inspectBackup(context: Context, root: File, resolution: GraphicsInventory.PrefixResolution,
                      id: String?, supplied: File?): GraphicsBackupCheck {
        if (resolution.status in setOf(GraphicsInventory.PrefixStatus.AMBIGUOUS,
                GraphicsInventory.PrefixStatus.ROOTS_UNAVAILABLE) || (supplied != null && resolution.path == null))
            return GraphicsBackupCheck(null,GraphicsBackupIssue.PREFIX)
        var issue = GraphicsBackupIssue.STORAGE
        return try {
            val base = context.noBackupFilesDir
            val files = UniversalGraphicsChanges.hasBackup(base,root,resolution.path,id)
            if (files) {
                issue = GraphicsBackupIssue.JOURNAL
                UniversalGraphicsChanges.verifyRestore(base,root,resolution.path,id)
            }
            issue = GraphicsBackupIssue.RUNTIME
            val receipt = load(context,root,id)
            if (receipt != null) restoreRuntimePlans(context,root,id)
            GraphicsBackupCheck(files || receipt != null)
        } catch (cancelled: java.util.concurrent.CancellationException) { throw cancelled }
          catch (blocked: BackupBlocked) { GraphicsBackupCheck(null,blocked.issue) }
          catch (_: Exception) { GraphicsBackupCheck(null,issue) }
    }

    private fun restoreRuntimePlans(context: Context, root: File, id: String?): RuntimePlan {
        val record=load(context,root,id) ?: return RuntimePlan(null,null)
        val key=requireNotNull(validId(id))
        val resolution=record.optJSONObject("resolution")?.let { row ->
            val before=row.getInt("before"); val after=row.getInt("after")
            require(setOf(before,after)==setOf(720,1080))
            val numeric=requireNotNull(key.toIntOrNull())
            val current=com.droiddeck.launcher.core.GameEnvironment.gameResolution(
                com.droiddeck.launcher.session.GameEnvironmentStore.inspect(context),key)
                as? com.droiddeck.launcher.core.GameResolution.Fixed ?: error("실행 해상도가 달라졌어요.")
            require(current.width == if (current.height==1080) 1920 else 1280)
            when(current.height) {
                before -> null // Not applied or already restored after a prior interrupted transaction.
                after -> requireNotNull(GameRenderReview.preview(context,numeric)).also {
                    require(it.restoring && it.before.height==after && it.after.height==before)
                }
                else -> error("실행 해상도가 적용 뒤 변경됐어요.")
            }
        }
        val fps=record.optJSONObject("fps")?.let { row ->
            val expected=requireNotNull(SessionPrefs.fpsLimitKey(SessionService.MODE_RUN,key))
            require(row.getString("key")==expected)
            val before=row.getInt("before"); val after=row.getInt("after")
            val current=SessionPrefs.savedFpsLimit(context,expected)
            when(current) {
                before -> null
                after -> RuntimeReview.preview(context,key,null).also { require(it.restoring && it.before==after && it.after==before) }
                else -> error("FPS 상한이 적용 뒤 변경됐어요.")
            }
        }
        return RuntimePlan(resolution,fps)
    }

    fun apply(context: Context, root: File, prefix: File?, id: String?, report: GraphicsInventory.Report,
              runtime: List<RuntimeOption>, selected: List<GraphicsInventory.Recommendation>,
              reviewedProfile: GraphicsRunEvidence? = null, check: ()->Unit = {}) =
        synchronized(SessionState.startLock) {
            idle()
            val existing = GraphicsDiagnostics.guard(Hint.GRAPHICS_BACKUP) { hasBackup(context,root,prefix,id) }
            if (existing) throw com.droiddeck.launcher.session.AppEventLog.ModelFailure(Hint.GRAPHICS_BACKUP_EXISTS)
            val fileChanges=selected.filterNot { it.field.scope==RUNTIME }
            // Do not turn a FPS-only change into a successful game optimization.
            require(fileChanges.isNotEmpty()) { "실제 게임 설정을 포함한 추천안만 통합 적용할 수 있어요." }
            val runtimeChanges=selected.filter { it.field.scope==RUNTIME }
            val available=options(context,id,report.fields.size+1)
            GraphicsDiagnostics.guard(Hint.GRAPHICS_STALE) { require(runtime==available) }
            var resolution: GameRenderReview.Plan?=null
            var fps: RuntimeReview.Limit?=null
            for (change in runtimeChanges) {
                val choice=available.single { it.field==change.field }
                require(change.proposed in choice.field.choices)
                when (choice.field.kind) {
                    "runtime_resolution" -> { require(resolution==null); resolution=requireNotNull(choice.resolution) }
                    "runtime_fps_limit" -> { require(fps==null); fps=RuntimeReview.preview(context,id,change.proposed.toInt()) }
                    else -> error("Unsupported runtime choice")
                }
            }
            check()
            if (reviewedProfile != null) GraphicsDiagnostics.guard(Hint.GRAPHICS_STALE) {
                require(reviewedProfile == RuntimeReview.evidence(context,id))
            }
            val plan=RuntimePlan(resolution,fps)
            if (resolution!=null || fps!=null) GraphicsDiagnostics.guard(Hint.GRAPHICS_BACKUP) {
                save(context,root,requireNotNull(id),plan)
            }
            try {
                UniversalGraphicsChanges.apply(context.noBackupFilesDir,root,prefix,id,report,fileChanges,check)
                check()
                GraphicsDiagnostics.guard(Hint.GRAPHICS_WRITE) {
                    resolution?.let { GameRenderReview.apply(context,id?.toIntOrNull(),it) }
                    check()
                    fps?.let { RuntimeReview.apply(context,id,it) }
                }
            } catch (e: Exception) {
                if (runCatching { if (hasBackup(context,root,prefix,id)) restore(context,root,prefix,id) }.isFailure)
                    throw com.droiddeck.launcher.session.AppEventLog.ModelFailure(Hint.GRAPHICS_ROLLBACK).also { it.initCause(e) }
                throw e
            }
        }

    fun restore(context: Context, root: File, prefix: File?, id: String?) = synchronized(SessionState.startLock) {
        idle()
        val fileBackup=GraphicsDiagnostics.guard(Hint.GRAPHICS_BACKUP) {
            UniversalGraphicsChanges.hasBackup(context.noBackupFilesDir,root,prefix,id)
        }
        val record=GraphicsDiagnostics.guard(Hint.GRAPHICS_BACKUP) { load(context,root,id) }
        GraphicsDiagnostics.guard(Hint.GRAPHICS_BACKUP) { require(fileBackup || record!=null) }
        // Preflight both game files and runtime values before changing either.
        if (fileBackup) GraphicsDiagnostics.guard(Hint.GRAPHICS_BACKUP) {
            UniversalGraphicsChanges.verifyRestore(context.noBackupFilesDir,root,prefix,id)
        }
        val plan=GraphicsDiagnostics.guard(Hint.GRAPHICS_STALE) { restoreRuntimePlans(context,root,id) }
        GraphicsDiagnostics.guard(Hint.GRAPHICS_ROLLBACK) {
            plan.fps?.let { RuntimeReview.apply(context,id,it) }
            plan.resolution?.let { GameRenderReview.apply(context,id?.toIntOrNull(),it) }
            if (fileBackup) UniversalGraphicsChanges.restore(context.noBackupFilesDir,root,prefix,id)
            if (record!=null) Files.delete(receipt(context,root,id).toPath())
        }
    }
}
