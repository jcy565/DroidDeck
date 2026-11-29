package com.droiddeck.launcher.session

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/** Local log traversal must not follow symbolic links. */
internal object SessionLogTree {
    fun isDirectory(folder: File): Boolean =
        Files.isDirectory(folder.toPath(), NOFOLLOW_LINKS)

    data class Stats(val sizeBytes: Long, val modifiedAt: Long)

    fun stats(folder: File): Stats {
        if (!isDirectory(folder)) return Stats(0L, 0L)
        var size = 0L
        var modified = 0L
        try {
            Files.walkFileTree(folder.toPath(), object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (dir == folder.toPath()) modified = attrs.lastModifiedTime().toMillis()
                    return FileVisitResult.CONTINUE
                }

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isRegularFile) {
                        size = if (Long.MAX_VALUE - size < attrs.size()) Long.MAX_VALUE else size + attrs.size()
                        modified = maxOf(modified, attrs.lastModifiedTime().toMillis())
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult =
                    FileVisitResult.CONTINUE

                override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult =
                    FileVisitResult.CONTINUE
            })
        } catch (_: IOException) {
            // Preserve available statistics if the selected directory cannot be fully listed.
        } catch (_: SecurityException) {
            // A failed inspection never authorizes reading a different path.
        }
        return Stats(size, modified)
    }

    fun delete(folder: File): Boolean {
        val root = folder.toPath()
        return try {
            if (!isDirectory(folder)) return false
            // walkFileTree does not follow symbolic links unless FOLLOW_LINKS is supplied.
            Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (file == root) throw IOException("Session root changed during deletion")
                    Files.delete(file)
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                    if (exc != null) throw exc
                    Files.delete(dir)
                    return FileVisitResult.CONTINUE
                }
            })
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
