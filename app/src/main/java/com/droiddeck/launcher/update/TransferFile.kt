package com.droiddeck.launcher.update

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** The single transfer owner publishes only after download, verification and cancellation checks. */
internal object TransferFile {
    fun <T> stage(dir: File, verify: (File) -> T): Pair<File,T> {
        val part = File.createTempFile("transfer-", ".part.apk", dir)
        try {
            val verified = verify(part)
            val final = File(dir, part.name.removeSuffix(".part.apk") + ".apk")
            require(!final.exists())
            Files.move(part.toPath(), final.toPath(), StandardCopyOption.ATOMIC_MOVE)
            return final to verified
        } finally {
            part.delete()
        }
    }
}
