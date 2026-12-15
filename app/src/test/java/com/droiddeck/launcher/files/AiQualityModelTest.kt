package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class AiQualityModelTest {
    @Test fun singleDefaultModelHasPinnedIdentity() {
        val model = AiModelCatalog.initial
        assertEquals("nanbeige43", model.template)
        assertEquals(3722832480L, model.size)
        assertEquals("5d89fb9600b8ffa82a5291f13b5f1f7f6a3ff38d1c6158668621fbbff4bfca1c", model.sha)
        assertTrue(model.url.contains("/resolve/fe50591c889c2beeb957f0bc39a9bec23783846f/"))
        assertTrue(model.minRam < OfflineAi.RAM_BUDGET_BYTES)
    }
}
