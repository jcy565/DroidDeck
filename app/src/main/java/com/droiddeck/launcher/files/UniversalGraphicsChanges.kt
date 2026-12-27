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
    // Only the caller's private storage anchor may have a platform alias. Never
    // canonicalize through a link created under the graphics backup directory.
    internal fun anchor(base: File): File {
        val canonical = base.canonicalFile
        require(Files.isDirectory(base.toPath(),NOFOLLOW_LINKS) &&
            Files.isSameFile(base.toPath(),canonical.toPath()))
        return canonical
    }

    private fun storage(base: File, root: File) =
        File(anchor(base),"graphics-ai-" + KoreanProperties.digest(root.canonicalPath))
    private data class Group(val root: File, val folder: File)
    private fun eligible(root: File, prefix: File?, id: String?): Map<String,File> {
        if (prefix != null && GraphicsInventory.verifiedPrefix(prefix,id) == null)
            throw BackupBlocked(GraphicsBackupIssue.PREFIX)
        return GraphicsInventory.scopedRoots(root,prefix,id).toMap()
    }

    private fun pending(storage: File, scopes: Map<String,File>): List<Group> {
        if (Files.notExists(storage.toPath(),NOFOLLOW_LINKS)) return emptyList()
        require(Files.isDirectory(storage.toPath(),NOFOLLOW_LINKS) && storage.absoluteFile == storage.canonicalFile)
        val known = scopes.values.associateBy { ContentTransactions.history(storage,it).name }
        // The shared resource browser deliberately filters invalid rows. Graphics
        // writes need proof of absence, so enumerate the private journal strictly.
        return requireNotNull(storage.listFiles()).flatMap { history ->
            require(Files.isDirectory(history.toPath(),NOFOLLOW_LINKS) && history == history.canonicalFile)
            val scope = known[history.name] ?: throw BackupBlocked(GraphicsBackupIssue.LOCATION)
            val active = requireNotNull(history.listFiles()).filter { folder ->
                if (!folder.name.startsWith("change-") || !Files.isDirectory(folder.toPath(),NOFOLLOW_LINKS) ||
                    folder != folder.canonicalFile || !Files.isRegularFile(File(folder,"record").toPath(),NOFOLLOW_LINKS))
                    throw BackupBlocked(GraphicsBackupIssue.JOURNAL)
                val marker = File(folder,"restored")
                if (Files.notExists(marker.toPath(),NOFOLLOW_LINKS)) true
                else {
                    if (!ContentTransactions.read(marker,1).contentEquals(byteArrayOf(1)))
                        throw BackupBlocked(GraphicsBackupIssue.JOURNAL)
                    false
                }
            }
            if (active.size > 1) throw BackupBlocked(GraphicsBackupIssue.JOURNAL)
            active.map { Group(scope,it) }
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
                val backup = ContentTransactions.read(File(group.folder,"$i.bak"),24000)
                require(ContentTransactions.hash(backup) == row.getString("before"))
                val file = ContentTransactions.target(group.root,row.getString("path"))
                val current = ContentTransactions.hash(ContentTransactions.read(file))
                if (current !in setOf(row.getString("before"),row.getString("after")))
                    throw BackupBlocked(GraphicsBackupIssue.TARGET)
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
