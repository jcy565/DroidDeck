package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class CombinedOptimizationTest {
    private val source = "[/Script/Engine.GameUserSettings]\nResolutionSizeX=1920\nResolutionSizeY=1080\nFrameRateLimit=60.000000\n"

    @Test fun combinesResolutionAndFps() {
        val plan = LocalGameAdvisor.optimize(source, "900p 해상도와 30 FPS")
        assertEquals(mapOf("ResolutionSizeX" to "1600", "ResolutionSizeY" to "900", "FrameRateLimit" to "30.000000"),
            plan.changes.associate { it.key to it.after })
    }

    @Test fun fpsOnlyDoesNotReduceResolution() {
        val plan = LocalGameAdvisor.optimize(source, "30 FPS 제한")
        assertEquals(listOf("FrameRateLimit"), plan.changes.map { it.key })
        assertTrue(plan.proposed.contains("ResolutionSizeX=1920"))
    }

    @Test fun preservesUnchangedResolutionAt1080p() {
        val plan = LocalGameAdvisor.optimize(source, "1080p 30 FPS")
        assertEquals(listOf("FrameRateLimit"), plan.changes.map { it.key })
    }

    @Test fun rejectsIncreasingExistingLimit() {
        try { LocalGameAdvisor.optimize(source, "120 FPS"); fail("raised existing limit") }
        catch (_: IllegalArgumentException) {}
    }

    @Test fun rejectsUnknownFrameLimitInsteadOfInventingOne() {
        try { LocalGameAdvisor.optimize("[Render]\nResolution=1920x1080\n", "720p 30 FPS"); fail("unsupported key added") }
        catch (_: IllegalArgumentException) {}
    }
}
