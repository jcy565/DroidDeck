package com.droiddeck.launcher.session

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/** Local log deletion must not traverse symbolic links. */
internal object SessionLogTree {
    fun isDirectory(folder: File): Boolean =
        Files.isDirectory(folder.toPath(), NOFOLLOW_LINKS)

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
