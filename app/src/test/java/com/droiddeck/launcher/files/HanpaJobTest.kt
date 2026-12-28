package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.robolectric.RuntimeEnvironment

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class HanpaJobTest {
    @get:Rule val temp = TemporaryFolder()
    private val app get() = RuntimeEnvironment.getApplication()
    private fun start(key: HanpaTarget, model: ((String) -> String)?) =
        HanpaJobs.start(app,key,true,model) { context,task -> HanpaJobs.execute(context,task) {} }
    private fun done(key: HanpaTarget) = runBlocking {
        withTimeout(10_000) { HanpaJobs.jobs.states.first { key in it && it[key]?.id == null }.getValue(key) }
    }
    private fun target() = HanpaTarget(temp.newFolder().canonicalFile,"fixture")

    private fun review(key: HanpaTarget): HanpaReview {
        assertNull(HanpaJobs.start(app,key,true,{ error("review cannot translate") },HanpaRequest.ReviewOnly))
        val service = dispatchHanpaService(key)
        return try {
            val state = done(key)
            assertEquals(listOf(WorkStage.QUEUED,WorkStage.SCAN,WorkStage.DONE),state.log!!.entries.map { it.stage })
            requireNotNull(state.result).also {
                assertEquals(HanpaMode.REVIEW,it.mode)
                assertTrue(it.summaries.isEmpty())
            }
        } finally { service.onDestroy() }
    }

    @Test fun translationIntegrityProgressIsBoundedAndOnlyPrecedesNativeWork() {
        val events = mutableListOf<Pair<WorkStage,Long?>>()
        val observer = HanpaInferenceObserver { stage, count -> events += stage to count }
        observer.report(WorkStage.INTEGRITY,null)
        observer.report(WorkStage.INTEGRITY,-1)
        observer.report(WorkStage.INTEGRITY,101)
        observer.report(WorkStage.INTEGRITY,0)
        observer.report(WorkStage.INTEGRITY,37)
        observer.report(WorkStage.INTEGRITY,12)
        observer.report(WorkStage.INTEGRITY,100)
        observer.report(WorkStage.LOAD,null)
        observer.report(WorkStage.INTEGRITY,100)
        observer.report(WorkStage.GENERATE,2)
        observer.close()
        observer.report(WorkStage.INTEGRITY,100)
        observer.report(WorkStage.GENERATE,3)
        assertEquals(listOf(WorkStage.INTEGRITY to 0L, WorkStage.INTEGRITY to 37L,
            WorkStage.INTEGRITY to 100L, WorkStage.LOAD to null, WorkStage.GENERATE to 2L),events)
    }

    @Test fun nativeTranslationCountersBelongToTheCurrentRowAndSavedRowsStaySeparate() {
        val key = target()
        val original = "a=Open door\nb=Collect {n}"
        val source = key.root.resolve("en.properties").apply { writeText(original) }
        var old: ((WorkStage,Long?) -> Unit)? = null
        var calls = 0
        assertNull(HanpaJobs.start(app,key,true,{ error("must use observed translator") },
            observedTranslate = { text, report ->
                calls++
                val value = if (text == "Open door") "문 열기" else "{n} 수집"
                old?.invoke(WorkStage.GENERATE, 99L)
                old?.invoke(WorkStage.INTEGRITY, 80L)
                if (calls == 1) {
                    report(WorkStage.INTEGRITY,40L)
                    report(WorkStage.INTEGRITY,100L)
                }
                report(WorkStage.LOAD,null)
                report(WorkStage.INTEGRITY,100L) // late native-stage hash callback, ignore
                report(WorkStage.PROMPT,20L)
                report(WorkStage.GENERATE,if (calls == 1) 8L else 3L)
                report(WorkStage.GENERATE,400L) // impossible output count, do not log
                old = report
                value
            }))
        val service = dispatchHanpaService(key)
        try {
            val done = done(key)
            assertEquals(2,calls)
            assertEquals(2,done.result!!.summaries.single().ready)
            val events = done.log!!.entries
            assertEquals(listOf(100L),events.filter { it.stage == WorkStage.INTEGRITY }.map { it.count })
            assertEquals(listOf(8L,3L),events.filter { it.stage == WorkStage.GENERATE }.map { it.count })
            assertEquals(listOf(1L,2L),events.filter { it.stage == WorkStage.DRAFT }.map { it.count }.filterNotNull().filter { it > 0 })
            assertFalse(done.log.toString().contains("Open door"))
            assertEquals(original,source.readText())
            old!!.invoke(WorkStage.GENERATE,100L)
            assertEquals(events,HanpaJobs.jobs.states.value.getValue(key).log!!.entries)
        } finally { service.onDestroy(); HanpaJobs.dismiss(app,key) }
    }

    @Test fun reviewOnlyThenExactSelectionIsIsolatedAndNeverReplayed() {
        val key = target()
        val second = HanpaTarget(key.root,"different-profile")
        val files = listOf("a","b").map {
            key.root.resolve("$it/en.properties").apply { parentFile!!.mkdirs(); writeText("x=Find {name}") }
        }
        val previous = review(key)
        assertEquals(2,previous.scan.tables.size)
        fun draft(path: String) = KoreanBuild.projectFile(app.filesDir,key.root,path)
        assertTrue(previous.scan.tables.none { draft(it.path).exists() })
        val table = previous.scan.tables.single { it.path == "b/en.properties" }
        val choice = HanpaRequest.Selected(previous,table)
        assertEquals(HanpaJobs.STALE,HanpaJobs.start(app,second,true,null,choice))
        val calls = java.util.concurrent.atomic.AtomicInteger()
        assertNull(HanpaJobs.start(app,key,true,{ calls.incrementAndGet(); "{name} 찾기" },choice))
        assertNotNull(HanpaJobs.start(app,key,true,null,choice))
        assertNotNull(HanpaJobs.start(app,second,true,null,HanpaRequest.ReviewOnly))
        val service = dispatchHanpaService(key)
        try {
            val completed = done(key)
            val result = requireNotNull(completed.result)
            assertEquals(HanpaMode.SELECTED,result.mode)
            assertEquals(table.path,result.summaries.single().path)
            assertEquals(1,result.summaries.single().ready)
            assertSame(result,HanpaJobs.jobs.states.value[key]?.result)
            assertNull(HanpaJobs.jobs.states.value[second])
            assertTrue(draft(table.path).isFile)
            assertFalse(draft("a/en.properties").exists())
            assertEquals(1,calls.get())
            assertTrue(files.all { it.readText() == "x=Find {name}" })
            assertFalse(completed.log.toString().contains(table.path))
            HanpaJobs.dismiss(app,key,previous)
            assertSame(result,HanpaJobs.jobs.states.value[key]?.result)
            assertEquals(HanpaJobs.STALE,HanpaJobs.start(app,key,true,null,choice))
            files.last().writeText("x=Replace {name}")
            assertThrows(IllegalArgumentException::class.java) { KoreanBuild.reviewedText(key.root,result.scan,table.path) }
        } finally { service.onDestroy(); HanpaJobs.dismiss(app,key) }
    }

    @Test fun changedSourceOrKoreanSiblingRejectsManualSelectionBeforeDraft() {
        for (sibling in listOf(false,true)) {
            val key = target()
            val source = key.root.resolve("localizedText_en.json").apply {
                writeText("""{"items":[{"key":"a","value":"Open"},{"key":"b","value":"Wait %d"}]}""")
            }
            val ko = key.root.resolve("localizedText_ko.json").apply {
                writeText("""{"items":[{"key":"a","value":"열기"},{"key":"b","value":"대기 %s"}]}""")
            }
            val previous = review(key)
            val table = previous.scan.tables.single()
            assertEquals(ko.name,table.reference)
            assertNull(HanpaJobs.start(app,key,true,{ error("stale") },HanpaRequest.Selected(previous,table)))
            if (sibling) ko.writeText(ko.readText().replace("열기","열어"))
            else source.writeText(source.readText().replace("Wait","Stop"))
            val service = dispatchHanpaService(key)
            try {
                val result = requireNotNull(done(key).result)
                assertEquals(HanpaMode.STALE,result.mode)
                assertTrue(result.summaries.isEmpty())
                assertFalse(KoreanBuild.projectFile(app.filesDir,key.root,table.path).exists())
            } finally { service.onDestroy(); HanpaJobs.dismiss(app,key) }
        }
    }

    @Test fun manualCancelPreservesCheckpointAndResumeOnlyTranslatesMissingRows() {
        val key = target()
        val original = "a=Open door\nb=Collect {n}"
        val source = key.root.resolve("strings.properties").apply { writeText(original) }
        fun select(): HanpaRequest.Selected {
            val prior = review(key)
            return HanpaRequest.Selected(prior,prior.scan.tables.single())
        }
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        assertNull(HanpaJobs.start(app,key,true,{
            if (it == "Open door") "문 열기" else {
                entered.countDown()
                check(release.await(10,TimeUnit.SECONDS))
                "{n} 수집"
            }
        },select()))
        val service = dispatchHanpaService(key)
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            val active = HanpaJobs.jobs.states.value.getValue(key)
            assertEquals(1L,active.log!!.entries.last().count)
            CancelGraphicsReceiver().onReceive(app,android.content.Intent(active.id))
        } finally { release.countDown() }
        assertNull(done(key).result)
        service.onDestroy()
        val file = KoreanBuild.projectFile(app.filesDir,key.root,source.name)
        assertEquals(setOf("a"),file.inputStream().use { KoreanProperties.decode(it,source.name) }.rows.keys)
        val calls = mutableListOf<String>()
        assertNull(HanpaJobs.start(app,key,true,{ calls.add(it); "{n} 수집" },select()))
        val resumed = dispatchHanpaService(key)
        try {
            assertEquals(2,done(key).result!!.summaries.single().ready)
            assertEquals(listOf("Collect {n}"),calls)
            assertEquals(original,source.readText())
        } finally { resumed.onDestroy(); HanpaJobs.dismiss(app,key) }
    }

    @Test fun lostReviewRequiresNewSelectionAndValidatesPriorDraftWithoutResubmission() {
        val key = target()
        val path = "en.properties"
        key.root.resolve(path).writeText("x=Find {name}")
        val prior = review(key)
        val choice = HanpaRequest.Selected(prior,prior.scan.tables.single())
        assertNull(HanpaJobs.start(app,key,true,{ "{name} 찾기" },choice) { context,task ->
            assertTrue(HanpaJobs.previous(app,key).contains("원문을 다시 선택"))
            HanpaJobs.execute(context,task) {}
        })
        assertEquals(1,done(key).result!!.summaries.single().ready)
        val draft = KoreanBuild.projectFile(app.filesDir,key.root,path)
        val bytes = draft.readBytes()
        HanpaJobs.jobs.forget(key)
        assertTrue(HanpaJobs.previous(app,key).contains("기존 한패 검토"))
        assertEquals(HanpaJobs.STALE,HanpaJobs.start(app,key,true,null,choice))
        val next = review(key)
        assertNull(HanpaJobs.start(app,key,true,{ error("already saved") },
            HanpaRequest.Selected(next,next.scan.tables.single())))
        val service = dispatchHanpaService(key)
        try {
            assertEquals(1,done(key).result!!.summaries.single().ready)
            assertArrayEquals(bytes,draft.readBytes())
        } finally { service.onDestroy(); HanpaJobs.dismiss(app,key) }
    }

    @Test fun namedQuestionRestrictsTheScanAndNeverGuessesBetweenDuplicateNames() {
        val key = target()
        for (path in listOf("one/en.json","two/en.json","other.json")) {
            key.root.resolve(path).apply { parentFile!!.mkdirs(); writeText("""{"a":"Find {name}"}""") }
        }
        fun ask(text: String): HanpaReview {
            assertNull(HanpaJobs.start(app,key,true,{ "{name} 찾기" },HanpaRequest.Question(text)))
            val service = dispatchHanpaService(key)
            return try { requireNotNull(done(key).result) } finally { service.onDestroy() }
        }
        val options = ask("en.json 한패 만들어줘")
        assertTrue(options.scan.requiresSelection)
        assertTrue(options.summaries.isEmpty())
        val result = ask("two/en.json 한패 만들어줘")
        assertEquals("two/en.json",result.summaries.single().path)
        assertEquals(1,result.summaries.single().ready)
        HanpaJobs.dismiss(app,key)
    }

    @Test fun automaticModelCheckOwnsTheSharedIntentUntilStoppedThenManualReviewDispatches() {
        val key = target()
        key.root.resolve("en.properties").writeText("x=Find {name}")
        val queue = org.robolectric.Shadows.shadowOf(app)
        val model = ModelForeground(ModelTransfer(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)))
        assertTrue(model.request(app,ModelAction.UPDATE,true,true) { _,_,_ -> fail("No network before dispatch") })
        val intent = requireNotNull(queue.peekNextStartedService())
        val ticket = requireNotNull(model.pending(intent.action))
        val released = CountDownLatch(1)
        ticket.job.invokeOnCompletion { released.countDown() }
        val fixture = HanpaServiceFixture()
        try {
            assertEquals(GraphicsAnalysisService::class.java.name,intent.component!!.className)
            assertNotNull(HanpaJobs.start(app,key,true,null,HanpaRequest.ReviewOnly))
            assertNull(HanpaJobs.jobs.pending(intent.action))
            assertFalse(key in HanpaJobs.jobs.states.value)
            assertThrows(IllegalStateException::class.java) { fixture.dispatch(temp.root,key) }
            assertEquals(ticket.id,requireNotNull(queue.nextStartedService).action)
        } finally {
            model.fail(ticket)
            assertTrue(released.await(10,TimeUnit.SECONDS))
        }
        assertNull(HanpaJobs.start(app,key,true,null,HanpaRequest.ReviewOnly))
        try {
            fixture.dispatch(temp.root,key)
            assertEquals(HanpaMode.REVIEW,done(key).result!!.mode)
            assertNull(queue.nextStartedService)
        } finally { fixture.close(temp.root); HanpaJobs.dismiss(app,key) }
    }

    @Test fun mismatchedTicketFailsWithoutDispatchAndReleasesOnlyItsOwnReservation() {
        val key = target()
        key.root.resolve("en.properties").writeText("x=Find {name}")
        val queue = org.robolectric.Shadows.shadowOf(app)
        val stale = android.content.Intent(app,GraphicsAnalysisService::class.java).setAction("old")
        app.startForegroundService(stale)
        assertNull(HanpaJobs.start(app,key,true,null,HanpaRequest.ReviewOnly))
        val id = requireNotNull(HanpaJobs.jobs.states.value[key]?.id)
        assertThrows(AssertionError::class.java) { dispatchHanpaService(key) }
        assertEquals("old",requireNotNull(queue.nextStartedService).action)
        assertEquals(id,requireNotNull(queue.nextStartedService).action)
        assertNull(HanpaJobs.jobs.pending(id))
        assertEquals(WorkStage.FAILED,done(key).log!!.entries.last().stage)
        assertEquals(HanpaMode.REVIEW,review(key).mode)
        HanpaJobs.dismiss(app,key)
    }

    @Test fun abortedClickIsReportedAndOnlyTheOwningFixtureCanReleaseIt() {
        val key = target()
        val other = temp.newFolder()
        val fixture = HanpaServiceFixture()
        assertNull(HanpaJobs.start(app,key,true,null,HanpaRequest.ReviewOnly))
        val id = requireNotNull(HanpaJobs.jobs.states.value[key]?.id)
        fixture.close(other)
        assertNotNull(HanpaJobs.jobs.pending(id))
        assertThrows(AssertionError::class.java) { fixture.close(temp.root) }
        assertNull(HanpaJobs.jobs.pending(id))
        assertEquals(WorkStage.FAILED,done(key).log!!.entries.last().stage)
        val queue = org.robolectric.Shadows.shadowOf(app)
        assertEquals(id,requireNotNull(queue.nextStartedService).action)
        HanpaJobs.dismiss(app,key)
    }

    @Test fun undeliveredGraphicsStartBlocksHanpaOnlyUntilWatchdogReleasesReservation() {
        val key = target()
        val file = key.root.resolve("en.properties").apply { writeText("a=Open door") }
        val original = file.readBytes()
        val graphics = GraphicsTarget(key.root,null,null)
        assertNull(GraphicsJobs.start(app,graphics,true,null,null,null))
        assertNotNull(HanpaJobs.start(app,key,true,null))
        assertFalse(key in HanpaJobs.jobs.states.value)
        finishUndeliveredGraphicsScan(temp.root)

        assertNull(HanpaJobs.start(app,key,true,{ "문 열기" }))
        val service = dispatchHanpaService(key)
        try {
            assertEquals(1,done(key).result!!.summaries.single().ready)
            assertArrayEquals(original,file.readBytes())
        } finally { service.onDestroy(); HanpaJobs.dismiss(app,key) }
    }

    @Test fun foregroundHanpaKeepsCpuAwakeUntilServiceCloses() {
        val key = target()
        val source = key.root.resolve("en.properties").apply { writeText("a=Open door") }
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        assertNull(HanpaJobs.start(app,key,true,{
            entered.countDown()
            check(release.await(10,TimeUnit.SECONDS))
            "문 열기"
        }))
        val service = dispatchHanpaService(key)
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            val lock = requireNotNull(org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock())
            assertTrue(lock.isHeld)
            release.countDown()
            assertEquals(1,done(key).result!!.summaries.single().ready)
            assertEquals("a=Open door",source.readText())
            service.onDestroy()
            assertFalse(lock.isHeld)
        } finally {
            release.countDown()
            service.onDestroy()
            done(key)
            HanpaJobs.dismiss(app,key)
        }
    }

    @Test fun notificationCancellationRejectsLateJsonAndResumeUsesOnlyCurrentRows() {
        val key = target()
        val file = key.root.resolve("en.json")
        val raw = """{"first":"Open door","second":"Collect {n}"}"""
        file.writeText(raw)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        assertNull(start(key) {
            if (it == "Open door") "문 열기" else {
                entered.countDown()
                check(release.await(10,TimeUnit.SECONDS))
                "{n} 수집"
            }
        })
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            val state = HanpaJobs.jobs.states.value.getValue(key)
            assertTrue(state.message.contains("1/2 · 실패 0"))
            assertFalse(state.message.contains("Collect") || state.message.contains(file.name))
            assertNotNull(start(key,null))
            assertNotNull(GraphicsJobs.start(app,GraphicsTarget(key.root,null,null),true,null,null) { _,_ -> error("busy") })
            assertThrows(IllegalStateException::class.java) {
                LocalAiSlot.inference({ error("busy") }) { fail("interactive must not enter") }
            }
            val receiver = CancelGraphicsReceiver()
            receiver.onReceive(app,android.content.Intent("stale"))
            assertFalse(HanpaJobs.jobs.states.value.getValue(key).stopping)
            receiver.onReceive(app,android.content.Intent(requireNotNull(state.id)))
        } finally { release.countDown() }
        val stopped = done(key)
        assertNull(stopped.result)
        assertEquals(HanpaJobs.CANCELLED,stopped.message)
        assertEquals(raw,file.readText())
        val project = KoreanBuild.projectFile(app.filesDir,key.root,file.name)
        assertEquals(1,project.inputStream().use { KoreanProperties.decode(it,file.name) }.rows.size)
        HanpaJobs.jobs.forget(key)
        assertEquals(HanpaJobs.CANCELLED,HanpaJobs.previous(app,key))
        val calls = mutableListOf<String>()
        assertNull(start(key) { calls.add(it); "{n} 수집" })
        assertEquals(2,done(key).result!!.summaries.single().ready)
        assertEquals(listOf("Collect {n}"),calls)
        file.writeText(raw.replace("Open door","Find {name}"))
        calls.clear()
        assertNull(start(key) { calls.add(it); "누락" })
        val summary = done(key).result!!.summaries.single()
        assertEquals(1,summary.ready)
        assertEquals(1,summary.failed)
        assertEquals(listOf("Find {name}"),calls)
        assertEquals(raw.replace("Open door","Find {name}"),file.readText())
        HanpaJobs.dismiss(app,key)
    }

    @Test fun automaticReviewReusesValidatedCheckpointEvenWhenTheModelIsUnavailable() {
        val key = target()
        val original = "a=Find {name}\nb=Collect {n}"
        val source = key.root.resolve("en.properties").apply { writeText(original) }
        try {
            val project = KoreanBuild.projectFile(app.filesDir,key.root,source.name)
            assertNull(start(key,null))
            val fresh = done(key).result!!
            assertTrue(fresh.needsModel)
            assertTrue(fresh.summaries.isEmpty())
            assertFalse(project.exists())
            assertNull(start(key) { if ("{name}" in it) "{name} 찾기" else "{n} 수집" })
            assertEquals(2,done(key).result!!.summaries.single().ready)
            val stored = project.readBytes()
            HanpaJobs.jobs.forget(key)
            assertNull(start(key,null))
            val complete = done(key).result!!
            assertFalse(complete.needsModel)
            assertEquals(2,complete.summaries.single().ready)
            assertArrayEquals(stored,project.readBytes())
            val revised = original.replace("Collect {n}","Unseal ancient vault {n}")
            source.writeText(revised)
            assertNull(start(key,null))
            val partial = done(key).result!!
            assertTrue(partial.needsModel)
            assertEquals(1,partial.summaries.single().ready)
            assertEquals(2,partial.summaries.single().total)
            assertArrayEquals(stored,project.readBytes())
            assertEquals(revised,source.readText())
        } finally { HanpaJobs.dismiss(app,key) }
    }

    @Test fun detachedBatchHasExactCountsAndKeepsGameFilesUntouched() {
        val key = target()
        val dir = key.root.resolve("locales/en").apply { mkdirs() }
        val first = dir.resolve("dialogue.properties").apply { writeText("a=Find {name}") }
        val second = dir.resolve("menu.properties").apply { writeText("b=Collect {n}") }
        assertNull(start(key) { source ->
            LocalAiSlot.inference({ error("owner") }) { if ("{name}" in source) "{name} 찾기" else "변수 누락" }
        })
        val state = done(key)
        assertEquals(2,state.result!!.summaries.size)
        assertEquals("검토 가능 1/2 · 실패 1 · 게임 파일 변경 없음",state.message)
        assertEquals("a=Find {name}",first.readText())
        assertEquals("b=Collect {n}",second.readText())
        assertSame(state.result,HanpaJobs.jobs.states.value.getValue(key).result)
        HanpaJobs.dismiss(app,key)
    }

    @Test fun deniedStartPressureAndGameLaunchNeverRunUnapprovedWork() {
        val key = target()
        assertNotNull(HanpaJobs.start(app,key,false,null) { _,_ -> fail() })
        LocalAiSlot.inference({ error("unexpected") }) { assertNotNull(start(key,null)) }
        assertNull(HanpaJobs.start(app,key,true,null) { _,_ -> throw SecurityException("private") })
        assertNull(done(key).result)
        assertFalse(done(key).message.contains("private"))
        assertNull(HanpaJobs.stopReason(false,false,100,10,0))
        assertEquals(HanpaJobs.MEMORY,HanpaJobs.stopReason(false,false,10,10,0))
        assertEquals(HanpaJobs.MEMORY,HanpaJobs.stopReason(false,true,100,10,0))
        assertEquals(HanpaJobs.TIMEOUT,HanpaJobs.stopReason(false,false,100,10,1_800_000))
        assertEquals(HanpaJobs.CANCELLED,HanpaJobs.stopReason(true,false,100,10,0))
        assertNull(HanpaJobs.start(app,key,true,null) { context,task ->
            AiGameGate.cancelForGame()
            HanpaJobs.execute(context,task) {}
        })
        assertEquals(HanpaJobs.CANCELLED,done(key).message)
        assertNull(done(key).result)
        HanpaJobs.dismiss(app,key)
    }

    @Test fun detachedObserverCanRejoinAndReadCompletedReviewWithoutNewModelCall() {
        val key = target()
        val original = "a=Find {name}"
        val file = key.root.resolve("en.properties").apply { writeText(original) }
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = java.util.concurrent.atomic.AtomicInteger()
        assertNull(start(key) {
            calls.incrementAndGet()
            entered.countDown()
            check(release.await(10,TimeUnit.SECONDS))
            "{name} 찾기"
        })
        fun reopen() = runBlocking { HanpaJobs.jobs.states.first().getValue(key) }
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            val first = requireNotNull(reopen().id)
            assertEquals(first,reopen().id)
            assertTrue(HanpaJobs.previous(app,key).contains("완료를 확인하지 못했어요"))
            assertNotNull(start(key,null))
        } finally { release.countDown() }
        val completed = requireNotNull(done(key).result)
        assertEquals(1,completed.summaries.single().ready)
        assertSame(completed,reopen().result)
        assertEquals(1,calls.get())
        assertEquals(original,file.readText())
        HanpaJobs.jobs.forget(key)
        assertTrue(HanpaJobs.previous(app,key).contains("다시 확인"))
        HanpaJobs.dismiss(app,key)
        assertEquals("",HanpaJobs.previous(app,key))
    }

    @Test fun cancellationBeforeServiceDispatchReleasesReservationAndDoesNotReplayOldReview() {
        val key = target()
        key.root.resolve("en.properties").writeText("a=Find {name}")
        assertNull(start(key) { "{name} 찾기" })
        assertNotNull(done(key).result)
        val project = KoreanBuild.projectFile(app.filesDir,key.root,"en.properties")
        val original = project.readBytes()
        assertNull(HanpaJobs.start(app,key,true,{ error("no inference") }) { context,task ->
            assertNull(HanpaJobs.jobs.states.value.getValue(key).result)
            HanpaJobs.jobs.cancel(task.id,HanpaJobs.CANCELLED)
            HanpaJobs.execute(context,task) {}
        })
        val state = done(key)
        assertNull(state.result)
        assertEquals(HanpaJobs.CANCELLED,state.message)
        assertArrayEquals(original,project.readBytes())
        assertNull(start(key) { error("valid saved row must not be regenerated") })
        assertEquals(1,done(key).result!!.summaries.single().ready)
        assertArrayEquals(original,project.readBytes())
        HanpaJobs.dismiss(app,key)
    }

    @Test fun modelPressureAndDeadlineStopRemainingRequestsAndPreserveCheckpoint() {
        for (hint in listOf(AppEventLog.Hint.WORKER_LOW_MEMORY, AppEventLog.Hint.ENGINE_DEADLINE,
            AppEventLog.Hint.BUDGET, AppEventLog.Hint.ENGINE_RSS, AppEventLog.Hint.PEAK,
            AppEventLog.Hint.WORKER_LOST, AppEventLog.Hint.WORKER_DIED, AppEventLog.Hint.WORKER_NATIVE_CRASH,
            AppEventLog.Hint.WORKER_BINDING, AppEventLog.Hint.WORKER_START,
            AppEventLog.Hint.MODEL_FILE, AppEventLog.Hint.NO_MODEL, AppEventLog.Hint.ENGINE_CONTEXT)) {
            val key = target()
            val original = "a=Open door\nb=Collect {n}\nc=Find {name}"
            val source = key.root.resolve("en.properties").apply { writeText(original) }
            val calls = mutableListOf<String>()
            assertNull(start(key) {
                calls.add(it)
                if (it == "Open door") "문 열기" else throw AppEventLog.ModelFailure(hint)
            })
            val state = done(key)
            assertNull(state.result)
            assertTrue(state.message.endsWith("[DD-PATCH-TRANSLATE-${hint.name}]"))
            assertTrue(AppEventLog.read(app).orEmpty().contains("[DD-PATCH-TRANSLATE-${hint.name}]"))
            assertEquals(listOf("Open door","Collect {n}"),calls)
            val project = KoreanBuild.projectFile(app.filesDir,key.root,source.name)
            val rows = project.inputStream().use { KoreanProperties.decode(it,source.name) }.rows
            assertEquals(setOf("a"),rows.keys)
            assertEquals(original,source.readText())
            HanpaJobs.dismiss(app,key)
        }
    }
    @Test fun localInferenceAllocationFailurePersistsTypedReasonAndResumesSavedRows() {
        val key = target()
        val original = "a=Open door\nb=Collect {n}\nc=Find {name}"
        val source = key.root.resolve("en.properties").apply { writeText(original) }
        val calls = mutableListOf<String>()
        try {
            assertNull(start(key) {
                calls.add(it)
                if (it == "Open door") "문 열기" else throw OutOfMemoryError("private model input")
            })
            val failed = done(key)
            assertNull(failed.result)
            assertTrue(failed.message.endsWith("[DD-PATCH-TRANSLATE-MEMORY]"))
            assertEquals(listOf("Open door","Collect {n}"),calls)
            val log = AppEventLog.read(app).orEmpty()
            assertTrue(log.contains("[DD-PATCH-TRANSLATE-MEMORY]"))
            assertFalse(log.contains("private model input"))
            assertFalse(log.contains(source.absolutePath))
            val project = KoreanBuild.projectFile(app.filesDir,key.root,source.name)
            assertEquals(setOf("a"),project.inputStream().use { KoreanProperties.decode(it,source.name) }.rows.keys)
            assertEquals(original,source.readText())
            calls.clear()
            assertNull(start(key) {
                calls.add(it)
                if (it.contains("{n}")) "{n}개 수집" else "{name} 찾기"
            })
            assertEquals(3,done(key).result!!.summaries.single().ready)
            assertEquals(2,calls.size)
            assertTrue(calls.none { it == "Open door" })
            assertEquals(original,source.readText())
        } finally { HanpaJobs.dismiss(app,key) }
    }
    @Test fun isolatedInvalidModelOutputDoesNotStopTheRemainingRows() {
        val key = target()
        val original = "a=Open door\nb=Collect {n}\nc=Find {name}"
        val source = key.root.resolve("en.properties").apply { writeText(original) }
        val calls = mutableListOf<String>()
        try {
            assertNull(start(key) {
                calls.add(it)
                when (it) {
                    "Open door" -> "문 열기"
                    "Collect {n}" -> throw AppEventLog.ModelFailure(AppEventLog.Hint.MODEL_OUTPUT)
                    else -> "{name} 찾기"
                }
            })
            val summary = done(key).result!!.summaries.single()
            assertEquals(2,summary.ready)
            assertEquals(1,summary.failed)
            assertEquals(AppEventLog.Hint.MODEL_OUTPUT,summary.firstFailure)
            assertEquals(listOf("Open door","Collect {n}","Find {name}"),calls)
            assertEquals(original,source.readText())
        } finally { HanpaJobs.dismiss(app,key) }
    }
    @Test fun exactLocalePairReusesOnlyMatchedKoreanAndDoesNotMaskUnmatchedSource() {
        for (paths in listOf("en.properties" to "ko.properties",
            "locales/en/dialogue.properties" to "locales/ko/dialogue.properties")) {
            val key=target()
            val english="a=Find {name}\nb=Wait %d"
            val partial="a={name} 찾기"
            val source=key.root.resolve(paths.first).apply { parentFile!!.mkdirs(); writeText(english) }
            val korean=key.root.resolve(paths.second).apply { parentFile!!.mkdirs(); writeText(partial) }
            val calls=mutableListOf<String>()
            try {
                assertNull(start(key) { calls.add(it); "%d 대기" })
                val result=requireNotNull(done(key).result)
                assertFalse(result.alreadyKorean)
                assertEquals(paths.second,result.scan.tables.single().reference)
                assertEquals(1,result.scan.tables.single().matched)
                assertEquals(2,result.summaries.single().ready)
                assertEquals(listOf("Wait %d"),calls)
                assertEquals(english,source.readText())
                assertEquals(partial,korean.readText())
            } finally { HanpaJobs.dismiss(app,key) }
        }
    }

    @Test fun unrelatedOrMismatchedKoreanNeverClaimsWholeSourceIsCovered() {
        for (path in listOf("other/ko.properties","ko.properties")) {
            val key=target()
            val source=key.root.resolve("en.properties").apply { writeText("dialogue=Find {name}") }
            val korean=key.root.resolve(path).apply { parentFile!!.mkdirs(); writeText("menu=메뉴") }
            try {
                assertNull(start(key) { error("unrelated locale needs explicit choice") })
                val result=requireNotNull(done(key).result)
                assertFalse(result.alreadyKorean)
                assertTrue(result.scan.koreanTextFound)
                assertNull(result.scan.tables.single().reference)
                assertTrue(result.summaries.isEmpty())
                assertFalse(KoreanBuild.projectFile(app.filesDir,key.root,source.name).exists())
                assertEquals("dialogue=Find {name}",source.readText())
                assertEquals("menu=메뉴",korean.readText())
            } finally { HanpaJobs.dismiss(app,key) }
        }
    }

}
