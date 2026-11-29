package com.droiddeck.launcher.session

import android.content.Context
import android.util.Log
import com.droiddeck.launcher.runtime.LinuxRuntime
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE

object LogMigration {
    private const val TAG = "LogMigration"
    private const val MARKER = ".moved-from-downloads"

    @Synchronized
    fun run(context: Context) {
        val target = LinuxRuntime.logDir(context).apply { mkdirs() }
        if (!Files.isDirectory(target.toPath(), NOFOLLOW_LINKS)) return
        val marker = File(target, MARKER)
        if (Files.exists(marker.toPath(), NOFOLLOW_LINKS)) return
        val legacy = LinuxRuntime.legacyLogDir()
        if (Files.notExists(legacy.toPath(), NOFOLLOW_LINKS)) return
        if (!Files.isDirectory(legacy.toPath(), NOFOLLOW_LINKS)) return
        val items = legacy.listFiles()
        if (items == null) { Log.w(TAG, "Legacy logs cannot be listed; left in place"); return }
        var moved = 0
        var retained = 0
        val movedFolders = ArrayList<File>()
        for (f in items) {
            if (Files.isSymbolicLink(f.toPath())) continue
            val regular = Files.isRegularFile(f.toPath(), NOFOLLOW_LINKS)
            val isLog = SessionPaths.isSessionFolder(f) ||
                (Files.isDirectory(f.toPath(), NOFOLLOW_LINKS) && f.name == SessionPaths.TOOLS_DIR) ||
                (regular && f.name.endsWith(".log"))
            if (!isLog) continue
            val destinationParent = if (regular) File(target, SessionPaths.TOOLS_DIR) else target
            if (!destinationParent.exists()) destinationParent.mkdir()
            val dest = File(destinationParent, f.name)
            if (moveIfVacant(f, dest)) {
                moved++
                if (SessionPaths.isSessionFolder(dest)) movedFolders.add(dest)
            } else {
                retained++
            }
        }
        SessionArtifacts.unmarkMoved(movedFolders)
        // Leave conflicted or cross-filesystem logs at the legacy location.
        // The marker records the one-time migration attempt, not a complete move.
        try {
            Files.write(marker.toPath(), "moved $moved item(s); retained $retained item(s)\n".toByteArray(),
                CREATE_NEW, WRITE)
        } catch (e: Exception) { Log.w(TAG, "Could not mark log migration", e) }
        if (moved > 0 || retained > 0) Log.i(TAG, "Log migration: moved $moved, retained $retained")
    }

    // No destructive recursive copy fallback, and never merge an existing destination.
    internal fun moveIfVacant(src: File, dest: File): Boolean {
        val from = src.toPath()
        val to = dest.toPath()
        val parent = to.toAbsolutePath().parent ?: return false
        return try {
            if (!Files.isDirectory(parent, NOFOLLOW_LINKS) ||
                !(Files.isRegularFile(from, NOFOLLOW_LINKS) || Files.isDirectory(from, NOFOLLOW_LINKS)) ||
                !Files.notExists(to, NOFOLLOW_LINKS) ||
                Files.getFileStore(from) != Files.getFileStore(parent)) return false
            Files.move(from, to)
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: UnsupportedOperationException) {
            false
        }
    }
}
