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

    @Test fun dx12FailureAndBionicNameAreSeparateEvidence() {
        val log = "DroidDeck-Bionic-19.6-r160-Proton\nGPU does not meet minimal requirements. Support for DirectX 12 is required.\n"
        val result = LocalGameAdvisor.diagnose(log)
        assertTrue(result.contains("DX12 장치 요구 사항"))
        assertTrue(result.contains("일반 Proton"))
        assertTrue(result.contains("확정하지 않습니다"))
        assertFalse(LocalGameAdvisor.diagnose("DroidDeck-Bionic ready").contains("일반 Proton"))
        assertFalse(LocalGameAdvisor.diagnose("No available D3D12 adapter found").contains("Bionic"))
        assertTrue(LocalGameAdvisor.diagnose("D3D FeatureLevel 12.0 is required").contains("임의로 강제하지"))
        assertTrue(LocalGameAdvisor.diagnose("Reporting feature level 12_0 without Tiled Resources Tier 2.").contains("성공을 의미하지"))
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
