package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog
import com.droiddeck.launcher.session.AppEventLog.Hint
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CancellationException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ModelVerificationTest {
    private fun expect(hint: Hint, action: () -> Unit) {
        val error = requireNotNull(runCatching(action).exceptionOrNull())
        assertEquals(hint, AppEventLog.hint(error))
    }

    @Test fun officialChecksRequireBothVariablesAndOnlyThePriceChange() {
        fun verify(name: String = "시작 {name}", count: String = "저장 실패. %d초 후 다시 시도하세요.",
                   edit: String = """{"section":"game","updates":{"price":"200"}}"""): Long {
            var call = 0L
            return OfflineAi.verifySamples({}) { _, source, translation ->
                val text = when {
                    !translation -> edit
                    "{name}" in source -> name
                    else -> count
                }
                call++
                text to call
            }
        }
        assertEquals(3L, verify())
        expect(Hint.SAMPLE_NAME) { verify(name = "시작") }
        expect(Hint.SAMPLE_COUNT) { verify(count = "저장 실패") }
        expect(Hint.SAMPLE_MOD) { verify(edit = """{"section":"game","updates":{"health":"200"}}""") }
        expect(Hint.SAMPLE_MOD) { verify(edit = """{"section":"game","updates":{"price":"200","health":"51"}}""") }
        expect(Hint.SAMPLE_MOD) { verify(edit = """{"section":"game","updates":{"price":"200"}""") }
        expect(Hint.SAMPLE_MOD) { verify(edit = """{"section":"game","updates":{"price":"200"}} extra""") }
        val cancel = CancellationException()
        assertSame(cancel, runCatching {
            OfflineAi.verifySamples({ throw cancel }) { _, _, _ -> error("cancelled") }
        }.exceptionOrNull())
    }

    @Test fun editSamplePreservesOtherKeysAndEveryLineEnding() {
        val original = "[game]\nprice=100\nhealth=50\n"
        val proposal = """{"section":"game","updates":{"price":"200","health":"50"}}"""
        val preview = ModStudio.parse("test.ini", original, proposal).preview
        assertEquals(original, preview.original)
        assertEquals("[game]\nprice=200\nhealth=50\n", preview.proposed)
        assertEquals(listOf(GameConfigPreview.Change("price", "100", "200")), preview.changes)
    }

    @Test fun compactChatStartsWithLessContextUnderMemoryPressure() {
        assertEquals(listOf(1024), OfflineAi.contextSchedule(2_150_000_000L, true, false))
        assertEquals(listOf(2048,1024), OfflineAi.contextSchedule(3_050_000_000L, true, false))
        assertEquals(listOf(4096,2048,1024), OfflineAi.contextSchedule(4_000_000_000L, true, false))
        assertEquals(listOf(4096,2048,1024), OfflineAi.contextSchedule(2_150_000_000L, false, false))
        assertEquals(listOf(1024), OfflineAi.contextSchedule(3_050_000_000L, false, true))
        assertEquals(4_000_000_000L, OfflineAi.RAM_BUDGET_BYTES)
    }

    @Test fun afterIntegrityReadFreshRamControlsContextAndRejectsLowMemoryBeforeWorker() {
        var ram = 4_000_000_000L
        var checkpoints = 0
        fun schedule() = OfflineAi.freshContextSchedule({ checkpoints++ }, { ram }, true, false)
        assertEquals(listOf(4096,2048,1024), schedule())
        ram = 2_150_000_000L
        assertEquals(listOf(1024), schedule())
        ram = 0L // Android low-memory condition is represented as zero.
        expect(Hint.MEMORY) { schedule() }
        ram = (1L shl 30) - 1
        expect(Hint.MEMORY) { schedule() }
        ram = 1L shl 30
        assertEquals(listOf(1024), schedule())
        assertEquals(5, checkpoints)
        val cancelled = CancellationException()
        assertSame(cancelled, runCatching {
            OfflineAi.freshContextSchedule({ throw cancelled }, { error("RAM read after cancellation") }, true, false)
        }.exceptionOrNull())
    }

    @Test fun workerRepliesKeepStrictRssAndNeverLogProviderText() {
        fun reply(peak: Long, error: String? = null) = OfflineAi.checkedReply(
            AiWorkerClient.Result("fixture".toByteArray(), peak, error))
        assertEquals("fixture", reply(OfflineAi.RAM_BUDGET_BYTES - 1))
        expect(Hint.PEAK) { reply(0) }
        expect(Hint.BUDGET) { reply(OfflineAi.RAM_BUDGET_BYTES) }
        expect(Hint.NATIVE) { reply(0, "AI native library unavailable") }
        val failure = requireNotNull(runCatching { reply(0, "PRIVATE_FIXTURE") }.exceptionOrNull())
        assertEquals(Hint.INFERENCE, AppEventLog.hint(failure))
        val ctx = RuntimeEnvironment.getApplication()
        AppEventLog.record(ctx, AppEventLog.Work.MODEL, AppEventLog.Step.VERIFY,
            AppEventLog.Result.FAILED, AppEventLog.hint(failure))
        val log = requireNotNull(AppEventLog.read(ctx))
        assertTrue(log.contains(Hint.INFERENCE.title))
        assertFalse(log.contains("PRIVATE_FIXTURE"))
        assertEquals(Hint.UNKNOWN, AppEventLog.hint(IllegalStateException("PRIVATE_FIXTURE")))
        assertEquals(Hint.TRANSFER, AppEventLog.hint(java.io.IOException()))
        expect(Hint.MODEL_SAVE) { AppEventLog.modelCheck(Hint.MODEL_SAVE) { error("PRIVATE_FIXTURE") } }
    }

    @Test fun sampleStagesAndStopBoundaries() {
        val seen = mutableListOf<VerificationStep>()
        val cancelled = CancellationException()
        val failure = runCatching {
            OfflineAi.verifySamples({ if (seen.size == 1) throw cancelled }, { seen.add(it) }) { _, _, _ ->
                "시작 {name}" to 1024L
            }
        }.exceptionOrNull()
        assertSame(cancelled, failure)
        assertEquals(listOf(VerificationStep.NAME), seen)
        val state = VerificationProgress(VerificationStep.COUNT, 1000L, 4500L)
        assertEquals("2/3 · 숫자 변수 번역 · 이번 단계 2초 · 전체 5초", state.label(6600L))
    }

    @Test fun verifiedProgressExtendsOnlyTheActiveSampleUntilHardLimit() {
        val deadline = VerificationDeadline(210_000L, 630_000L, 0L)
        assertFalse(deadline.observe(WorkStage.LOAD, 30L, 90_000L))
        assertTrue(deadline.observe(WorkStage.INPUT, null, 180_000L))
        assertTrue(deadline.observe(WorkStage.CONTEXT, null, 190_000L))
        assertTrue(deadline.observe(WorkStage.PROMPT, 32L, 250_000L))
        assertFalse(deadline.observe(WorkStage.PROMPT, 32L, 350_000L))
        assertFalse(deadline.observe(WorkStage.CONTEXT, null, 360_000L))
        assertFalse(deadline.observe(WorkStage.GENERATE, 385L, 400_000L))
        assertTrue(deadline.observe(WorkStage.GENERATE, 0L, 420_000L))
        assertTrue(deadline.observe(WorkStage.GENERATE, 10L, 620_000L))
        assertFalse(deadline.expired(629_999L))
        assertTrue(deadline.expired(630_000L))
        assertFalse(deadline.observe(WorkStage.GENERATE, 11L, 630_000L))
        val stalled = VerificationDeadline(210_000L, 630_000L, 0L)
        assertTrue(stalled.observe(WorkStage.PROMPT, 32L, 100_000L))
        assertFalse(stalled.observe(WorkStage.PROMPT, 32L, 309_999L))
        assertTrue(stalled.expired(310_000L))
        assertFalse(stalled.observe(WorkStage.PROMPT, 64L, 310_000L))
    }

    @Test fun verificationWatchStopsOnlyTheBoundRequest() {
        for (cancel in listOf(false, true)) {
            val stopped = java.util.concurrent.CountDownLatch(1)
            val monitor = VerificationWatch({ if (cancel) throw CancellationException() },
                { stopped.countDown() }, if (cancel) 60_000L else 1L)
            try {
                assertTrue(stopped.await(5, java.util.concurrent.TimeUnit.SECONDS))
                assertEquals(!cancel, monitor.timedOut)
            } finally { monitor.close() }
        }
        var stopped = false
        VerificationWatch({}, { stopped = true }, 5000L).close()
        assertFalse(stopped)
    }
}
