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

internal fun dispatchChatService(low: Boolean = false) {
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
}
