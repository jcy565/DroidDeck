package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class AiQualityModelTest {
    @Test fun primaryModelIsPinnedNineB() {
        val model = AiModelCatalog.initial
        assertEquals("Qwen3.5 9B Q3_K_M", model.name)
        assertEquals(4673643680L, model.size)
        assertEquals(6000000000L, model.minRam)
        assertEquals("186f5a8ea7a113615b9f7c2cffbe229239ee499caa3f28f2e874ab46cfd33c29", model.sha)
        assertTrue(model.url.contains("/resolve/12882f50993b7c39f492f9749ea30bd37d7d959b/"))
        assertEquals("qwen35", model.template)
    }

    @Test fun fallbackProfilesHaveSmallerMemoryRequirements() {
        assertTrue(AiModelCatalog.initial.minRam > AiModelCatalog.standard.minRam)
        assertTrue(AiModelCatalog.standard.minRam > AiModelCatalog.balanced.minRam)
        assertEquals(3, listOf(AiModelCatalog.initial, AiModelCatalog.standard, AiModelCatalog.balanced).distinctBy { it.sha }.size)
    }
}
