package com.droiddeck.launcher.files

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.RuntimeEnvironment

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class ModelForegroundTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val owner = ModelTransfer(CoroutineScope(SupervisorJob() + Dispatchers.IO))
    private val jobs = ModelForeground(owner)
    private val completion = mutableMapOf<String, CountDownLatch>()

    private fun start(action: ModelAction, work: ModelTransfer.(Job,Long,() -> Unit) -> Unit): ModelForeground.Ticket {
        lateinit var task: ModelForeground.Ticket
        assertTrue(jobs.request(app,action,false,true,{ _,ticket -> task=ticket },work))
        // Register before execution/cancellation, after the transfer and foreground cleanup handlers.
        // Job.join() alone may resume before those completion handlers have finished.
        val done = CountDownLatch(1)
        completion[task.id] = done
        task.job.invokeOnCompletion { done.countDown() }
        return task
    }
    private fun drain(ticket: ModelForeground.Ticket) {
        runBlocking { withTimeout(10_000) { ticket.job.join() } }
        assertTrue("completion callbacks", requireNotNull(completion.remove(ticket.id)).await(10, TimeUnit.SECONDS))
        assertFalse(owner.state.value.busy)
    }

    @Test fun actualConversationProbeRunsOnlyAfterForegroundAndReportsObservedProgress() {
        lateinit var ticket: ModelForeground.Ticket
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val ran = AtomicBoolean()
        assertTrue(jobs.conversation(app,true,
            launch={ _,t -> ticket=t },
            tested={ _,_ -> true },
            infer={ _,q,history,progress ->
                assertEquals(LocalAiConversationProbe.QUESTION,q)
                assertEquals("",history)
                LocalAiSlot.inference({ error("probe did not own AI reservation") }) {
                    ran.set(true)
                    progress(WorkStage.LOAD,30)
                    progress(WorkStage.GENERATE,12)
                    entered.countDown()
                    check(release.await(10,TimeUnit.SECONDS))
                    "안녕하세요. 반갑습니다."
                }
            }))
        assertFalse(ran.get())
        assertEquals(ModelAction.CONVERSATION,ModelForeground.interrupted(app))
        assertFalse(LocalAiSlot.reserve("parallel"))
        ticket.job.invokeOnCompletion { finished.countDown() }
        jobs.execute(ticket) {}
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            assertEquals("출력 생성 12토큰",jobs.notification(ticket,0)?.message)
            assertFalse(jobs.conversation(app,true,launch={ _,_ -> fail("duplicate probe") }))
            assertEquals(ticket.id,owner.state.value.log?.id)
        } finally { release.countDown() }
        assertTrue(finished.await(10,TimeUnit.SECONDS))
        assertFalse(owner.state.value.busy)
        assertNull(ModelForeground.interrupted(app))
        assertTrue(owner.state.value.message.contains("실제 기기 대화 시험 성공"))
        assertTrue(owner.state.value.message.contains("안녕하세요. 반갑습니다."))
        val log = requireNotNull(owner.state.value.log)
        assertEquals(12L,log.entries.single { it.stage == WorkStage.GENERATE }.count)
        assertTrue(log.entries.any { it.stage == WorkStage.DONE })
    }

    @Test fun cancelledConversationProbeCannotPublishLateNativeResultOrProgress() {
        lateinit var ticket: ModelForeground.Ticket
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val done = CountDownLatch(1)
        assertTrue(jobs.conversation(app,true,
            launch={ _,t -> ticket=t }, tested={ _,_ -> true },
            infer={ _,_,_,progress ->
                progress(WorkStage.GENERATE,5)
                entered.countDown()
                check(release.await(10,TimeUnit.SECONDS))
                progress(WorkStage.GENERATE,99)
                "안녕하세요."
            }))
        ticket.job.invokeOnCompletion { done.countDown() }
        jobs.execute(ticket) {}
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            jobs.cancel(ticket.id,ModelForeground.MEMORY)
        } finally { release.countDown() }
        assertTrue(done.await(10,TimeUnit.SECONDS))
        assertFalse(owner.state.value.busy)
        assertEquals(ModelForeground.MEMORY,owner.state.value.message)
        val log = requireNotNull(owner.state.value.log)
        assertEquals(5L,log.entries.single { it.stage == WorkStage.GENERATE }.count)
        assertEquals(WorkStage.CANCELLED,log.entries.last().stage)
        assertEquals(ModelAction.CONVERSATION,ModelForeground.interrupted(app))
    }

    @Test fun conversationProbeReportsTypedMemoryFailureWithoutClaimingValidation() {
        lateinit var ticket: ModelForeground.Ticket
        val done = CountDownLatch(1)
        assertTrue(jobs.conversation(app,true,
            launch={ _,t -> ticket=t }, tested={ _,_ -> true },
            infer={ _,_,_,_ -> throw OutOfMemoryError("PRIVATE_FIXTURE") }))
        ticket.job.invokeOnCompletion { done.countDown() }
        jobs.execute(ticket) {}
        assertTrue(done.await(10,TimeUnit.SECONDS))
        assertFalse(owner.state.value.busy)
        assertTrue(owner.state.value.message.contains("DD-CHAT-LOCAL_TEST-MEMORY"))
        assertFalse(owner.state.value.message.contains("PRIVATE_FIXTURE"))
        assertTrue(requireNotNull(owner.state.value.log).entries.any { it.stage == WorkStage.FAILED })
        assertFalse(requireNotNull(owner.state.value.log).entries.any { it.stage == WorkStage.DONE })
    }

    @Test fun promotionRequiredAndInterruptedSwitchRequiresExplicitFreshRequest() {
        assertFalse(jobs.request(app,ModelAction.UPDATE,false,false,{ _,_ -> fail() }) { _,_,_ -> fail() })
        val first = start(ModelAction.LIGHT) { _,_,_ -> fail("before promotion") }
        assertFalse(first.job.isActive)
        assertEquals(ModelAction.LIGHT,ModelForeground.interrupted(app))
        assertFalse(jobs.request(app,ModelAction.STANDARD,false,true,{ _,_ -> fail() }) { _,_,_ -> fail() })
        assertFalse(LocalAiSlot.reserve("another"))
        jobs.fail(first)
        drain(first)
        assertEquals(ModelForeground.START_FAILED,owner.state.value.message)
        val restarted = ModelForeground(ModelTransfer(CoroutineScope(SupervisorJob()+Dispatchers.IO)))
        assertFalse(restarted.request(app,ModelAction.UPDATE,true,true,{ _,_ -> fail() }) { _,_,_ -> fail() })
        val second = start(ModelAction.VERIFY) { _,_,_ -> status("reviewed") }
        jobs.cancel(first.id,null)
        jobs.execute(second) {}
        drain(second)
        assertNull(ModelForeground.interrupted(app))
        assertEquals("reviewed",owner.state.value.message)
    }

    @Test fun pauseDuringByteLoopKeepsPrefixAndRehashesBeforeCompletion() {
        val data = ByteArray(2*1024*1024) { (it % 123).toByte() }
        val sha = ContentTransactions.hash(data)
        val part = java.io.File.createTempFile("synthetic",".part",app.filesDir)
        val size = data.size.toLong()
        val first = start(ModelAction.UPDATE) { job,_,_ ->
            downloading()
            HighQualityAiModel.receivePart(part,0,size,sha,{ data.inputStream() },{ job.ensureActive() }) {
                downloadProgress(it,size,1.0)
                jobs.pauseCurrent()
            }
        }
        jobs.execute(first) {}
        drain(first)
        assertTrue(owner.state.value.paused)
        assertEquals(50,owner.state.value.percent)
        val log = requireNotNull(owner.state.value.log)
        assertEquals(first.id,log.id)
        assertEquals(50L,log.entries.single { it.stage == WorkStage.DOWNLOAD }.count)
        assertEquals(WorkStage.CANCELLED,log.entries.last().stage)
        assertEquals(size/2,part.length())
        val retry = start(ModelAction.UPDATE) { job,_,_ ->
            val offset = part.length().toInt()
            check(HighQualityAiModel.receivePart(part,part.length(),size,sha,
                { data.inputStream(offset,data.size-offset) },{ job.ensureActive() },{}))
            status("hash checked")
        }
        jobs.execute(retry) {}
        drain(retry)
        assertEquals("hash checked",owner.state.value.message)
        assertArrayEquals(data,part.readBytes())
    }

    @Test fun detachedVerificationReportsOnlyPhaseAndRejectsLateActivation() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val committed = AtomicBoolean()
        val task = start(ModelAction.LIGHT) { _,_,commit ->
            verifying(VerificationStep.COUNT,1000)
            status("PRIVATE_FIXTURE")
            LocalAiSlot.inference({ error("owner") }) {
                entered.countDown()
                check(release.await(10,TimeUnit.SECONDS))
            }
            commit()
            committed.set(true)
        }
        jobs.execute(task) {}
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            assertEquals(VerificationStep.COUNT,runBlocking { owner.state.first() }.verification?.step)
            val label = requireNotNull(jobs.notification(task,3500)).message
            assertTrue(label.contains("2/3"))
            assertFalse(label.contains("PRIVATE"))
            assertNull(jobs.pending(task.id))
            assertFalse(LocalAiSlot.reserve("concurrent"))
            jobs.cancel(task.id,ModelForeground.MEMORY)
        } finally { release.countDown() }
        drain(task)
        assertFalse(committed.get())
        assertEquals(ModelForeground.MEMORY,owner.state.value.message)
        assertEquals(ModelAction.LIGHT,ModelForeground.interrupted(app))
        assertEquals(AiModelCatalog.initial,AiModelCatalog.selected(app))
        assertTrue(LocalAiSlot.reserve("released"))
        LocalAiSlot.release("released")
    }

    @Test fun gameEpochAndPressureGuardBeforeExecution() {
        assertNull(ModelForeground.stopReason(false,false,200,100,0))
        assertEquals(ModelForeground.MEMORY,ModelForeground.stopReason(false,true,200,100,0))
        assertNotNull(ModelForeground.stopReason(false,false,100,100,0))
        assertNotNull(ModelForeground.stopReason(false,false,200,100,ModelForeground.LIMIT))
        assertNotNull(ModelForeground.stopReason(true,false,200,100,0))
        val ran = AtomicBoolean()
        val task = start(ModelAction.VERIFY) { _,_,_ -> ran.set(true) }
        AiGameGate.cancelForGame()
        jobs.execute(task) {}
        drain(task)
        assertFalse(ran.get())
        assertTrue(task.job.isCancelled)
    }

    @Test fun verificationNotificationUsesCurrentSamplesMeasuredNativeProgressWithoutStaleCounters() {
        val firstReady = CountDownLatch(1)
        val next = CountDownLatch(1)
        val secondReady = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val ticket = start(ModelAction.VERIFY) { _,_,_ ->
            verifying(VerificationStep.NAME,1000)
            inferenceEvent(WorkStage.LOAD)
            inferenceEvent(WorkStage.PROMPT,40)
            inferenceEvent(WorkStage.GENERATE,7)
            firstReady.countDown()
            check(next.await(10,TimeUnit.SECONDS))
            verifying(VerificationStep.COUNT,2000)
            secondReady.countDown()
            check(finish.await(10,TimeUnit.SECONDS))
            inferenceEvent(WorkStage.GENERATE,3)
        }
        jobs.execute(ticket) {}
        try {
            assertTrue(firstReady.await(5,TimeUnit.SECONDS))
            val first = requireNotNull(jobs.notification(ticket,1500)).message
            assertTrue(first.contains("1/3"))
            assertTrue(first.contains("출력 생성 7토큰"))
            next.countDown()
            assertTrue(secondReady.await(5,TimeUnit.SECONDS))
            val second = requireNotNull(jobs.notification(ticket,2500)).message
            assertTrue(second.contains("2/3"))
            assertFalse(second.contains("7토큰"))
        } finally { next.countDown(); finish.countDown() }
        drain(ticket)
        val entries = requireNotNull(owner.state.value.log).entries
        assertEquals(listOf(7L,3L),entries.filter { it.stage == WorkStage.GENERATE }.map { it.count })
    }

    @Test fun completedPartAndAllVerificationStagesPrecedeSavingAndCannotSelectAnotherProfile() {
        val data = "synthetic model fixture".toByteArray()
        val model = AiModelCatalog.light.copy(size=data.size.toLong(),sha=ContentTransactions.hash(data),
            url="https://invalid.invalid/fixture")
        val dir = app.noBackupFilesDir.resolve("offline-ai").apply { mkdirs() }
        val part = dir.resolve("${model.sha}.part").apply { writeBytes(data) }
        val saved = dir.resolve("${model.sha}.gguf")
        val steps = mutableListOf<VerificationStep>()
        val task = start(ModelAction.LIGHT) { job,_,commit ->
            target(model)
            HighQualityAiModel.transfer(app,model,{ job.ensureActive() }) { error("local part only") }
            check(!HighQualityAiModel.tested(app,model))
            val peak = LocalAiSlot.inference({ error("owner") }) {
                OfflineAi.verifySamples({ job.ensureActive() },{ steps.add(it); verifying(it,1000) }) { _,text,translate ->
                    val output = when {
                        !translate -> """{"section":"game","updates":{"price":"200"}}"""
                        "{name}" in text -> "시작 {name}"
                        else -> "저장 실패. %d초 후 다시 시도하세요."
                    }
                    output to 1000L
                }
            }
            commit()
            HighQualityAiModel.markTested(app,model,peak)
            status("fixture complete")
        }
        jobs.execute(task) {}
        drain(task)
        assertEquals(listOf(VerificationStep.NAME,VerificationStep.COUNT,VerificationStep.EDIT),steps)
        assertEquals("fixture complete",owner.state.value.message)
        assertFalse(part.exists())
        assertArrayEquals(data,saved.readBytes())
        assertTrue(HighQualityAiModel.tested(app,model))
        assertThrows(IllegalArgumentException::class.java) { AiModelCatalog.selectTestedProfile(app,true,model) }
        assertEquals(AiModelCatalog.initial,AiModelCatalog.selected(app))
        assertFalse(jobs.request(app,ModelAction.UPDATE,true,true,{ _,_ -> fail() }) { _,_,_ -> fail() })
    }

    @Test fun installedUnverifiedModelShowsActualHashAndDoesNotStartTransfer() {
        val data = ByteArray(2 * 1024 * 1024 + 37) { (it % 97).toByte() }
        val model = AiModelCatalog.light.copy(size=data.size.toLong(),sha=ContentTransactions.hash(data),
            url="https://invalid.invalid/fixture")
        val file = app.noBackupFilesDir.resolve("offline-ai").apply { mkdirs() }
            .resolve("${model.sha}.gguf").apply { writeBytes(data) }
        val observed = mutableListOf<Long>()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val ticket = start(ModelAction.LIGHT) { job,_,_ ->
            HighQualityAiModel.transferObserved(app,model,{ job.ensureActive() },
                { error("verified local file must not enter network transfer") },
                { count ->
                    if (count == 0L) verifying(VerificationStep.FILE)
                    integrityProgress(count)
                    observed += count
                    if (count in 1L..99L && entered.count > 0) {
                        entered.countDown()
                        check(release.await(10,TimeUnit.SECONDS))
                    }
                }) { error("no download") }
            status("local file checked")
        }
        jobs.execute(ticket) {}
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            assertEquals(VerificationStep.FILE,owner.state.value.verification?.step)
            assertFalse(owner.state.value.downloading)
            val message = requireNotNull(jobs.notification(ticket,1000)).message
            assertTrue(message.contains("무결성 확인"))
            assertTrue(requireNotNull(owner.state.value.percent) in 1..99)
        } finally { release.countDown() }
        drain(ticket)
        assertEquals("local file checked",owner.state.value.message)
        assertEquals(0L,observed.first())
        assertEquals(100L,observed.last())
        assertTrue(observed.zipWithNext().all { (a,b) -> a < b })
        assertArrayEquals(data,file.readBytes())
        assertFalse(HighQualityAiModel.tested(app,model))
        assertFalse(requireNotNull(owner.state.value.log).entries.any { it.stage == WorkStage.DOWNLOAD })
    }

    @Test fun corruptInstalledHashNeverReports100AndDownloadPhaseClearsIntegrityProgress() {
        val data = ByteArray(2 * 1024 * 1024 + 91) { (it % 89).toByte() }
        val model = AiModelCatalog.light.copy(size=data.size.toLong(),sha=ContentTransactions.hash(data),
            url="https://invalid.invalid/fixture")
        val corrupted = data.copyOf().also { it[0] = 127.toByte() }
        val file = app.noBackupFilesDir.resolve("offline-ai").apply { mkdirs() }
            .resolve("${model.sha}.gguf").apply { writeBytes(corrupted) }
        val seen = mutableListOf<Long>()
        val reachedTransfer = AtomicBoolean()
        val ticket = start(ModelAction.LIGHT) { job,_,_ ->
            val sentinel = IllegalStateException("stop before network")
            val error = runCatching {
                HighQualityAiModel.transferObserved(app,model,{ job.ensureActive() },
                    {
                        assertTrue(requireNotNull(state.value.percent) in 1..99)
                        downloading()
                        assertNull(state.value.percent)
                        assertNull(state.value.progress)
                        assertNull(state.value.verification)
                        assertTrue(state.value.downloading)
                        reachedTransfer.set(true)
                        throw sentinel
                    },
                    { count ->
                        if (count == 0L) verifying(VerificationStep.FILE)
                        integrityProgress(count)
                        seen += count
                    }) { error("no download") }
            }.exceptionOrNull()
            assertSame(sentinel,error)
        }
        jobs.execute(ticket) {}
        drain(ticket)
        assertTrue(reachedTransfer.get())
        assertTrue(seen.isNotEmpty() && seen.all { it < 100L })
        assertArrayEquals(corrupted,file.readBytes())
        assertFalse(HighQualityAiModel.tested(app,model))
    }

    @Test fun conversationProbeAcceptsColdModelHashBeforeNativeInference() {
        val data = ByteArray(2 * 1024 * 1024 + 119) { (it % 83).toByte() }
        val model = AiModelCatalog.light.copy(size=data.size.toLong(),sha=ContentTransactions.hash(data))
        val file = app.noBackupFilesDir.resolve("offline-ai").apply { mkdirs() }
            .resolve("${model.sha}.gguf").apply { writeBytes(data) }
        lateinit var ticket: ModelForeground.Ticket
        val hashEntered = CountDownLatch(1)
        val continueHash = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val seen = mutableListOf<Long>()
        val afterHash = AtomicBoolean()
        assertTrue(jobs.conversation(app,true,
            launch={ _,t -> ticket=t }, selected={ model }, tested={ _,_ -> true },
            infer={ _,_,_,progress ->
                progress(WorkStage.INTEGRITY,-1)
                progress(WorkStage.INTEGRITY,101)
                val verified = HighQualityAiModel.verifiedFileObserved(app,model,{}, { count ->
                    progress(WorkStage.INTEGRITY,count)
                    seen += count
                    if (count in 1L..99L && hashEntered.count > 0) {
                        hashEntered.countDown()
                        check(continueHash.await(10,TimeUnit.SECONDS))
                    }
                })
                assertEquals(file,verified)
                afterHash.set(true)
                progress(WorkStage.LOAD,30)
                progress(WorkStage.INTEGRITY,99) // cannot move back to a completed phase
                progress(WorkStage.GENERATE,7)
                "안녕하세요."
            }))
        ticket.job.invokeOnCompletion { finished.countDown() }
        jobs.execute(ticket) {}
        try {
            assertTrue(hashEntered.await(5,TimeUnit.SECONDS))
            assertTrue(requireNotNull(jobs.notification(ticket,1000)).message.contains("무결성 확인"))
            val current = requireNotNull(owner.state.value.log).entries.last()
            assertEquals(WorkStage.INTEGRITY,current.stage)
            assertTrue(requireNotNull(current.count) in 1L..99L)
            assertFalse(afterHash.get())
        } finally { continueHash.countDown() }
        assertTrue(finished.await(10,TimeUnit.SECONDS))
        assertTrue(afterHash.get())
        assertEquals(0L,seen.first())
        assertEquals(100L,seen.last())
        assertTrue(owner.state.value.message.contains("실제 기기 대화 시험 성공"))
        val log = requireNotNull(owner.state.value.log)
        assertEquals(100L,log.entries.single { it.stage == WorkStage.INTEGRITY }.count)
        assertTrue(log.entries.any { it.stage == WorkStage.DONE })
        assertFalse(log.entries.any { it.stage == WorkStage.FAILED })
    }
}
