package com.droiddeck.launcher.update

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TransferFileTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun failureOrCancellationLeavesOnlyExistingUpdateAndRetryPublishesVerifiedBytes() {
        val old = temp.newFile("signed-existing.apk").apply { writeText("old") }
        for (error in listOf(java.io.IOException(), java.util.concurrent.CancellationException(), SecurityException())) {
            val failure = runCatching {
                TransferFile.stage<Unit>(temp.root) {
                    it.writeText("partial")
                    assertTrue(it.name.endsWith(".part.apk"))
                    throw error
                }
            }
            assertSame(error, failure.exceptionOrNull())
            assertEquals(listOf(old), temp.root.listFiles()!!.toList())
        }
        val (file, result) = TransferFile.stage(temp.root) {
            it.writeText("complete")
            it.readText()
        }
        assertEquals("complete",result)
        assertEquals(result,file.readText())
        assertFalse(file.name.endsWith(".part.apk"))
        assertEquals("old",old.readText())
        assertEquals(2,temp.root.listFiles()!!.size)
    }
}
