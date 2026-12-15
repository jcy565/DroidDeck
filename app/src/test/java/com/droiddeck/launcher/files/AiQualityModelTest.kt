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

    @Test fun officialNanbeigeCandidateHasPinnedIdentity() {
        val model = AiModelCatalog.nanbeige
        assertEquals("nanbeige43", model.template)
        assertEquals(3722832480L, model.size)
        assertEquals("5d89fb9600b8ffa82a5291f13b5f1f7f6a3ff38d1c6158668621fbbff4bfca1c", model.sha)
        assertTrue(model.url.contains("/resolve/fe50591c889c2beeb957f0bc39a9bec23783846f/"))
        assertTrue(model.minRam < OfflineAi.RAM_BUDGET_BYTES)
    }
}
