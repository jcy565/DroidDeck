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
    data class Plan(val scope: String, val before: GameResolution.Fixed, val after: GameResolution.Fixed) {
        val restoring get() = after == full
        val label get() = "${before.width}×${before.height} → ${after.width}×${after.height}"
    }

    fun preview(context: Context, steamId: Int?): Plan? = synchronized(GameEnvironmentStore) {
        if (steamId == null || steamId <= 0 || steamId == 2200) return null
        val scope = steamId.toString()
        val config = GameEnvironmentStore.read(context)
        if (!GameEnvironment.gameNoSteam(config,scope)) return null
        val saved = backups(context).getString(scope,null)
        when (GameEnvironment.gameResolution(config,scope)) {
            full -> Plan(scope,full,hd)
            hd -> if (saved == GameResolution.format(full)) Plan(scope,hd,full) else null
            else -> null
        }
    }

    fun apply(context: Context, steamId: Int?, plan: Plan) = synchronized(SessionState.startLock) {
        check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE, SessionPhase.FAILED))
        synchronized(GameEnvironmentStore) {
            check(preview(context,steamId) == plan)
            val prefs = backups(context)
            if (!plan.restoring) check(prefs.edit().putString(plan.scope,GameResolution.format(plan.before)).commit())
            try {
                GameEnvironmentStore.setGameResolution(context,plan.scope,plan.after)
                val config = GameEnvironmentStore.read(context)
                check(NoSteamLaunch.resolution(config,plan.scope,1920 to 1080) == (plan.after.width to plan.after.height))
            } catch (failure: Exception) {
                // save() publishes the guest copy after writing the private config.
                try { GameEnvironmentStore.setGameResolution(context,plan.scope,plan.before) }
                catch (rollback: Exception) { failure.addSuppressed(rollback) }
                throw failure
            }
            if (plan.restoring) check(prefs.edit().remove(plan.scope).commit())
            Unit
        }
    }
}
