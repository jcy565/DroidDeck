package com.droiddeck.launcher.files

import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CompleteModelPartTest {
    @get:Rule val folder = TemporaryFolder()

    private fun hash(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 255) }

    @Test fun acceptsOnlyCompleteContentWithMatchingDigest() {
        val payload = ByteArray(1024 * 1024 + 31) { it.toByte() }
        val part = folder.newFile().apply { writeBytes(payload) }
        val good = hash(payload)
        assertTrue(recoverCompleteModelPart(part, payload.size.toLong(), good))
        assertFalse(recoverCompleteModelPart(part, payload.size.toLong() + 1, good))
        assertFalse(recoverCompleteModelPart(part, payload.size.toLong() - 1, good))
        assertFalse(recoverCompleteModelPart(part, payload.size.toLong(), "0".repeat(64)))
        assertFalse(recoverCompleteModelPart(File(part.parentFile, "missing"), payload.size.toLong(), good))
    }

    @Test fun verifiesCancellationWithoutRemovingCompletedBytes() {
        val bytes = ByteArray(1024 * 1024 + 5)
        val part = folder.newFile().apply { writeBytes(bytes) }
        var calls = 0
        val result = runCatching {
            recoverCompleteModelPart(part, bytes.size.toLong(), hash(bytes)) {
                if (++calls == 2) throw CancellationException("pause")
            }
        }
        assertTrue(result.exceptionOrNull() is CancellationException)
        assertEquals(bytes.size.toLong(), part.length())
        assertTrue(recoverCompleteModelPart(part, bytes.size.toLong(), hash(bytes)))
    }
}
