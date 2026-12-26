package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog.Hint
import com.droiddeck.launcher.session.AppEventLog.ModelFailure
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class InferenceRecoveryTest {
    private val cap = AiWorkerClient.Result(null, 4_000_000_000L, "AI memory budget exceeded or RSS unavailable")
    private val success = AiWorkerClient.Result("답변".toByteArray(), 3_000_000_000L, null)
    private val tooLong = AiWorkerClient.Result(null, 100L, "Input too long; shorten the excerpt")
    private val question = "질문\n--- Context ---\n끝"
    private val history = "사용자: " + "a".repeat(330) + "\nAI: " + "b".repeat(330) + "\n사용자: 최근 질문"
    private val sizes = mutableListOf<Int>()
    private val retries = mutableListOf<Hint>()

    private fun runRequest(
        chat: Boolean = true, previous: String = history, ram: Long = 2_100_000_000L,
        checkpoint: () -> Unit = {}, worker: (String) -> AiWorkerClient.Result
    ) = OfflineAi.generateWithinBudget(
        OfflineAi.contextSchedule(4_200_000_000L, chat, false), chat, chat,
        input = { size, omit ->
            if (chat) OfflineAi.prompt(question, if (omit) "" else OfflineAi.generalConversationHistory(previous, size),
                chat = true, answerOnly = true).toByteArray()
            else OfflineAi.prompt("번역", "Wait {name} %d", translation = true).toByteArray()
        }, checkpoint = checkpoint, currentRam = { ram }, onRetry = { retries.add(it) }
    ) { bytes, size ->
        sizes.add(size)
        val text = bytes.decodeToString()
        assertTrue(text.contains(if (chat) question else "Wait {name} %d"))
        worker(text)
    }

    @Test fun hanpaDoesNotReplayIdenticalInputAfterBudgetFailure() {
        val error = assertThrows(ModelFailure::class.java) { runRequest(chat = false) { cap } }
        assertEquals(Hint.BUDGET, error.reason)
        assertEquals(listOf(4096), sizes)
        assertTrue(retries.isEmpty())
    }

    @Test fun compactRetryUsesCurrentMemoryAndRetainsQuestionAndNewestTurn() {
        val answer = runRequest {
            assertTrue(it.contains("최근 질문"))
            if (sizes.size == 1) cap else success
        }
        assertEquals("답변", answer)
        assertEquals(listOf(4096, 1024), sizes)
        assertEquals(listOf(Hint.BUDGET), retries)
    }

    @Test fun skipUnchangedMiddlePromptAndNeverChainRecovery() {
        val error = assertThrows(ModelFailure::class.java) {
            runRequest(ram = 4_000_000_000L) {
                if (sizes.size == 1) throw ModelFailure(Hint.WORKER_LOW_MEMORY)
                tooLong
            }
        }
        assertEquals(Hint.ENGINE_INPUT, error.reason)
        assertEquals(listOf(4096, 1024), sizes)
        assertEquals(listOf(Hint.WORKER_LOW_MEMORY), retries)
    }

    @Test fun inputRecoveryDropsOnlyHistoryAndReportsIt() {
        val result = runRequest {
            if (sizes.size == 1) tooLong else {
                assertFalse(it.contains("최근 질문"))
                success
            }
        }
        assertTrue(result.startsWith("답변"))
        assertTrue(result.contains("이전 대화"))
        assertEquals(listOf(4096, 1024), sizes)
        assertEquals(listOf(Hint.ENGINE_INPUT), retries)
    }

    @Test fun noHistoryRetryStillEnforcesCapAndCannotRestartAgain() {
        val error = assertThrows(ModelFailure::class.java) {
            runRequest {
                if (sizes.size == 1) tooLong else {
                    assertFalse(it.contains("최근 질문"))
                    cap
                }
            }
        }
        assertEquals(Hint.BUDGET, error.reason)
        assertEquals(listOf(4096, 1024), sizes)
        assertEquals(listOf(Hint.ENGINE_INPUT), retries)
    }

    @Test fun noReplayOnUnchangedPromptInsufficientRamOrAmbiguousFailures() {
        for (action in listOf<() -> String>(
            { runRequest(previous = "") { cap } },
            { runRequest(ram = 0) { cap } },
            { runRequest(ram = 0) { throw ModelFailure(Hint.WORKER_LOW_MEMORY) } },
            { runRequest { throw ModelFailure(Hint.WORKER_STOP) } },
            { runRequest { throw ModelFailure(Hint.WORKER_DIED) } },
            { runRequest { cap.copy(peakRss = 0) } },
            { runRequest { cap.copy(error = "Offline inference deadline elapsed") } },
            { runRequest { success.copy(peakRss = cap.peakRss) } }
        )) {
            sizes.clear()
            assertThrows(ModelFailure::class.java) { action() }
            assertEquals(listOf(4096), sizes)
            assertTrue(retries.isEmpty())
        }
    }

    @Test fun gameStartDuringRecoveryPreventsSecondBinding() {
        assertThrows(CancellationException::class.java) {
            val epoch = AiGameGate.epoch()
            runRequest(checkpoint = {
                if (retries.isNotEmpty()) AiGameGate.cancelForGame()
                AiGameGate.check(epoch)
            }) { cap }
        }
        assertEquals(listOf(4096), sizes)
    }
}
