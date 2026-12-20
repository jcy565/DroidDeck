package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import java.io.File

internal object SinglePlayerBalance {
    const val PATH = "data/balance.ini"
    private val row = Regex("""(health|damage|armor|price)=([1-9][0-9]{0,5})""")

    data class Plan(val root: File, val preview: GameConfigPreview.Preview, val backup: File?) {
        val label: String get() {
            val change = preview.changes.single()
            return if (backup == null) "체력 ${change.before} → ${change.after}"
                else "체력 ${change.after} → ${change.before}"
        }
    }

    fun preview(root: File, files: File): Plan {
        val target = GamePatchStore.source(root, PATH)
        require(target.length() in 1L..4096L)
        val history = GamePatchStore.history(root, PATH, File(files, "single-player-health"))
        require(!history.diverged)
        val backup = history.restorable
        val current = GamePatchStore.readTarget(target)
        val original = if (backup == null) current else GamePatchStore.originalForReview(root, backup, PATH)
        val text = LocalGameAdvisor.decode(original)
        val lines = text.lines().filter { it.isNotBlank() }
        require(lines.first() == "[singleplayer]")
        val values = mutableMapOf<String, Int>()
        for (line in lines.drop(1)) {
            val (key, value) = requireNotNull(row.matchEntire(line)).destructured
            require(values.put(key, value.toInt()) == null)
        }
        val health = values.getValue("health")
        require(health <= 499999)
        val edit = GameConfigPreview.preview(text, "singleplayer", mapOf("health" to (health * 2).toString()))
        if (backup != null) require(current.contentEquals(edit.proposed.toByteArray()))
        return Plan(root.canonicalFile, edit, backup)
    }

    fun approve(root: File, files: File, plan: Plan) = synchronized(SessionState.startLock) {
        check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE, SessionPhase.FAILED))
        check(preview(root, files) == plan)
        if (plan.backup == null) {
            GamePatchStore.apply(root, PATH, plan.preview.original.toByteArray(), plan.preview.proposed.toByteArray(),
                File(files, "single-player-health"))
        } else {
            GamePatchStore.restore(root, plan.backup, PATH)
        }
        Unit
    }
}
