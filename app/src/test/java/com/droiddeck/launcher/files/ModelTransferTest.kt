package com.droiddeck.launcher.files

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModelTransferTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun storagePreflightCreditsOwnedStagingForResumeOrRestartButKeepsReserve() {
        val reserve = 128L * 1024 * 1024
        val size = 3L * 1024 * 1024 * 1024
        val part = 2L * 1024 * 1024 * 1024
        val remaining = size - part
        // An invalid/missing ETag requests a fresh download; existing staging
        // can be truncated, so requiring all bytes to be free upfront is wrong.
        assertTrue(HighQualityAiModel.hasTransferSpace(remaining + reserve,size,part))
        assertFalse(HighQualityAiModel.hasTransferSpace(remaining + reserve - 1,size,part))
        assertFalse(HighQualityAiModel.hasTransferSpace(remaining + reserve,size,0))
        // Once truncation actually frees the bytes, recheck real free space.
        assertTrue(HighQualityAiModel.hasTransferSpace(size + reserve,size,0))
        assertFalse(HighQualityAiModel.hasTransferSpace(size + reserve - 1,size,0))
        assertTrue(HighQualityAiModel.hasTransferSpace(reserve,size,size))
        assertFalse(HighQualityAiModel.hasTransferSpace(reserve - 1,size,size))
        assertFalse(HighQualityAiModel.hasTransferSpace(-1,size,part))
        assertFalse(HighQualityAiModel.hasTransferSpace(Long.MAX_VALUE,Long.MAX_VALUE,part))
    }

    @Test fun linkedOrNonRegularModelStagingNeverReadsOrOverwritesOtherFiles() {
        val original = "saved game fixture".toByteArray()
        val other = temp.newFile("unrelated-save").apply { writeBytes(original) }
        val staging = temp.root.resolve("model.part")
        val bytes = "new model bytes".toByteArray()
        val sha = digestOf(bytes)
        val length = bytes.size.toLong()
        fun rejected(path: java.io.File, offset: Long) {
            var opened = false
            val failure = runCatching {
                HighQualityAiModel.receivePart(path,offset,length,sha,{ opened = true; bytes.inputStream() },{},{})
            }.exceptionOrNull()
            assertEquals(com.droiddeck.launcher.session.AppEventLog.Hint.MODEL_FILE,
                (failure as com.droiddeck.launcher.session.AppEventLog.ModelFailure).reason)
            assertFalse(opened)
            assertArrayEquals(original,other.readBytes())
        }
        java.nio.file.Files.createSymbolicLink(staging.toPath(),other.toPath())
        rejected(staging,0)
        rejected(staging,4)
        assertFalse(recoverCompleteModelPart(staging,original.size.toLong(),digestOf(original)))
        assertTrue(java.nio.file.Files.isSymbolicLink(staging.toPath()))
        java.nio.file.Files.delete(staging.toPath())
        assertTrue(staging.mkdir())
        rejected(staging,0)
        assertTrue(staging.delete())
        val directory = temp.newFolder("actual")
        val alias = temp.root.resolve("alias")
        java.nio.file.Files.createSymbolicLink(alias.toPath(),directory.toPath())
        val aliasPart = alias.resolve("linked.part")
        rejected(aliasPart,0)
        assertFalse(directory.resolve("linked.part").exists())
        assertTrue(HighQualityAiModel.receivePart(staging,0,length,sha,{ bytes.inputStream() },{},{}))
        assertTrue(recoverCompleteModelPart(staging,length,sha))
        assertArrayEquals(bytes,staging.readBytes())
    }

    @Test fun navigationPauseAndRetryPreserveProgressAndValidateBytes() = runBlocking {
        val owner = ModelTransfer(this)
        val partial = temp.newFile("fixture.part")
        val bytes = "fixture model".toByteArray()
        val digest = digestOf(bytes)
        var started = 0
        var stopped = false
        val screen = launch { owner.state.collect { } }
        val job = requireNotNull(owner.start(false) {
            started++
            partial.writeBytes(bytes.take(5).toByteArray())
            status("38%", progress = true)
            try { awaitCancellation() } finally { stopped = true }
        })
        yield()
        screen.cancelAndJoin()
        assertEquals("38%", owner.state.value.progress)
        assertTrue(job.isActive)
        assertNull(owner.start(true) { started++ })
        assertNull(owner.start(false) { started++ })
        assertEquals(1, started)
        owner.pause()
        job.join()
        assertTrue(stopped)
        assertTrue(owner.state.value.paused)
        assertNull(owner.start(true) { started++ })
        assertEquals(5L, partial.length())
        requireNotNull(owner.start(false) {
            started++
            partial.appendBytes(bytes.drop(partial.length().toInt()).toByteArray())
            assertTrue(recoverCompleteModelPart(partial, bytes.size.toLong(), digest, checkActive = {}))
            status("verified")
        }).join()
        assertEquals("verified", owner.state.value.message)
        assertFalse(owner.state.value.busy)
        assertEquals(2, started)
    }

    @Test fun pauseInsideRealByteLoopThenResumeHashesThePrefixToo() = runBlocking {
        val owner = ModelTransfer(this)
        val bytes = ByteArray(2 * 1024 * 1024) { (it % 251).toByte() }
        val sha = digestOf(bytes)
        val size = bytes.size.toLong()
        val part = temp.newFile("model.part")
        val first = requireNotNull(owner.start(false) {
            val context = currentCoroutineContext()
            HighQualityAiModel.receivePart(part, 0, size, sha, { bytes.inputStream() }, { context.ensureActive() }) {
                status("$it%", progress = true)
                pause()
            }
        })
        first.join()
        assertTrue(first.isCancelled)
        assertEquals("50%", owner.state.value.progress)
        val offset = part.length()
        assertEquals(size / 2, offset)
        val progress = mutableListOf<Int>()
        val suffix = { bytes.inputStream(offset.toInt(), (size - offset).toInt()) }
        requireNotNull(owner.start(false) {
            assertTrue(HighQualityAiModel.receivePart(part, offset, size, sha, suffix, {}, { progress.add(it) }))
        }).join()
        assertEquals(listOf(50, 100), progress)
        assertArrayEquals(bytes, part.readBytes())
        part.writeBytes(ByteArray(offset.toInt()))
        assertFalse(HighQualityAiModel.receivePart(part, offset, size, sha, suffix, {}, {}))
    }

    private fun digestOf(bytes: ByteArray) = java.security.MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }

    @Test fun savedModelIntegrityReportsOnlyRealProgressUntilTheNextStageOrPause() = runBlocking {
        val owner = ModelTransfer(this)
        val next = CompletableDeferred<Unit>()
        val job = requireNotNull(owner.prepare(false, "fixture") {
            verifying(VerificationStep.FILE, 1000L)
            integrityProgress(0L)
            integrityProgress(32L)
            next.await()
            verifying(VerificationStep.PREPARE, 2000L)
            integrityProgress(100L) // late, must not reset current stage
            awaitCancellation()
        })
        job.start()
        yield()
        val file = owner.state.value
        assertEquals(32, file.percent)
        assertEquals(32L, file.log?.entries?.last()?.count)
        assertEquals(WorkStage.INTEGRITY, file.log?.entries?.last()?.stage)
        assertTrue(file.progress.orEmpty().contains("32%"))
        for (invalid in listOf(-1L, 31L, 32L, 101L)) owner.integrityProgress(invalid)
        assertSame(file, owner.state.value)
        owner.integrityProgress(100L)
        assertEquals(100, owner.state.value.percent)
        next.complete(Unit)
        yield()
        assertEquals(VerificationStep.PREPARE, owner.state.value.verification?.step)
        assertNull(owner.state.value.percent)
        assertNull(owner.state.value.progress)
        assertEquals(WorkStage.TEST, owner.state.value.log?.entries?.last()?.stage)
        owner.pause()
        owner.integrityProgress(100L)
        job.join()
        assertEquals(WorkStage.CANCELLED, owner.state.value.log?.entries?.last()?.stage)
    }

    @Test fun verificationContinuesWhileTabIsAbsentWithoutSecondJob() = runBlocking {
        val owner = ModelTransfer(this)
        val next = CompletableDeferred<Unit>()
        val close = CompletableDeferred<Unit>()
        val attached = launch { owner.state.collect { } }
        val job = requireNotNull(owner.start(false) {
            verifying(VerificationStep.NAME, 1000L)
            next.await()
            verifying(VerificationStep.COUNT, 6000L)
            close.await()
            verifying(VerificationStep.EDIT, 9000L)
        })
        yield()
        assertEquals(VerificationStep.NAME, owner.state.value.verification?.step)
        attached.cancelAndJoin()
        next.complete(Unit)
        yield()
        val resumed = requireNotNull(owner.state.value.verification)
        assertEquals(VerificationStep.COUNT, resumed.step)
        assertEquals(1000L, resumed.started)
        assertEquals(6000L, resumed.since)
        assertNull(owner.start(true) { error("duplicate verification") })
        close.complete(Unit)
        job.join()
        assertNull(owner.state.value.verification)
        assertFalse(owner.state.value.busy)
    }
}
