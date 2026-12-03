package com.droiddeck.launcher.frontend

import android.content.Context
import android.util.Log
import com.droiddeck.launcher.compatibility.GameplayBudget
import com.droiddeck.launcher.R
import com.droiddeck.launcher.runtime.LinuxRuntime
import com.droiddeck.launcher.session.GameStorage
import com.droiddeck.launcher.session.SteamLibraries
import com.droiddeck.launcher.session.SessionPrefs
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

object GameFileSync {
    private var worker: ScheduledExecutorService? = null
    private fun prefs(context: Context) = context.getSharedPreferences("game_files", Context.MODE_PRIVATE)
    fun folder(context: Context): String? = prefs(context).getString("folder", null)

    @Synchronized fun start(context: Context) {
        if (folder(context) != null) schedule(context, 0)
    }

    private fun schedule(context: Context, initialDelaySeconds: Long) {
        if (worker != null) return
        val app = context.applicationContext
        val executor = Executors.newSingleThreadScheduledExecutor { task ->
            Thread(task, "game-file-sync").apply { isDaemon = true }
        }
        worker = executor
        executor.scheduleWithFixedDelay({
            synchronized(this) {
                if (worker === executor) {
                    runCatching { syncConfigured(app) }.onFailure { Log.w("GameFileSync", "Sync failed: ${it.message}") }
                }
            }
        }, initialDelaySeconds, 30, TimeUnit.SECONDS)
    }

    @Synchronized internal fun syncConfigured(context: Context) {
        val path = folder(context) ?: return
        if (GameplayBudget.allows(GameplayBudget.Work.STORAGE_SCAN)) sync(context, File(path), automatic = true)
    }

    @Synchronized fun enable(context: Context, folder: File) {
        sync(context, folder, automatic = false)
        prefs(context).edit().putString("folder", folder.absolutePath).apply()
        schedule(context, 30)
    }

    @Synchronized fun disable(context: Context) {
        prefs(context).edit().remove("folder").apply()
        worker?.shutdown()
        worker = null
    }

    private fun sync(context: Context, folder: File, automatic: Boolean) {
        check(LinuxRuntime.isInstalled(context)) { context.getString(R.string.game_sync_err_runtime) }
        check(File(SessionPrefs.activeSteamRoot(context), "steamapps").isDirectory) { context.getString(R.string.game_sync_err_steam_library) }
        val storage = GameStorage.effective(context)
        val storageSetting = SessionPrefs.gameStorage(context)
        val previousStorage = prefs(context).getString("storagePath", null)
        if (storageSetting.isEmpty() && prefs(context).getString("storageSetting", null) == storageSetting && previousStorage != null) {
            check(File(previousStorage).isDirectory) { context.getString(R.string.game_sync_err_previous_sd) }
        }
        storage?.let { check(File(it.path).listFiles() != null) { context.getString(R.string.game_sync_err_game_storage) } }
        SteamLibraries.list(context).forEach {
            check(it.host.list() != null) { context.getString(R.string.game_sync_err_game_storage) }
        }
        AddedGames.roots(context).forEach { check(it.host.listFiles() != null) { context.getString(R.string.game_sync_err_added_games) } }
        val games = Library.launchableGames(context, strictRead = true)
        if (automatic && !GameplayBudget.allows(GameplayBudget.Work.STORAGE_SCAN)) return
        GameFiles.sync(context, folder, games)
        prefs(context).edit().putString("storageSetting", storageSetting).putString("storagePath", storage?.path).apply()
    }
}
