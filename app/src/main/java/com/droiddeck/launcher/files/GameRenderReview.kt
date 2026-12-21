package com.droiddeck.launcher.files

import android.content.Context
import com.droiddeck.launcher.core.GameEnvironment
import com.droiddeck.launcher.core.GameResolution
import com.droiddeck.launcher.session.GameEnvironmentStore
import com.droiddeck.launcher.session.NoSteamLaunch
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState

/** Only a positive Steam app ID with an explicit direct Proton launch and fixed 16:9 profile.
 * Added shortcuts can remap their ID. Shared launchers and inherited output sizes are excluded.
 */
internal object GameRenderReview {
    private val hd = GameResolution.Fixed(1280,720)
    private val full = GameResolution.Fixed(1920,1080)
    private fun backups(context: Context) = context.getSharedPreferences("ai-render-backups",Context.MODE_PRIVATE)
    data class Plan(
        val scope: String,
        val before: GameResolution.Fixed,
        val after: GameResolution.Fixed,
        val restoring: Boolean,
    ) {
        val higherQuality get() = after == full
        val pixelComparison: String get() {
            val from = before.width.toLong() * before.height
            val to = after.width.toLong() * after.height
            val delta = Math.round((to - from) * 100.0 / from)
            return "프레임당 픽셀 $from → $to (${if (delta > 0) "+" else ""}$delta%)"
        }
        fun restores(applied: Plan) = restoring && !applied.restoring && scope == applied.scope &&
            before == applied.after && after == applied.before
        val label get() = "${before.width}×${before.height} → ${after.width}×${after.height}"
    }

    fun preview(context: Context, steamId: Int?): Plan? = synchronized(GameEnvironmentStore) {
        if (steamId == null || steamId <= 0 || steamId == 2200) return null
        val scope = steamId.toString()
        val config = GameEnvironmentStore.inspect(context)
        if (!GameEnvironment.gameNoSteam(config,scope)) return null
        val current = GameEnvironment.gameResolution(config, scope)
        val alternative = when (current) {
            full -> hd
            hd -> full
            else -> return null
        }
        val before = current as GameResolution.Fixed
        val saved = backups(context).getString(scope, null)
        if (saved == null) Plan(scope, before, alternative, restoring = false)
        else if (saved == GameResolution.format(alternative)) Plan(scope, before, alternative, restoring = true)
        else null // An externally modified/stale profile must not overwrite its existing backup.
    }

    fun apply(context: Context, steamId: Int?, plan: Plan) = synchronized(SessionState.startLock) {
        check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE, SessionPhase.FAILED))
        synchronized(GameEnvironmentStore) {
            check(preview(context,steamId) == plan)
            val prefs = backups(context)
            commit(
                plan = plan,
                saveBackup = { check(prefs.edit().putString(plan.scope, GameResolution.format(plan.before)).commit()) },
                removeBackup = { check(prefs.edit().remove(plan.scope).commit()) },
                write = { GameEnvironmentStore.setGameResolution(context, plan.scope, it) },
                verify = { expected ->
                    val config = GameEnvironmentStore.inspect(context)
                    check(NoSteamLaunch.resolution(config, plan.scope, 1920 to 1080) ==
                        (expected.width to expected.height))
                    check(GameEnvironmentStore.publishedResolution(context, plan.scope) == expected)
                },
            )
        }
    }

    internal fun commit(
        plan: Plan,
        saveBackup: () -> Unit,
        removeBackup: () -> Unit,
        write: (GameResolution.Fixed) -> Unit,
        verify: (GameResolution.Fixed) -> Unit,
    ) {
        if (!plan.restoring) saveBackup()
        try {
            write(plan.after)
            verify(plan.after)
        } catch (failure: Exception) {
            // A failed publication can leave private settings updated before the guest copy changes.
            try {
                write(plan.before)
                verify(plan.before)
                // Only discard a new backup after both copies are back at their original value.
                if (!plan.restoring) removeBackup()
            } catch (rollback: Exception) {
                if (rollback !== failure) failure.addSuppressed(rollback)
            }
            throw failure
        }
        if (plan.restoring) removeBackup()
    }
}
