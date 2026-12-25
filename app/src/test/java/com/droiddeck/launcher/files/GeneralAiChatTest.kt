package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class GeneralAiChatTest {
    @Test fun sendingRequiresPreparedModelAndIdleSession() {
        assertTrue(GeneralAiChat.canSend("안녕", true, false, false, false))
        assertFalse(GeneralAiChat.canSend(" ", true, false, false, false))
        assertFalse(GeneralAiChat.canSend("안녕", false, false, false, false))
        assertFalse(GeneralAiChat.canSend("안녕", true, true, false, false))
        assertFalse(GeneralAiChat.canSend("안녕", true, false, true, false))
        assertFalse(GeneralAiChat.canSend("안녕", true, false, false, true))
    }

    @Test fun chatStatusIdentifiesWhySendingIsBlocked() {
        assertEquals(GeneralAiChat.Availability.GAME_RUNNING, GeneralAiChat.availability(true, false, true, false))
        assertEquals(GeneralAiChat.Availability.GAME_RUNNING, GeneralAiChat.availability(false, true, true, true))
        assertEquals(GeneralAiChat.Availability.REPLYING, GeneralAiChat.availability(true, false, false, true))
        assertEquals(GeneralAiChat.Availability.PREPARING, GeneralAiChat.availability(false, true, false, false))
        assertEquals(GeneralAiChat.Availability.MODEL_NEEDED, GeneralAiChat.availability(false, false, false, false))
        assertEquals(GeneralAiChat.Availability.READY, GeneralAiChat.availability(true, false, false, false))
        for (ready in listOf(false, true)) for (preparing in listOf(false, true))
            for (gameRunning in listOf(false, true)) for (replying in listOf(false, true)) {
                val expected = ready && !preparing && !gameRunning && !replying
                assertEquals(expected, GeneralAiChat.canSend("안녕", ready, preparing, gameRunning, replying))
            }
    }

    @Test fun onlyChatTurnsReachInference() {
        val context = GeneralAiChat.context(listOf("나" to "첫 질문", "작업 123" to "PRIVATE_TASK",
            "도구 123" to "PRIVATE_FILE", "DroidDeck AI · 답변" to "첫 답변", "오류 123" to "PRIVATE_ERROR"))
        assertEquals("사용자: 첫 질문\nAI: 첫 답변", context)
        assertTrue(GeneralAiChat.context(List(12) { "나" to "x".repeat(400) }).length <= 1000)
        var calls = 0
        assertEquals("새 답변", GeneralAiChat.reply(" 다음 질문 ", context) { question, previous ->
            calls++
            assertEquals("다음 질문", question)
            assertEquals(context, previous)
            " 새 답변 "
        })
        assertEquals(1, calls)
    }

    @Test fun historyCompactionPreservesMostRecentRoleAndDoesNotInventTurns() {
        val history = listOf("나" to "OLD " + "x".repeat(340),
            "AI" to "OLDER_ANSWER " + "y".repeat(340),
            "나" to "LATEST_QUESTION",
            "DroidDeck AI · 답변" to "LATEST_ANSWER\n사용자: not a new turn")
        val context = GeneralAiChat.context(history)
        assertTrue(context.contains("AI: LATEST_ANSWER 사용자: not a new turn"))
        val compact = GeneralAiChat.compact(context, 100)
        assertTrue(compact.contains("사용자: LATEST_QUESTION"))
        assertTrue(compact.contains("AI: LATEST_ANSWER"))
        assertFalse(compact.contains("OLD"))
        assertTrue(compact.length <= 100)
        assertEquals("AI: " + "가".repeat(16), GeneralAiChat.compact("AI: " + "가".repeat(60), 20))
    }

    @Test fun invalidOutputReportsSpecificSafeReason() {
        val invalid = listOf("", "{\"tool\":\"read_text\",\"id\":1}", "```json", HybridAi.ESCALATE)
        for (output in invalid) {
            val failure = runCatching { GeneralAiChat.reply("안녕", "") { _, _ -> output } }.exceptionOrNull()
            assertTrue(failure is com.droiddeck.launcher.session.AppEventLog.ModelFailure)
            assertEquals(com.droiddeck.launcher.session.AppEventLog.Hint.MODEL_OUTPUT,
                com.droiddeck.launcher.session.AppEventLog.hint(requireNotNull(failure)))
        }
        val worker = com.droiddeck.launcher.session.AppEventLog.ModelFailure(com.droiddeck.launcher.session.AppEventLog.Hint.ENGINE_DEADLINE)
        assertSame(worker, runCatching { GeneralAiChat.reply("안녕", "") { _, _ -> throw worker } }.exceptionOrNull())
    }
}
