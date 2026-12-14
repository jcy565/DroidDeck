package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class HybridAiTest {
    @Test fun simpleTaskStaysOffline() {
        val result = HybridAi.analyze("설정 확인", "fps=30", true, { "30 FPS" }, { throw AssertionError("must not call external") })
        assertEquals("내장 AI", result.source)
        assertFalse(result.needsHelp)
    }

    @Test fun escalationRequiresConsent() {
        val result = HybridAi.analyze("분석", "", false, { HybridAi.ESCALATE }, { throw AssertionError("consent required") })
        assertTrue(result.needsHelp)
    }

    @Test fun localFailureEscalatesWhenAllowed() {
        val result = HybridAi.analyze("분석", "", true, { error("local failed") }, { "external answer" })
        assertEquals("외부 무료 AI", result.source)
    }

    @Test fun complexTaskFallsBackOfflineWhenFreeServiceFails() {
        var calls = 0
        val result = HybridAi.analyze("한글 패치 제작", "", true, { "partial" }, { calls++; error("HTTP 429") })
        assertEquals(1, calls)
        assertEquals("partial", result.text)
        assertTrue(result.needsHelp)
    }

    @Test fun complexTaskWithoutConsentUsesLocal() {
        val result = HybridAi.analyze("한글 패치 제작", "", false, { "partial" }, { throw AssertionError("consent required") })
        assertEquals("내장 AI", result.source)
        assertTrue(result.needsHelp)
    }

    @Test fun freeModelIsFixed() {
        assertEquals("openrouter/free", HybridAi.FREE_MODEL)
    }
}
