package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog.Hint
import com.droiddeck.launcher.session.AppEventLog.ModelFailure
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class VerificationRecoveryTest {
    @Test fun unknownTerminationNeverImpliesMemoryPressure() {
        assertEquals(Hint.WORKER_DIED, workerExitHint(null))
        assertEquals(Hint.WORKER_DIED, workerExitHint(android.app.ApplicationExitInfo.REASON_SIGNALED))
        assertEquals(Hint.WORKER_LOW_MEMORY, workerExitHint(android.app.ApplicationExitInfo.REASON_LOW_MEMORY))
        assertEquals(Hint.WORKER_NATIVE_CRASH, workerExitHint(android.app.ApplicationExitInfo.REASON_CRASH_NATIVE))
    }

    @Test fun firstLossReopensOnlyAfterCleanupAndRequiresAllSamples() {
        var attempts = 0
        var closed = 0
        val stages = mutableListOf<VerificationStep>()
        val retries = mutableListOf<Hint>()
        val peak = recoverVerification({}, { retries.add(it) }) { received ->
            assertEquals(attempts, closed)
            try {
                attempts++
                OfflineAi.verifySamples({}, { stages.add(it) }) { _, source, translation ->
                    if (attempts == 1) throw ModelFailure(Hint.WORKER_DIED)
                    received()
                    val reply = when {
                        !translation -> """{"section":"game","updates":{"price":"200"}}"""
                        "{name}" in source -> "게임 시작 {name}"
                        else -> "저장 실패. %d초 후 다시 시도하세요."
                    }
                    reply to 123L
                }
            } finally { closed++ }
        }
        assertEquals(listOf(Hint.WORKER_DIED), retries)
        assertEquals(listOf(VerificationStep.NAME, VerificationStep.NAME, VerificationStep.COUNT, VerificationStep.EDIT), stages)
        assertEquals(2, closed)
        assertEquals(123L, peak)
    }

    @Test fun failuresAreBoundedAndNeverCountAsSuccess() {
        for (hint in listOf(Hint.WORKER_DIED, Hint.WORKER_LOST, Hint.WORKER_BINDING, Hint.WORKER_PROTOCOL,
            Hint.WORKER_STOP, Hint.WORKER_LOW_MEMORY, Hint.WORKER_NATIVE_CRASH, Hint.WORKER_CRASH, Hint.BUDGET, Hint.ENGINE_DEADLINE, Hint.VERIFY_TIMEOUT, Hint.SAMPLE_NAME,
            Hint.SAMPLE_COUNT, Hint.SAMPLE_MOD, Hint.MODEL_FILE)) {
            for (received in listOf(true, false)) {
                var calls = 0
                val failure = assertThrows(ModelFailure::class.java) {
                    recoverVerification({}) { reply ->
                        calls++
                        if (received) reply()
                        throw ModelFailure(hint)
                    }
                }
                assertEquals(hint, failure.reason)
                assertEquals(if (!received && hint in setOf(Hint.WORKER_DIED, Hint.WORKER_LOST)) 2 else 1, calls)
            }
        }
    }

    @Test fun cancellationBetweenBindingsPreventsRestart() {
        var calls = 0
        assertThrows(CancellationException::class.java) {
            recoverVerification({ if (calls > 0) throw CancellationException() }) {
                calls++
                throw ModelFailure(Hint.WORKER_DIED)
            }
        }
        assertEquals(1, calls)
    }
}
