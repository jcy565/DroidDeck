package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class RecentGameLogTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun keepsTheCrashAtTheEndOfLargeMultilingualLogs() {
        val log = folder.newFile("session.log")
        log.writeText("header\n" + "한글".repeat(200000) + "\nVK_ERROR_DEVICE_LOST")
        val excerpt = RecentGameLog.read(log)
        assertTrue(excerpt.toByteArray().size <= 24000)
        assertFalse(excerpt.contains('\uFFFD'))
        assertTrue(RecentGameLog.localExcerpt(excerpt).endsWith("VK_ERROR_DEVICE_LOST"))
        assertTrue(LocalGameAdvisor.diagnose(excerpt).contains("Vulkan"))
    }

    @Test fun doesNotSplitEmojiAtTheModelBoundary() {
        val text = "😀" + "x".repeat(2199)
        assertEquals("x".repeat(2199), RecentGameLog.localExcerpt(text))
    }

    @Test fun rejectsLinksAndUnrelatedFiles() {
        val file = folder.newFile("save.dat")
        val link = folder.root.resolve("alias.log")
        Files.createSymbolicLink(link.toPath(), file.toPath())
        for (unsafe in listOf(file, link)) {
            assertThrows(IllegalArgumentException::class.java) { RecentGameLog.read(unsafe) }
        }
    }
}
