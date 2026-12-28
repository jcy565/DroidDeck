package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReviewSingleRunnerTest {
    @get:Rule val temp = TemporaryFolder()
    private val path = "dialogue.properties"
    private val original = "items.crown=Silver Crown\ndialogue.glow=The Silver Crown gleams."
    private val key = "dialogue.glow"
    private fun term(value: String) = KoreanProperties.Project(path,mapOf("items.crown" to
        KoreanProperties.Translation(KoreanProperties.digest("Silver Crown"),value)))

    @Test fun staleProjectBeforeInferenceNeverCallsAnyRoute() {
        val source = temp.newFile().apply { writeText(original) }
        val project = temp.newFile()
        val old = term("은빛 왕관")
        val latest = term("은색 왕관")
        KoreanProperties.save(project,latest)
        val stale = assertThrows(ReviewSingleRunner.Stale::class.java) {
            ReviewSingleRunner.run(path,original,old,key,{ source.readText() },
                { ReviewBatchRunner.readProject(project,path) },
                local = { fail("Stale request must not run local inference"); "" },
                plan = { fail("Stale request must not send an external request"); "" })
        }
        assertEquals(ReviewBatchRunner.PROJECT_CHANGED,stale.label)
        assertEquals(latest,ReviewBatchRunner.readProject(project,path))
        assertEquals(original,source.readText())
    }

    @Test fun correctionDuringInferenceRejectsLateDraftAndKeepsNewerTerm() {
        val source = temp.newFile().apply { writeText(original) }
        val project = temp.newFile()
        val old = term("은빛 왕관")
        val latest = term("백은 왕관")
        KoreanProperties.save(project,old)
        val calls = mutableListOf<String>()
        val stale = assertThrows(ReviewSingleRunner.Stale::class.java) {
            ReviewSingleRunner.run(path,original,old,key,{ source.readText() },
                { ReviewBatchRunner.readProject(project,path) },
                local = {
                    calls.add(it)
                    KoreanProperties.save(project,latest)
                    "은빛 왕관이 빛난다."
                })
        }
        assertEquals(ReviewBatchRunner.PROJECT_CHANGED,stale.label)
        assertEquals(listOf("The 은빛 왕관 gleams."),calls)
        assertEquals(latest,ReviewBatchRunner.readProject(project,path))
        val draft = ReviewSingleRunner.run(path,original,latest,key,{ source.readText() },
            { ReviewBatchRunner.readProject(project,path) },
            local = {
                calls.add(it)
                "백은 왕관이 빛난다."
            })
        assertEquals("백은 왕관이 빛난다.",draft.text)
        assertEquals(listOf("The 은빛 왕관 gleams.","The 백은 왕관 gleams."),calls)
        // Caller must still explicitly save the draft.
        assertEquals(latest,ReviewBatchRunner.readProject(project,path))
        assertEquals(original,source.readText())
    }

    @Test fun requiredNamesAreValidatedAndExternalRouteRemainsExplicit() {
        val saved = term("은빛 왕관")
        val calls = mutableListOf<String>()
        val missing = assertThrows(AppEventLog.ModelFailure::class.java) {
            ReviewSingleRunner.run(path,original,saved,key,{ original },{ saved },
                local = { calls.add(it); "보물이 빛난다." })
        }
        assertEquals(AppEventLog.Hint.NO_DRAFT,missing.reason)
        val draft = ReviewSingleRunner.run(path,original,saved,key,{ original },{ saved },
            local = { calls.add(it); "보물이 빛난다." },
            plan = { calls.add("approved explicit external"); "은빛 왕관이 빛난다." })
        assertEquals("ChatGPT 구독",draft.provider)
        assertEquals("은빛 왕관이 빛난다.",draft.text)
        assertEquals(listOf("The 은빛 왕관 gleams.","The 은빛 왕관 gleams.","approved explicit external"),calls)
    }

    @Test fun changedSourceWhileLocalFailsPreventsExternalFallback() {
        val saved = term("은빛 왕관")
        var source = original
        val calls = mutableListOf<String>()
        val stale = assertThrows(ReviewSingleRunner.Stale::class.java) {
            ReviewSingleRunner.run(path,original,saved,key,{ source },{ saved },
                local = {
                    calls.add(it)
                    source = original.replace("gleams.","vanished.")
                    "보물이 빛난다."
                },
                plan = { fail("Must not send stale text"); "" },
                free = { fail("Must not send stale text"); "" })
        }
        assertEquals(ReviewBatchRunner.SOURCE_CHANGED,stale.label)
        assertEquals(listOf("The 은빛 왕관 gleams."),calls)
    }
}
