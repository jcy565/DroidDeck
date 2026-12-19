package com.droiddeck.launcher.files

import android.app.Application
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AiModelRetentionTest {
    @Test fun verifiedInstallationStatusPreservesPreviousModelAndRejectsTamperedCurrentFile() {
        val context = RuntimeEnvironment.getApplication()
        val currentBytes = byteArrayOf(3, 20, 42)
        val sha = MessageDigest.getInstance("SHA-256").digest(currentBytes)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val candidate = AiModelCatalog.initial.copy(sha = sha, size = currentBytes.size.toLong())
        val root = File(context.noBackupFilesDir, "offline-ai").apply { mkdirs() }
        val current = File(root, "${sha}.gguf")
        val previousBytes = byteArrayOf(11, 5, 9)
        val previousSha = MessageDigest.getInstance("SHA-256").digest(previousBytes)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val previous = File(root, "${previousSha}.gguf").apply { writeBytes(previousBytes) }
        current.writeBytes(currentBytes)
        assertNull(HighQualityAiModel.readyFile(context, candidate))
        HighQualityAiModel.markTested(context, candidate, 1)
        assertEquals(current, HighQualityAiModel.readyFile(context, candidate))
        assertArrayEquals(previousBytes, previous.readBytes())
        val stamp = current.lastModified()
        current.writeBytes(byteArrayOf(8, 8, 8))
        assertTrue(current.setLastModified(stamp + 5_000L))
        assertNull(HighQualityAiModel.readyFile(context, candidate))
        assertFalse(HighQualityAiModel.tested(context, candidate))
        assertArrayEquals(previousBytes, previous.readBytes())
    }
}
