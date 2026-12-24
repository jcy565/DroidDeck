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
        // Device RAM recommendation includes Android and other processes; it is not worker RSS.
        assertEquals(5_500_000_000L, model.minRam)
        assertEquals(4_000_000_000L, OfflineAi.RAM_BUDGET_BYTES)
        assertTrue(model.size < OfflineAi.RAM_BUDGET_BYTES)
    }
}
