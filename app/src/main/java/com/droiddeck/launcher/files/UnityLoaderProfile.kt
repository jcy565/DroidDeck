package com.droiddeck.launcher.files

import android.content.Context
import com.droiddeck.launcher.core.GameEnvironment
import com.droiddeck.launcher.frontend.AddedGames
import com.droiddeck.launcher.frontend.SteamLaunchOptions
import com.droiddeck.launcher.session.SessionPrefs
import com.droiddeck.launcher.session.GameEnvironmentStore
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import java.io.File

/** The documented BepInEx Proton override, applied only to a reviewed game profile.
 * Never replace a shared or existing per-game DLL list. Keep ownership separate
 * from the installation receipt so restoring cannot remove a pre-existing value. */
internal object UnityLoaderProfile {
    internal const val KEY = "WINEDLLOVERRIDES"
    internal const val VALUE = "winhttp.dll=n,b"

    internal fun next(config: GameEnvironment.Config, scope: String, restoring: Boolean): GameEnvironment.Config {
        require(scope.isNotEmpty() && GameEnvironment.validScope(scope))
        val entries = config.entries(scope)
        if (restoring) {
            require(KEY !in entries || entries[KEY] == VALUE)
            return config.withEntries(scope, entries - KEY)
        }
        require(KEY !in entries && KEY !in config.shared)
        return config.withEntries(scope, entries + (KEY to VALUE))
    }

    private fun prefs(context: Context) = context.getSharedPreferences("ai-xunity-loader-v1", Context.MODE_PRIVATE)
    private fun rootKey(context: Context, root: File): String =
        UnityRelease.sha(UnitySetup.resolve(root, context.filesDir).path.toByteArray(Charsets.UTF_8))

    fun owned(context: Context, root: File, scope: String): Boolean {
        require(scope.isNotEmpty() && GameEnvironment.validScope(scope))
        return prefs(context).getString(scope, null) == rootKey(context, root)
    }

    private fun verifyScope(context: Context, root: File, scope: String) {
        require(scope.isNotEmpty() && GameEnvironment.validScope(scope))
        val id = scope.toLong()
        if (id >= 0x80000000L) {
            val settings = context.getSharedPreferences("session", Context.MODE_PRIVATE)
            require(settings.all.filter { it.key.startsWith("addedAppId:") &&
                (it.value as? Long)?.and(0xffffffffL) == id }.keys == setOf("addedAppId:${root.path}"))
            require(!AddedGames.hasSteamOverride(context, id))
            require(!SessionPrefs.addedGameLaunch(context, root.path).contains(KEY, ignoreCase = true))
        } else {
            // Existing custom launch options are not overwritten by the app.
            val options = requireNotNull(SteamLaunchOptions.current(context, id.toInt()))
            require(!options.contains(KEY, ignoreCase = true))
        }
    }

    fun apply(context: Context, root: File, scope: String, restoring: Boolean) = synchronized(SessionState.startLock) {
        check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE, SessionPhase.FAILED))
        synchronized(GameEnvironmentStore) {
            val identity = rootKey(context, root)
            val prefs = prefs(context)
            val owner = prefs.getString(scope, null)
            require(if (restoring) owner == identity else owner == null)
            if (!restoring) {
                verifyScope(context, root, scope)
                val plan = UnitySetup.review(root, context.filesDir, UnitySetup.Source.en)
                require(plan.removing && plan.clean && !plan.recovering)
            }
            val original = GameEnvironmentStore.inspect(context)
            val changed = next(original, scope, restoring)
            if (!restoring) check(prefs.edit().putString(scope, identity).commit())
            fun write(config: GameEnvironment.Config) {
                GameEnvironmentStore.save(context, config)
                check(GameEnvironmentStore.inspect(context) == config)
                val expected = config.entries(scope)
                val published = GameEnvironmentStore.publishedEntries(context, scope)
                check(published.containsKey(KEY) == expected.containsKey(KEY) && published[KEY] == expected[KEY])
            }
            try {
                write(changed)
                if (restoring) check(prefs.edit().remove(scope).commit())
            } catch (failure: Exception) {
                try {
                    write(original)
                    // Preserve a recovery record unless the original state was verified.
                    check(if (restoring) prefs.edit().putString(scope, identity).commit()
                        else prefs.edit().remove(scope).commit())
                } catch (rollback: Exception) { if (rollback !== failure) failure.addSuppressed(rollback) }
                throw failure
            }
        }
    }
}
