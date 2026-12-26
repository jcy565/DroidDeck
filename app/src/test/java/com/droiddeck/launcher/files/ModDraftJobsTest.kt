package com.droiddeck.launcher.files

import android.app.ActivityManager
import android.app.Application
import android.content.Intent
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

internal fun dispatchModDraft(low: Boolean = false): GraphicsAnalysisService {
    val intent = requireNotNull(shadowOf(RuntimeEnvironment.getApplication()).nextStartedService)
    assertEquals(GraphicsAnalysisService::class.java.name,intent.component!!.className)
    assertNull(intent.extras)
    assertNotNull(ModDraftJobs.jobs.pending(intent.action))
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
class ModDraftJobsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val root by lazy { app.cacheDir.resolve("mod-fixture").apply { mkdirs() } }
    private val target by lazy { ModTarget(root,"settings.ini","game") }
    private val original = "fps=60\n"
    private val file by lazy { root.resolve(target.path).apply { writeText(original) } }
    private val proposal = """{"section":null,"updates":{"fps":"30"}}"""
    private val jobs = ModDraftJobs.jobs
    private fun start(local: () -> String) =
        ModDraftJobs.start(app,target,true,"private request",file.readText(),local)
    private fun done() = runBlocking {
        withTimeout(10000) { jobs.states.first { it[target]?.id == null }.getValue(target) }
    }

    @Test fun reentryChecksTargetAndSourceAndNeverAutoApplies() {
        assertNull(start { proposal })
        assertNotNull(start { error("duplicate") })
        assertNotNull(ChatJobs.start(app,ConversationStore(app,"other"),true,"q","",true,null))
        dispatchModDraft()
        val state = done()
        val turn = requireNotNull(state.result)
        assertEquals("private request",turn.request)
        assertEquals("fps=30\n",ModDraftJobs.review(target,turn)?.preview?.proposed)
        assertEquals(original,file.readText())
        assertEquals(WorkStage.REVIEW,state.log!!.entries.last().stage)
        assertFalse(state.log.toString().contains(target.path))
        assertFalse(state.log.toString().contains(turn.request))
        for (other in listOf(target.copy(identity="other"),target.copy(path="other.ini"),target.copy(root=app.filesDir))) {
            assertNull(jobs.states.value[other])
            assertNull(ModDraftJobs.review(other,turn))
        }
        file.writeText("fps=90\n")
        assertNull(ModDraftJobs.review(target,turn))
        assertTrue(runCatching { ModStudio.install(app,root,turn.draft!!) }.isFailure)
        assertEquals("fps=90\n",file.readText())
    }

    @Test fun changedBeforeAndDuringGenerationCannotBecomeAReview() {
        assertNull(start { error("stale") })
        file.writeText("fps=40\n")
        dispatchModDraft()
        assertEquals(ModDraftJobs.STALE,done().message)
        file.writeText(original)
        assertNull(start { file.writeText("fps=90\n"); proposal })
        dispatchModDraft()
        assertEquals(ModDraftJobs.STALE,done().message)
        assertNull(done().result?.draft)
    }

    @Test fun receiverAndServiceDestructionDiscardLateDraft() {
        for (destroy in listOf(false,true)) {
            val entered = CountDownLatch(1)
            val resume = CountDownLatch(1)
            assertNull(start { entered.countDown(); resume.await(10,TimeUnit.SECONDS); proposal })
            val id = requireNotNull(jobs.states.value[target]?.id)
            val service = dispatchModDraft()
            try {
                assertTrue(entered.await(5,TimeUnit.SECONDS))
                if (destroy) service.onDestroy() else CancelGraphicsReceiver().onReceive(app,Intent(id))
            } finally { resume.countDown() }
            assertEquals(WorkStage.CANCELLED,done().log!!.entries.last().stage)
            assertEquals("private request",done().result?.request)
            assertNull(done().result?.draft)
            assertNull(jobs.pending(id))
            assertEquals(original,file.readText())
        }
    }

    @Test fun pressureEpochAndInvalidInputsNeverInfer() {
        var calls = 0
        val local = { calls++; proposal }
        assertNotNull(ModDraftJobs.start(app,target,false,"q",original,local))
        assertNotNull(ModDraftJobs.start(app,target,true,"q","a".repeat(2201),local))
        assertNull(start(local))
        dispatchModDraft(true)
        assertEquals(ModDraftJobs.MEMORY,done().message)
        assertNull(start(local))
        AiGameGate.cancelForGame()
        dispatchModDraft()
        assertEquals(WorkStage.CANCELLED,done().log!!.entries.last().stage)
        assertEquals(0,calls)
    }
}
