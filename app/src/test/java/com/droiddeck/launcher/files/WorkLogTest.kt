package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class WorkLogTest {
    @Test fun callbackCarriesOnlyValidatedCountersAndNeverUpdatesAnotherJob() {
        val jobs = LocalJobCoordinator<String,String> {}
        val task = requireNotNull(jobs.reserve("private/game",true,true,"private text") { "" })
        val sender = InferenceProgress.sender(InferenceProgress(task::event))
        fun history() = requireNotNull(jobs.states.value.getValue(task.key).log)
        sender.report(1,0)
        sender.report(2,0)
        sender.report(3,0)
        sender.report(4,0)
        sender.report(4,192)
        sender.report(5,0)
        sender.report(5,7)
        val valid = history()
        for ((step,count) in listOf(9 to 0,4 to 200,5 to -1,5 to 4097,5 to 7,5 to 3)) {
            sender.report(step,count)
            assertSame(valid,history())
        }
        assertEquals(listOf(WorkStage.QUEUED,WorkStage.LOAD,WorkStage.INPUT,WorkStage.CONTEXT,
            WorkStage.PROMPT,WorkStage.GENERATE),valid.entries.map { it.stage })
        val text = valid.display(System.nanoTime(),true,true)
        assertTrue(text.contains("프롬프트 평가 192토큰"))
        assertTrue(text.contains("출력 생성 7토큰"))
        assertFalse(text.contains("private"))
        assertFalse(text.contains(task.id))
        jobs.cancel(task.id,"private")
        sender.report(5,8)
        jobs.finish(task,"late","private")
        assertEquals(WorkStage.CANCELLED,history().entries.last().stage)
        assertNull(jobs.states.value[task.key]?.result)
        val next = requireNotNull(jobs.reserve(task.key,true,true,"new") { "" })
        sender.report(5,9)
        assertEquals(next.id,history().id)
        assertEquals(1,history().entries.size)
        jobs.finish(next,null,"private")
        assertEquals(WorkStage.FAILED,history().entries.last().stage)
    }

    @Test fun loaderPercentMustIncreaseAndCannotBeInventedForInputOrContext() {
        val seen = mutableListOf<Pair<WorkStage,Long?>>()
        val sender = InferenceProgress.sender(InferenceProgress { stage,value -> seen += stage to value })
        sender.report(1,0)
        for (value in listOf(5,5,4,101,100)) sender.report(1,value)
        sender.report(2,1)
        sender.report(3,1)
        sender.report(2,0)
        sender.report(1,90)
        assertEquals(listOf(WorkStage.LOAD to null,WorkStage.LOAD to 5L,
            WorkStage.LOAD to 100L,WorkStage.INPUT to null),seen)
    }

    @Test fun gameGateCanStopTheWorkerBeforeNotificationCancellation() {
        val jobs = LocalJobCoordinator<Int,String> {}
        val task = requireNotNull(jobs.reserve(1,true,true,"start") { "" })
        jobs.finish(task,null,"stopped",WorkStage.CANCELLED)
        assertEquals(WorkStage.CANCELLED,jobs.states.value.getValue(1).log?.entries?.last()?.stage)
    }

    @Test fun elapsedTimeIsNotEvidenceOfProgressAndHistoryRemainsBounded() {
        var log = WorkLog("id").record(WorkStage.QUEUED,now=0,wall=0)
        repeat(50) {
            log = log.record(if (it % 2 == 0) WorkStage.READ else WorkStage.RUNTIME,now=1_000_000_000,wall=1000)
        }
        assertEquals(20,log.entries.size)
        val text = log.display(9_000_000_000,true,false)
        assertTrue(text.contains("경과 9초"))
        assertTrue(text.contains("8초 전"))
        assertFalse(text.contains("%"))
        assertTrue(log.display(9_000_000_000,false,false).contains("경과 1초"))
    }
}
