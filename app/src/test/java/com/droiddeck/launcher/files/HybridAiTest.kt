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

    @Test fun subscriptionBeforeFreeRouter() {
        val answer = HybridAi.analyze("한글 패치 제작", "", true,
            local = { "local" },
            external = { throw AssertionError("free fallback must not run") },
            chatGpt = { "plan response" }, freeAllowed = true)
        assertEquals("ChatGPT 구독", answer.source)
    }

    @Test fun planFailureOnlyFallsBackWithFreeConsent() {
        val answer = HybridAi.analyze("한글 패치 제작", "", true,
            local = { "partial" },
            external = { throw AssertionError("no free consent") },
            chatGpt = { error("HTTP 429") }, freeAllowed = false)
        assertEquals("내장 AI", answer.source)
        assertTrue(answer.needsHelp)
    }

    @Test fun planFailureCanUseFreeRouter() {
        val answer = HybridAi.analyze("한글 패치 제작", "", true,
            local = { "local" }, external = { "free result" },
            chatGpt = { error("HTTP 429") }, freeAllowed = true)
        assertEquals("외부 무료 AI", answer.source)
    }

    @Test fun noConsentNeverCallsSubscription() {
        val answer = HybridAi.analyze("한글 패치 제작", "", false,
            local = { "local" }, external = { throw AssertionError("no consent") },
            chatGpt = { throw AssertionError("no consent") })
        assertEquals("내장 AI", answer.source)
    }

    @Test fun oauthPkceMatchesRfc7636() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            ChatGptPlanAi.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test fun planScopeMustBeExplicit() {
        assertTrue(ChatGptPlanAi.planGranted("openid resource.invoke chatgpt.tokens.use.direct"))
        assertFalse(ChatGptPlanAi.planGranted("openid resource.invoke"))
        assertFalse(ChatGptPlanAi.planGranted("chatgpt.tokens.use.direct"))
    }
}
