package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class FpsLimitHistoryTest {
    @Test fun originalSurvivesRepeatedChangesIncludingRemoval() {
        assertEquals(60, FpsLimitHistory.nextOriginal(60, 30, -1, -1, false))
        assertEquals(60, FpsLimitHistory.nextOriginal(30, 45, 60, 30, false))
        assertEquals(60, FpsLimitHistory.nextOriginal(45, 0, 60, 45, false))
        assertEquals(60, FpsLimitHistory.restoreTarget(0, 60, 0))
        assertNull(FpsLimitHistory.nextOriginal(0, 60, 60, 0, true))
    }

    @Test fun manualChangeDoesNotRestoreStaleHistory() {
        assertNull(FpsLimitHistory.restoreTarget(90, 60, 30))
        assertEquals(90, FpsLimitHistory.nextOriginal(90, 45, 60, 30, false))
        assertNull(FpsLimitHistory.nextOriginal(30, 60, 60, 30, false))
        assertEquals(0, FpsLimitHistory.restoreTarget(30, 0, 30))
    }

    @Test fun manualControlsCanRemoveButDoNotInventFps() {
        assertTrue(FpsLimitHistory.canChoose(60, 0))
        assertFalse(FpsLimitHistory.canChoose(0, 0))
        assertFalse(FpsLimitHistory.canChoose(60, 59))
        assertNull(FpsLimitHistory.restoreTarget(30, -1, 30))
        assertEquals("제한 없음", FpsLimitHistory.label(0))
    }
}
