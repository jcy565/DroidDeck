package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.SessionState
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.AppEventLog.Hint
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import org.json.JSONArray
import org.json.JSONObject

/** Journaled per-game graphics edits. Atomic file writes reuse ContentTransactions;
 * cross-location failures are rolled back from the original-byte backups.
 * Runtime options are deliberately not written by this first common file transaction.
 */
internal object UniversalGraphicsChanges {
    private fun storage(base: File, root: File) =
        File(base,"graphics-ai-" + KoreanProperties.digest(root.canonicalPath))
    private data class Group(val root: File, val folder: File)
    private fun eligible(root: File, prefix: File?, id: String?) = GraphicsInventory.scopedRoots(root,prefix,id).toMap()

    private fun pending(storage: File, scopes: Map<String,File>): List<Group> {
        if (!storage.exists()) return emptyList()
        require(storage.isDirectory && storage.absoluteFile == storage.canonicalFile)
        val known = scopes.values.associateBy { ContentTransactions.history(storage,it).name }
        // Never silently ignore active backups from a now-unavailable alternate prefix.
        val directories = requireNotNull(storage.listFiles()).filter { it.name.startsWith("resource-") }
        require(directories.all { it.name in known && it.isDirectory && !Files.isSymbolicLink(it.toPath()) }) {
            "이전 설정 경로가 달라 복원을 보류했어요."
        }
        return scopes.values.flatMap { scope ->
            ContentTransactions.records(storage,scope).map { Group(scope,it) }
        }
    }

    fun hasBackup(base: File, root: File, prefix: File?, id: String?): Boolean =
        pending(storage(base,root),eligible(root,prefix,id)).isNotEmpty()

    private fun requireIdle() {
        check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE,SessionPhase.FAILED)) {
            "게임을 종료한 다음 설정을 변경하세요."
        }
    }

    private fun verifyAll(storage: File, groups: List<Group>) {
        // Preflight every file and original backup before writing any file.
        for (group in groups) {
            val rows = ContentTransactions.record(storage,group.root,group.folder).getJSONArray("files")
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                val backup = ContentTransactions.read(File(group.folder,"$i.bak"))
                require(ContentTransactions.hash(backup) == row.getString("before"))
                val file = ContentTransactions.target(group.root,row.getString("path"))
                val current = ContentTransactions.hash(ContentTransactions.read(file))
                require(current in setOf(row.getString("before"),row.getString("after"))) {
                    "설정이 적용 후 변경됐어요. 백업을 그대로 보존했어요."
                }
            }
        }
    }

    private fun restoreAll(storage: File, groups: List<Group>) {
        verifyAll(storage,groups)
        groups.asReversed().forEach { ContentTransactions.restore(storage,it.root,it.folder) }
    }

    internal fun verifyRestore(base: File, root: File, prefix: File?, id: String?) {
        val history = storage(base,root)
        verifyAll(history,pending(history,eligible(root,prefix,id)))
    }

    fun apply(base: File, root: File, prefix: File?, id: String?, reviewed: GraphicsInventory.Report,
              changes: List<GraphicsInventory.Recommendation>, check: () -> Unit = {}) = synchronized(SessionState.startLock) {
        requireIdle()
        require(changes.isNotEmpty())
        val rows = JSONArray().apply {
            changes.forEach { row -> put(JSONObject().put("id",row.field.id).put("value",row.proposed).put("reason",row.reason)) }
        }
        GraphicsDiagnostics.guard(Hint.GRAPHICS_PLAN) {
            require(GraphicsInventory.parseProposal(JSONObject().put("changes",rows).toString(),reviewed.fields,combined=true) == changes)
        }
        GraphicsDiagnostics.guard(Hint.GRAPHICS_STALE) {
            require(GraphicsInventory.inspect(root,prefix,id,check) == reviewed)
        }
        val scopes = eligible(root,prefix,id)
        val history = storage(base,root)
        val previous = GraphicsDiagnostics.guard(Hint.GRAPHICS_BACKUP) { pending(history,scopes) }
        if (previous.isNotEmpty()) throw com.droiddeck.launcher.session.AppEventLog.ModelFailure(Hint.GRAPHICS_BACKUP_EXISTS)
        val edits = GraphicsDiagnostics.guard(Hint.GRAPHICS_SOURCE) { changes.groupBy { it.field.scope to it.field.file }.map { (key,selected) ->
            val scope = requireNotNull(scopes[key.first])
            val target = ContentTransactions.target(scope,key.second)
            val original = ContentTransactions.read(target,24000)
            val after = GraphicsInventory.rewrite(original,target.extension.lowercase(java.util.Locale.ROOT),selected)
            scope to ContentTransactions.Edit(key.second,original,after)
        }.groupBy({it.first},{it.second}) }
        check()
        try {
            for ((scope,files) in edits) {
                requireIdle()
                check()
                GraphicsDiagnostics.guard(Hint.GRAPHICS_WRITE) {
                    ContentTransactions.install(history,scope,files,"AI 그래픽 설정")
                }
            }
        } catch (failure: Exception) {
            if (runCatching { restoreAll(history,pending(history,scopes)) }.isFailure)
                throw com.droiddeck.launcher.session.AppEventLog.ModelFailure(Hint.GRAPHICS_ROLLBACK).also { it.initCause(failure) }
            throw failure
        }
    }

    fun restore(base: File, root: File, prefix: File?, id: String?) = synchronized(SessionState.startLock) {
        requireIdle()
        val history = storage(base,root)
        val groups = pending(history,eligible(root,prefix,id))
        require(groups.isNotEmpty()) { "복원할 설정이 없어요." }
        restoreAll(history,groups)
    }
}
