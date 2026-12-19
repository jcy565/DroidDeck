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
        val cancel = CancellationException()
        assertSame(cancel, runCatching {
            OfflineAi.verifySamples({ throw cancel }) { _, _, _ -> error("cancelled") }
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
}
