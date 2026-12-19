package com.droiddeck.launcher.files

import java.io.File
import java.security.MessageDigest

/** Completed staging files are never considered installed before size and SHA verification. */
internal fun recoverCompleteModelPart(
    part: File,
    length: Long,
    expectedSha: String,
    checkActive: () -> Unit = {},
): Boolean {
    if (!part.isFile || length <= 0 || part.length() != length) return false
    val md = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(1024 * 1024)
    var bytes = 0L
    part.inputStream().buffered().use { input ->
        while (true) {
            checkActive()
            val n = input.read(buffer)
            if (n < 0) break
            if (n.toLong() > length - bytes) return false
            bytes += n
            md.update(buffer, 0, n)
        }
    }
    checkActive()
    return bytes == length && md.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == expectedSha
}
