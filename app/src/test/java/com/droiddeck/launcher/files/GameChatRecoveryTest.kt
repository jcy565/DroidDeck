package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class GameChatRecoveryTest {
    @Test fun failedReadOnlyReplyNeverBecomesASuccessfulTurnOrToolRequest() {
        val invalid = listOf("", """{"tool":"read_text","id":1}""", "```json\n{}\n```", HybridAi.ESCALATE)
        for (output in invalid) {
            val failure = assertThrows(AppEventLog.ModelFailure::class.java) {
                GameAgent.run(null,"game",{}, {},answerOnly = { output }) { error("no tool inference") }
            }
            assertEquals(AppEventLog.Hint.MODEL_OUTPUT,failure.reason)
        }
    }

    @Test fun interruptedReplyPropagatesCancellationAndRequiresExplicitRetry() {
        var calls = 0
        var cancelled = false
        fun ask() = GameAgent.run(null,"game",{ if (cancelled) throw CancellationException() },{},
            answerOnly = { calls++; cancelled = calls == 1; "응답" }) { error("no tool inference") }
        assertThrows(CancellationException::class.java) { ask() }
        assertEquals(1,calls)
        cancelled = false
        assertEquals("응답",ask().text)
        assertEquals(2,calls)
    }

    @Test fun workerFailureKeepsSpecificCodeAndDoesNotRepeatInference() {
        var calls = 0
        fun ask() = GameAgent.run(null,"game",{}, {}, answerOnly = {
            if (++calls == 1) throw AppEventLog.ModelFailure(AppEventLog.Hint.WORKER_LOW_MEMORY)
            "다시 받은 답변"
        }) { error("unexpected tool inference") }
        val failure = assertThrows(AppEventLog.ModelFailure::class.java) { ask() }
        val hint = GeneralAiChat.failureHint(IllegalStateException(failure)) { error("must not mask worker exit") }
        assertEquals("DD-CHAT-REPLY-WORKER_LOW_MEMORY", AppEventLog.errorCode(
            AppEventLog.Work.CHAT,AppEventLog.Step.REPLY,AppEventLog.Result.FAILED,hint))
        assertEquals(1,calls)
        assertEquals("다시 받은 답변",ask().text)
        assertEquals(2,calls)
        assertEquals(AppEventLog.Hint.NO_MODEL,GeneralAiChat.failureHint(IllegalStateException()) { false })
        assertEquals(AppEventLog.Hint.UNKNOWN,GeneralAiChat.failureHint(IllegalStateException()) { true })
    }

    @Test fun validGameToolStillRequiresReviewAndDoesNotChangeFiles() {
        val root = java.nio.file.Files.createTempDirectory("game-chat").toFile()
        val file = root.resolve("strings.json")
        try {
            val original = """{"play":"Start"}"""
            file.writeText(original)
            val review = GameAgent.run(root,"game",{}, {},answerOnly = { error("unexpected fallback") }) {
                """{"tool":"propose_translation","id":1}"""
            }
            assertEquals("propose_translation",review.review)
            assertEquals(file.name,review.path)
            assertEquals(original,file.readText())
        } finally {
            file.delete()
            root.delete()
        }
    }

    @Test fun failedAttemptsDoNotDisplaceConversationOrUndoEvidence() {
        val history = listOf("적용 완료 abcdef12" to "검증됨","나" to "지난 질문","DroidDeck AI · 답변" to "지난 답변")
        val failure = listOf("작업 abcd" to "대기","도구 abcd" to "환경 확인",
            "오류 abcd" to "메모리 부족","중지 abcd" to "취소")
        val before = GameAgent.previousContext(history)
        assertTrue(before.contains("지난 답변") && before.contains("최근 검증 결과"))
        assertEquals(before,GameAgent.previousContext(history + failure + failure))
    }
}
