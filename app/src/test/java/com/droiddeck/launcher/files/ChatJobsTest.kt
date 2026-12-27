package com.droiddeck.launcher.files

import android.app.ActivityManager
import android.app.Application
import android.content.Intent
import com.droiddeck.launcher.session.AppEventLog
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

internal fun dispatchChatService(low: Boolean = false): GraphicsAnalysisService {
    val intent = requireNotNull(shadowOf(RuntimeEnvironment.getApplication()).nextStartedService)
    assertEquals(GraphicsAnalysisService::class.java.name,intent.component!!.className)
    assertNull(intent.extras)
    assertNotNull(ChatJobs.jobs.pending(intent.action))
    val service = Robolectric.buildService(GraphicsAnalysisService::class.java).create().get()
    shadowOf(requireNotNull(service.getSystemService(ActivityManager::class.java))).setMemoryInfo(
        ActivityManager.MemoryInfo().apply {
            totalMem = 8L shl 30
            availMem = 3L shl 30
            threshold = 512L shl 20
            lowMemory = low
        })
    service.onStartCommand(intent,0,1)
    return service
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ChatJobsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val store by lazy { ConversationStore(app,"one") }
    private fun start(local: (String,String) -> String) =
        ChatJobs.start(app,store,true,"private-input","old",true,local)
    private fun done() = runBlocking {
        withTimeout(10000) { ChatJobs.jobs.states.first { it[store.key]?.id == null }.getValue(store.key) }
    }

    @Test fun serviceSavesOneValidatedPairAndIsolatesConversations() {
        val other = ConversationStore(app,"other")
        assertNull(start { q,h -> check(q == "private-input" && h == "old"); "private-output" })
        val queued = ChatJobs.jobs.states.value.getValue(store.key)
        assertEquals("private-input",queued.result?.question)
        assertTrue(store.pending)
        assertNull(ChatJobs.jobs.states.value[other.key])
        assertNotNull(ChatJobs.start(app,other,true,"other","",false,null))
        dispatchChatService()
        val state = done()
        assertTrue(state.result!!.saved)
        assertEquals(WorkStage.DONE,state.log!!.entries.last().stage)
        assertFalse(state.log.toString().contains("private"))
        assertEquals(listOf("private-input","private-output"),ConversationStore(app,"one").load().map { it.second })
        assertTrue(other.load().isEmpty())
        assertNull(ChatJobs.jobs.pending(queued.id))
    }

    @Test fun realOfflineEntryRejectsMissingModelWithoutSavingOrDownloading() {
        assertFalse(OfflineAi.available(app))
        assertNull(ChatJobs.start(app,store,true,"private-input","",true,null))
        dispatchChatService()
        val state = done()
        assertEquals("DD-CHAT-REPLY-NO_MODEL",state.result?.code)
        assertEquals("private-input",state.result?.question)
        assertTrue(store.load().isEmpty())
        assertFalse(ModelDownloads.state.value.busy)
    }

    @Test fun localAllocationFailureKeepsQuestionAndTypedLogForRetry() {
        assertNull(start { _,_ -> throw OutOfMemoryError("private-memory-fixture") })
        dispatchChatService()
        val failed = done()
        assertEquals(ChatJobs.MEMORY,failed.message)
        assertEquals("DD-CHAT-REPLY-MEMORY",failed.result?.code)
        assertEquals("private-input",failed.result?.question)
        assertEquals(WorkStage.FAILED,failed.log!!.entries.last().stage)
        assertTrue(store.load().isEmpty())
        val log = AppEventLog.read(app).orEmpty()
        assertTrue(log.contains("DD-CHAT-REPLY-MEMORY"))
        assertFalse(log.contains("private-memory-fixture"))
        assertFalse(log.contains("private-input"))
        assertFalse(log.contains("WORKER_LOW_MEMORY"))
        assertNull(start { _,_ -> "private-output" })
        dispatchChatService()
        assertTrue(done().result!!.saved)
        assertEquals(listOf("private-input","private-output"),store.load().map { it.second })
    }

    @Test fun modelCancellationWithoutGameStartDoesNotReportGameLaunch() {
        assertNull(start { _,_ -> throw java.util.concurrent.CancellationException("private-cancel-fixture") })
        dispatchChatService()
        val state = done()
        assertEquals(ChatJobs.CANCELLED,state.message)
        assertEquals(WorkStage.CANCELLED,state.log!!.entries.last().stage)
        assertEquals("private-input",state.result?.question)
        assertTrue(store.load().isEmpty())
        assertFalse(AppEventLog.read(app).orEmpty().contains("private-cancel-fixture"))
    }

    @Test fun savedPairReplacesOldestRowsTogetherAndClearsInterruptionMarker() {
        repeat(60) { store.append("AI",it.toString()) }
        store.pending = true
        store.saveReply("q","a")
        val reopened = ConversationStore(app,"one")
        assertFalse(reopened.pending)
        assertEquals(60,reopened.load().size)
        assertEquals("2",reopened.load().first().second)
        assertEquals(listOf("q","a"),reopened.load().takeLast(2).map { it.second })
        reopened.days = 0
        assertTrue(store.load().isEmpty())
    }

    @Test fun noStorageAndMalformedResponsePreservePrivacyAndAllowRetry() {
        store.days = 0
        assertNull(start { _,_ -> "{\"tool\":\"private\"}" })
        dispatchChatService()
        val failed = done()
        assertEquals("DD-CHAT-REPLY-MODEL_OUTPUT",failed.result!!.code)
        assertEquals("private-input",failed.result.question)
        assertFalse(AppEventLog.read(app).orEmpty().contains("private"))
        assertNull(start { _,_ -> "private-output" })
        dispatchChatService()
        assertEquals("private-output",done().result?.answer)
        assertTrue(store.load().isEmpty())
        ChatJobs.jobs.forget(store.key)
        assertNull(ChatJobs.jobs.states.value[store.key])
    }

    @Test fun receiverRejectsLateReplyAndHoldsSlotUntilWorkerReturns() {
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        assertNull(start { _,_ -> entered.countDown(); resume.await(10,TimeUnit.SECONDS); "late" })
        dispatchChatService()
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            val id = ChatJobs.jobs.states.value.getValue(store.key).id
            CancelGraphicsReceiver().onReceive(app,Intent(id))
            assertNotNull(start { _,_ -> error("duplicate") })
            assertNull(GraphicsJobs.jobs.reserve(GraphicsTarget(app.filesDir,null,null),true,true,"") { error("graphics") })
            assertNull(HanpaJobs.jobs.reserve(HanpaTarget(app.filesDir,"test"),true,true,"") { error("hanpa") })
            assertFalse(ModelDownloads.foreground.request(app,ModelAction.VERIFY,false,true) { _,_,_ -> error("model") })
            val target = UnityTarget(app.filesDir,UnityToolGuide(UnityToolGuide.Runtime.MONO,false),null,null)
            assertNotNull(UnityJobs.start(app,target,UnityRequest(UnityAction.REVIEW),true))
            assertNull(UnityJobs.states.value[target])
        } finally { resume.countDown() }
        assertEquals(ChatJobs.CANCELLED,done().message)
        assertEquals("private-input",done().result?.question)
        assertTrue(store.load().isEmpty())
    }

    @Test fun visibilityMemoryEpochAndWatchdogNeverSubmit() {
        assertNotNull(ChatJobs.start(app,store,false,"q","",true,null))
        var calls = 0
        assertNull(start { _,_ -> calls++; "late" })
        dispatchChatService(true)
        assertEquals(ChatJobs.MEMORY,done().message)
        assertNull(start { _,_ -> calls++; "late" })
        AiGameGate.cancelForGame()
        dispatchChatService()
        assertEquals(WorkStage.CANCELLED,done().log!!.entries.last().stage)
        assertNull(start { _,_ -> calls++; "late" })
        val task = requireNotNull(ChatJobs.jobs.pending(ChatJobs.jobs.states.value[store.key]?.id))
        ChatJobs.fail(task)
        assertNull(ChatJobs.jobs.pending(task.id))
        assertEquals(0,calls)
        assertTrue(store.load().isEmpty())
        assertNotNull(ChatJobs.stopReason(false,false,10,1,ChatJobs.LIMIT))
    }

    @Test fun gameAgentRestoresReadOnlyReviewAndRejectsChangedSource() {
        val root = app.cacheDir.resolve("game-review").apply { mkdirs() }
        val file = root.resolve("settings.ini").apply { writeText("fps=60\n") }
        val target = GameQuestion(root,"one","Game","123",null)
        var calls = 0
        assertNull(ChatJobs.start(app,store,true,"private-input","",true,{ _,data ->
            if (calls++ == 0) """{"tool":"read_text","id":1}"""
            else {
                assertTrue(data.contains("fps=60"))
                """{"tool":"restore_transaction","id":1}"""
            }
        },target))
        assertNotNull(start { _,_ -> error("duplicate") })
        dispatchChatService()
        val state = done()
        val reply = requireNotNull(state.result?.game)
        assertEquals("restore_transaction",reply.answer.review)
        assertEquals(WorkStage.REVIEW,state.log!!.entries.last().stage)
        assertFalse(state.log.toString().contains(file.name))
        assertFalse(state.log.toString().contains("private-input"))
        assertEquals("fps=60\n",file.readText())
        assertTrue(reply.current(app,target))
        assertFalse(reply.current(app,target.copy(identity = "other")))
        assertTrue(ConversationStore(app,"other").load().isEmpty())
        file.writeText("fps=90\n")
        assertFalse(reply.current(app,target))
        assertEquals("fps=90\n",file.readText())
        assertEquals(2,calls)
    }

    @Test fun gameFpsReviewIsBoundToLaunchAndNeverAppliesOnDelivery() {
        val root = app.cacheDir.resolve("game-fps").apply { mkdirs() }
        root.resolve("settings.ini").writeText("fps=60\n")
        val target = GameQuestion(root,"one","Game","123",null)
        assertNull(ChatJobs.start(app,store,true,"question","",true,{ _,_ ->
            """{"tool":"propose_fps_limit","id":30}"""
        },target))
        dispatchChatService()
        val reply = requireNotNull(done().result?.game)
        val limit = requireNotNull(reply.limit)
        assertEquals(30,limit.after)
        val prefs = app.getSharedPreferences("session",0)
        assertFalse(prefs.contains(limit.key))
        assertFalse(reply.current(app,target.copy(launchId = "456")))
        assertTrue(reply.current(app,target))
        prefs.edit().putInt(limit.key,60).commit()
        assertFalse(reply.current(app,target))
        assertTrue(runCatching { RuntimeReview.apply(app,"123",limit) }.isFailure)
        assertEquals(60,prefs.getInt(limit.key,0))
    }

    @Test fun gameQuestionStopsBeforeInferenceOnPressureEpochOrUserCancel() {
        val target = GameQuestion(app.cacheDir,"one","Game","123",null)
        var calls = 0
        fun send() = assertNull(ChatJobs.start(app,store,true,"keep","",false,{ _,_ ->
            calls++
            "late reply"
        },target))
        send()
        dispatchChatService(true)
        assertEquals(ChatJobs.MEMORY,done().message)
        send()
        AiGameGate.cancelForGame()
        dispatchChatService()
        assertEquals(WorkStage.CANCELLED,done().log!!.entries.last().stage)
        send()
        ChatJobs.jobs.cancel(ChatJobs.jobs.states.value[store.key]?.id,ChatJobs.CANCELLED)
        dispatchChatService()
        assertEquals("keep",done().result?.question)
        assertEquals(ChatJobs.CANCELLED,done().message)
        assertEquals(0,calls)
        assertTrue(store.load().isEmpty())
    }

    @Test fun gameModUsesValidatedLocalDraftAndBlocksStaleApproval() {
        val root = app.cacheDir.resolve("game-mod").apply { mkdirs() }
        val source = root.resolve("settings.ini").apply { writeText("fps=60\n") }
        val target = GameQuestion(root,"one","Game","123",null)
        var calls = 0
        assertNull(ChatJobs.start(app,store,true,"question","",true,{ _,data ->
            if (calls++ == 0) """{"tool":"propose_config_patch","id":1}"""
            else {
                assertEquals("fps=60\n",data)
                """{"section":null,"updates":{"fps":"30"}}"""
            }
        },target))
        dispatchChatService()
        val state = done()
        val reply = requireNotNull(state.result?.game)
        val draft = requireNotNull(reply.draft)
        assertTrue(state.log!!.entries.any { it.stage == WorkStage.MOD_PLAN })
        assertEquals("fps=30\n",draft.preview.proposed)
        assertEquals("fps=60\n",source.readText())
        assertTrue(reply.current(app,target))
        assertEquals(2,calls)
        source.writeText("fps=90\n")
        assertFalse(reply.current(app,target))
        assertTrue(runCatching { ModStudio.install(app,root,draft) }.isFailure)
        assertEquals("fps=90\n",source.readText())
    }

    @Test fun destroyedServiceCannotPublishLateGameReplyOrResubmit() {
        val root = app.cacheDir.resolve("service-loss").apply { mkdirs() }
        val target = GameQuestion(root,"one","Game","123",null)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        var calls = 0
        assertNull(ChatJobs.start(app,store,true,"keep","",false,{ _,_ ->
            calls++
            entered.countDown()
            release.await(10,TimeUnit.SECONDS)
            "late answer"
        },target))
        val id = requireNotNull(ChatJobs.jobs.states.value[store.key]?.id)
        val service = dispatchChatService()
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            service.onDestroy()
        } finally { release.countDown() }
        val state = done()
        assertEquals(WorkStage.CANCELLED,state.log!!.entries.last().stage)
        assertEquals("keep",state.result?.question)
        assertNull(state.result?.game)
        assertNull(ChatJobs.jobs.pending(id))
        assertTrue(store.load().isEmpty())
        assertEquals(1,calls)
    }
    @Test fun disabledHistoryRejectsPairAndKeepsInFlightAnswerAvailable() {
        assertTrue(store.saveReply("old question","old answer"))
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        assertNull(start { _,_ -> entered.countDown(); release.await(10,TimeUnit.SECONDS); "private-output" })
        dispatchChatService()
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            val reopened = ConversationStore(app,"one")
            reopened.days = 0
            assertTrue(reopened.load().isEmpty())
            assertFalse(reopened.saveReply("must-not-save","must-not-save"))
        } finally { release.countDown() }
        val state = done()
        assertEquals(WorkStage.DONE,state.log!!.entries.last().stage)
        assertFalse(state.result!!.saved)
        assertEquals("private-output",state.result.answer)
        assertTrue(store.load().isEmpty())
        assertFalse(AppEventLog.read(app).orEmpty().contains("private-output"))
    }
}
