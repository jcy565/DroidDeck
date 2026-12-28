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
    @Test fun observedIntegrityReportsRealBytesAndOnlyVerifiedHashReaches100() {
        val context = RuntimeEnvironment.getApplication()
        val bytes = ByteArray(2 * 1024 * 1024 + 17) { (it % 233).toByte() }
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val model = AiModelCatalog.initial.copy(sha = sha, size = bytes.size.toLong())
        val dir = File(context.noBackupFilesDir,"offline-ai").apply { mkdirs() }
        val file = File(dir,"$sha.gguf").apply { writeBytes(bytes) }
        val counts = mutableListOf<Long>()
        assertEquals(file,HighQualityAiModel.verifiedFileObserved(context,model,{},{ counts.add(it) }))
        assertEquals(0L,counts.first())
        assertEquals(100L,counts.last())
        assertTrue(counts.any { it in 1L..98L } && counts.zipWithNext().all { (a,b) -> a < b })
        counts.clear()
        assertEquals(file,HighQualityAiModel.verifiedFileObserved(context,model,{},{ counts.add(it) }))
        assertTrue(counts.isEmpty()) // validated stamp was reused, no invented work
        val stamp = file.lastModified()
        file.writeBytes(bytes.copyOf().apply { this[0] = 42 })
        assertTrue(file.setLastModified(stamp + 5000L))
        assertNull(HighQualityAiModel.verifiedFileObserved(context,model,{},{ counts.add(it) }))
        assertTrue(counts.isNotEmpty() && counts.last() < 100L)
    }
    @Test fun unusedModelDeletionRequiresReservationAndNeverDeletesSelectedOrUnrelatedFiles() {
        val context = RuntimeEnvironment.getApplication()
        val root = File(context.noBackupFilesDir,"offline-ai").apply { mkdirs() }
        val active = AiModelCatalog.selected(context).sha
        val inactive = if (active == AiModelCatalog.light.sha) AiModelCatalog.initial.sha else AiModelCatalog.light.sha
        val activeFile = File(root,"$active.gguf").apply { writeText("active model") }
        val other = File(root,"${"a".repeat(64)}.gguf").apply { writeText("other model") }
        val old = File(root,"$inactive.gguf").apply { writeText("unused model") }
        val part = File(root,"$inactive.part").apply { writeText("partial bytes") }
        val etag = File(root,"$inactive.etag").apply { writeText("etag") }
        val unknown = File(root,"unrelated.txt").apply { writeText("unrelated") }
        val inventory=HighQualityAiModel.storedModels(context)
        assertEquals(setOf(active,inactive,"a".repeat(64)),inventory.map { it.sha }.toSet())
        assertEquals(old.length()+part.length()+etag.length(),inventory.single { it.sha == inactive }.bytes)
        assertThrows(IllegalStateException::class.java) { HighQualityAiModel.deleteUnused(context,inactive) }
        val ticket="delete-unused-model-test"
        assertTrue(LocalAiSlot.reserve(ticket))
        try {
            LocalAiSlot.attach(ticket,Thread.currentThread())
            assertThrows(IllegalArgumentException::class.java) { HighQualityAiModel.deleteUnused(context,active) }
            assertThrows(IllegalArgumentException::class.java) { HighQualityAiModel.deleteUnused(context,"../unrelated") }
            assertTrue(old.exists())
            assertTrue(HighQualityAiModel.deleteUnused(context,inactive)>0)
            assertFalse(old.exists())
            assertFalse(part.exists())
            assertFalse(etag.exists())
            assertEquals("active model",activeFile.readText())
            assertEquals("other model",other.readText())
            assertEquals("unrelated",unknown.readText())
        } finally { LocalAiSlot.release(ticket) }
    }

}
