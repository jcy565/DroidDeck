package com.droiddeck.launcher.files

import android.content.Context
import com.droiddeck.launcher.core.GameEnvironment
import com.droiddeck.launcher.session.GameEnvironmentStore
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionPrefs
import com.droiddeck.launcher.session.SessionState

/** An explicit filter on a direct Proton Steam game, not a guess based on its engine. */
internal object GameTextureReview {
    private const val LOWER = 4
    private val high = setOf(8, 16)
    private fun backups(context: Context) =
        context.getSharedPreferences("ai-texture-backups", Context.MODE_PRIVATE)

    data class Plan(val scope: String, val before: Int, val after: Int, val restoring: Boolean) {
        val label get() = "${before}× → ${after}×"
    }

    data class Choices(val standard: Plan? = null, val quality: Plan? = null, val balanced: Plan? = null)

    fun preview(context: Context, steamId: Int?, quality: Boolean = false): Plan? =
        choices(context, steamId).let { if (quality) it.quality else it.standard }

    fun choices(context: Context, steamId: Int?): Choices = synchronized(GameEnvironmentStore) {
        val scope = steamId?.takeIf { it > 0 }?.toString() ?: return Choices()
        if (!GameEnvironment.gameNoSteam(GameEnvironmentStore.inspect(context), scope)) return Choices()
        val prefs = backups(context)
        val saved = prefs.getInt(scope, 0)
        val qualitySaved = prefs.getInt("quality:$scope", 0)
        val balancedSaved = prefs.getInt("balanced:$scope", 0)
        val choice = SessionPrefs.gameTextureFiltering(context, scope).anisotropy ?: return Choices()
        when {
            balancedSaved != 0 -> if (choice == 8 && saved == 0 && qualitySaved == 0 && balancedSaved in setOf(2,4,16))
                Choices(Plan(scope, 8, balancedSaved, restoring = true)) else Choices()
            qualitySaved != 0 && saved == 0 && choice == 16 && qualitySaved in setOf(2, 4, 8) ->
                Choices(Plan(scope, 16, qualitySaved, restoring = true))
            qualitySaved != 0 -> Choices()
            choice == LOWER && saved in high -> Choices(Plan(scope, LOWER, saved, restoring = true))
            saved != 0 -> Choices()
            else -> Choices(
                balanced = if (choice in setOf(2,4,16)) Plan(scope, choice, 8, restoring = false) else null,
                standard = if (choice in high) Plan(scope, choice, LOWER, restoring = false) else null,
                quality = if (choice in setOf(2, 4, 8)) Plan(scope, choice, 16, restoring = false) else null,
            )
        }
    }

    fun apply(context: Context, steamId: Int?, plan: Plan) = synchronized(SessionState.startLock) {
        check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE, SessionPhase.FAILED))
        synchronized(GameEnvironmentStore) {
            val options = choices(context, steamId)
            check(plan in listOfNotNull(options.standard, options.quality, options.balanced))
            val key = when (if (plan.restoring) plan.before else plan.after) {
                16 -> "quality:${plan.scope}"
                8 -> "balanced:${plan.scope}"
                else -> plan.scope
            }
            val prefs = backups(context)
            if (!plan.restoring) check(prefs.edit().putInt(key, plan.before).commit())
            try {
                SessionPrefs.replaceGameTextureAnisotropy(context, plan.scope, plan.before, plan.after)
            } catch (failure: Exception) {
                if (!plan.restoring && SessionPrefs.gameTextureFiltering(context, plan.scope).anisotropy == plan.before) {
                    prefs.edit().remove(key).commit()
                }
                throw failure
            }
            if (plan.restoring) check(prefs.edit().remove(key).commit())
            Unit
        }
    }
}
