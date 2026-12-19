package com.droiddeck.launcher.files

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModelTransferTest {
    @get:Rule val temp = TemporaryFolder()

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
}
