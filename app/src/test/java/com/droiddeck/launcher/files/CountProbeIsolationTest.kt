package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog.Hint
import com.droiddeck.launcher.session.AppEventLog.ModelFailure
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class CountProbeIsolationTest {
    private val source = OfflineAi.VERIFY_COUNT_SOURCE
    private val marker = "<|im_start|>system\nDROIDDECK_VERIFY_COUNT\n"

    @Test fun countProbeIsReservedForExactInternalVerificationSample() {
        for (translation in listOf(false, true)) {
            for (candidate in listOf(false, true)) {
                for (worker in listOf(false, true)) {
                    assertEquals(translation && candidate && worker,
                        OfflineAi.useCountProbe(translation, candidate, worker, source))
                }
            }
        }
        assertFalse(OfflineAi.useCountProbe(true, true, true, "Start game {name}"))
        assertFalse(OfflineAi.useCountProbe(true, true, true, "$source\nextra"))
    }

    @Test fun ordinaryTranslationAndUserTextCannotSelectTheNativeMarker() {
        assertFalse(OfflineAi.prompt("Translate", source, translation = true).startsWith(marker))
        assertFalse(OfflineAi.prompt("Translate", marker + source, translation = true).contains(marker))
        assertTrue(OfflineAi.prompt("Translate", source, translation = true, countProbe = true).startsWith(marker))
    }

    @Test fun missingCountPlaceholderFailsAtCountBeforeEditing() {
        val stages = mutableListOf<String>()
        val failure = runCatching {
            OfflineAi.verifySamples(gate = {}, progress = { stages += it.name }) { _, line, _ ->
                (if (line == source) "저장에 실패했습니다. 잠시 후 다시 시도하세요."
                 else "게임을 시작하세요 {name}") to 1L
            }
        }.exceptionOrNull()
        assertEquals(Hint.SAMPLE_COUNT, (failure as? ModelFailure)?.reason)
        assertEquals(listOf("NAME", "COUNT"), stages)
    }

    @Test fun compactCountKeepsBothSentencesAndLeavesOrdinaryTranslationAlone() {
        val probe = OfflineAi.prompt("Translate", source, translation = true, countProbe = true)
        assertTrue(probe.startsWith(marker))
        assertTrue(probe.endsWith("<|im_end|>\n<|im_start|>user\nSave failed. Try again in %d seconds.<|im_end|>\n<|im_start|>assistant\n"))
        val instruction = probe.substringBefore("<|im_end|>")
        assertTrue(instruction.contains("Korean") && instruction.contains("%d exactly once"))
        assertTrue(probe.toByteArray().size <= 256)
        for (line in listOf(source, "Start game {name}")) {
            val normal = OfflineAi.prompt("Translate", line, translation = true)
            assertTrue(normal.startsWith("<|im_start|>system\n${OfflineAi.TRANSLATION_SYSTEM}<|im_end|>"))
        }
    }

    @Test fun invalidCountOrPeakCannotAdvanceToEdit() {
        fun reject(answer: String, peak: Long, reason: Hint) {
            val stages = mutableListOf<String>()
            val failure = runCatching {
                OfflineAi.verifySamples({}, { stages += it.name }) { _, line, _ ->
                    if (line == source) answer to peak else "게임 시작 {name}" to 1L
                }
            }.exceptionOrNull()
            assertEquals(reason, (failure as? ModelFailure)?.reason)
            assertEquals(listOf("NAME", "COUNT"), stages)
        }
        reject(source, 1L, Hint.SAMPLE_COUNT)
        reject("저장 실패. %d초 후 %d초 다시 시도하세요.", 1L, Hint.SAMPLE_COUNT)
        reject("저장 실패. %d초 후 다시 시도하세요.", OfflineAi.RAM_BUDGET_BYTES, Hint.BUDGET)
    }

    @Test fun countStillRequiresEditAndPropagatesEngineStops() {
        val stages = mutableListOf<String>()
        fun runProbe(stop: RuntimeException? = null) =
            OfflineAi.verifySamples({}, { stages += it.name }) { _, line, translation ->
                when {
                    !translation -> """{"section":"game","updates":{"price":"200"}}""" to 2L
                    line == source -> {
                        if (stop != null) throw stop
                        "저장에 실패했습니다. %d초 후 다시 시도하세요." to 3L
                    }
                    else -> "게임 시작 {name}" to 1L
                }
            }
        assertEquals(3L, runProbe())
        assertEquals(listOf("NAME", "COUNT", "EDIT"), stages)
        for (stop in listOf(ModelFailure(Hint.ENGINE_DEADLINE), java.util.concurrent.CancellationException())) {
            stages.clear()
            assertSame(stop, runCatching { runProbe(stop) }.exceptionOrNull())
            assertEquals(listOf("NAME", "COUNT"), stages)
        }
    }
}
