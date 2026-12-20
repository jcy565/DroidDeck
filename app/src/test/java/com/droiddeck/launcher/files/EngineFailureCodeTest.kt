package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog
import com.droiddeck.launcher.session.AppEventLog.Hint
import com.droiddeck.launcher.session.AppEventLog.ModelPhase
import com.droiddeck.launcher.session.AppEventLog.Result
import com.droiddeck.launcher.session.AppEventLog.Step
import com.droiddeck.launcher.session.AppEventLog.Work
import org.junit.Assert.*
import org.junit.Test

class EngineFailureCodeTest {
    @Test fun nativeCausesRetainDistinctCodes() {
        val errors = mapOf(
            "AI native library unavailable" to Hint.NATIVE,
            "Model load failed or cancelled" to Hint.ENGINE_LOAD,
            "Cannot initialize inference context" to Hint.ENGINE_CONTEXT,
            "Prompt evaluation failed" to Hint.ENGINE_INPUT,
            "Generation failed" to Hint.ENGINE_GENERATE,
            "Offline inference deadline elapsed" to Hint.ENGINE_DEADLINE,
            "AI memory budget exceeded or RSS unavailable" to Hint.ENGINE_RSS,
            "Inference cancelled" to Hint.ENGINE_CANCELLED
        )
        val ids = errors.map { (error, hint) ->
            val failure = runCatching { OfflineAi.checkedReply(AiWorkerClient.Result(null, 1L, error)) }
                .exceptionOrNull() as AppEventLog.ModelFailure
            assertEquals(hint, failure.reason)
            AppEventLog.errorCode(Work.MODEL, Step.VERIFY, Result.FAILED, failure.reason, ModelPhase.NAME)
        }
        assertEquals(errors.size, ids.toSet().size)
        assertTrue("DD-MODEL-VERIFY-NAME-ENGINE_DEADLINE" in ids)
    }

    @Test fun unknownEngineMessageDoesNotLeakAndSuccessHasNoErrorCode() {
        val raw = "Generation failed: /private/path/token.txt"
        val failure = runCatching { OfflineAi.checkedReply(AiWorkerClient.Result(null, 1L, raw)) }
            .exceptionOrNull() as AppEventLog.ModelFailure
        assertEquals(Hint.INFERENCE, failure.reason)
        assertFalse(failure.message.orEmpty().contains(raw))
        assertNull(AppEventLog.errorCode(Work.MODEL, Step.VERIFY, Result.DONE, Hint.NONE))
        assertEquals("DD-UPDATE-LOOKUP-LIMIT", AppEventLog.errorCode(Work.UPDATE, Step.LOOKUP, Result.WAIT, Hint.LIMIT))
    }
}
