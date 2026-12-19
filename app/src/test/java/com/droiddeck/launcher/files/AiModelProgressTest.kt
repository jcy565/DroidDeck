package com.droiddeck.launcher.files

import org.junit.Assert.assertEquals
import org.junit.Test

class AiModelProgressTest {
    @Test fun formatsPercentageAsTextAndSpeedAsADecimal() {
        assertEquals("50% · 100 MiB 남음 · 1.3 MiB/s", aiModelProgressText(50, 209715200, 1.25))
        assertEquals("100% · 0 MiB 남음 · 0.0 MiB/s", aiModelProgressText(100, 209715200, 0.0))
    }
}
