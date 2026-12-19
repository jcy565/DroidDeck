package com.droiddeck.launcher.session

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTabCrashTest {
    @Test fun supportSummaryKeepsExceptionTypesAndFramesWithoutMessagesOrFileNames() {
        val cause = IllegalArgumentException("PRIVATE_CAUSE")
        val error = IllegalStateException("PRIVATE_GAME_PATH", cause)
        error.stackTrace = arrayOf(
            StackTraceElement("com.droiddeck.launcher.ui.GameDetailKt", "GameDetail", "PRIVATE_FILE", 312)
        )
        val summary = AiTabCrash.summary(error)
        assertTrue(summary.contains("java.lang.IllegalStateException"))
        assertTrue(summary.contains("java.lang.IllegalArgumentException"))
        assertTrue(summary.contains("GameDetailKt.GameDetail:312"))
        assertFalse(summary.contains("PRIVATE"))
        val outside = AiTabCrash.summary(error, aiTab = false)
        assertTrue(outside.contains("세션 외"))
        assertFalse(outside.contains("PRIVATE"))
    }
}
