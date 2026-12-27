package com.droiddeck.launcher.files

import android.app.ActivityManager
import android.app.Application
import android.content.Intent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// Robolectric records foreground starts without delivering onStartCommand.
internal fun dispatchUnityService(lowMemory: Boolean = false) {
    val intent = requireNotNull(shadowOf(RuntimeEnvironment.getApplication()).nextStartedService)
    assertEquals(GraphicsAnalysisService::class.java.name,intent.component!!.className)
    assertNotNull(UnityJobs.pending(intent.action))
    val service = Robolectric.buildService(GraphicsAnalysisService::class.java).create().get()
    shadowOf(requireNotNull(service.getSystemService(ActivityManager::class.java))).setMemoryInfo(
        ActivityManager.MemoryInfo().apply {
            totalMem = 8L shl 30
            availMem = 3L shl 30
            threshold = 512L shl 20
            this.lowMemory = lowMemory
        })
    service.onStartCommand(intent,0,1)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class UnityJobsTest {
    @get:Rule val temp = TemporaryFolder()
    private val app get() = RuntimeEnvironment.getApplication()
    private fun game(): UnityTarget {
        val root = temp.newFolder().canonicalFile
        val epic = UnitySetupDiagnosisTest().epicFixture(root)
        return UnityTarget(root,requireNotNull(UnityToolGuide.detect(root)),epic,null)
    }
    private fun done(key: UnityTarget) = runBlocking {
        withTimeout(10000) { UnityJobs.states.first { key in it && it[key]?.id == null }.getValue(key) }
    }
    private fun review(key: UnityTarget, google: Boolean = false): UnityResult {
        assertNull(UnityJobs.start(app,key,UnityRequest(UnityAction.REVIEW,google = google),true))
        dispatchUnityService()
        val state = done(key)
        assertEquals(WorkStage.REVIEW,state.log?.entries?.last()?.stage)
        assertFalse(key.root.resolve("BepInEx").exists())
        return requireNotNull(state.result)
    }

    @Test fun reviewCannotBeTransferredReplayedOrUsedWithoutConsent() {
        val a = game()
        val b = game()
        val result = review(a,true)
        val install = UnityRequest(UnityAction.INSTALL,result,offline = true)
        assertNotNull(UnityJobs.start(app,b,install,true))
        assertNotNull(UnityJobs.start(app,a.copy(scope = "420"),install,true))
        var fetched = false
        assertNull(UnityJobs.start(app,a,install,true) { _,_,_ -> fetched = true; byteArrayOf() })
        dispatchUnityService()
        assertEquals(WorkStage.FAILED,done(a).log?.entries?.last()?.stage)
        assertFalse(fetched)
        assertNotNull(UnityJobs.start(app,a,install.copy(transfer = true),true))
        assertFalse(a.root.resolve("BepInEx").exists())
        assertFalse(b.root.resolve("BepInEx").exists())
    }

    @Test fun detachedDownloadKeepsReservationUntilCancellationAndRejectsLateBytes() {
        val a = game()
        val b = game()
        val approved = UnityRequest(UnityAction.INSTALL,review(a),offline = true)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        assertNull(UnityJobs.start(app,a,approved,true) { _,_,progress ->
            progress(37)
            entered.countDown()
            check(release.await(10,TimeUnit.SECONDS))
            byteArrayOf()
        })
        dispatchUnityService()
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            val state = UnityJobs.states.value.getValue(a)
            assertEquals(37L,state.log!!.entries.last().count)
            assertFalse(state.message.contains(a.root.name))
            assertNull(UnityJobs.states.value[b])
            assertNotNull(UnityJobs.start(app,b,UnityRequest(UnityAction.REVIEW),true))
            assertNotNull(GraphicsJobs.start(app,GraphicsTarget(b.root,null,null),true,null,null,null))
            CancelGraphicsReceiver().onReceive(app,Intent("old"))
            assertFalse(UnityJobs.states.value.getValue(a).stopping)
            CancelGraphicsReceiver().onReceive(app,Intent(requireNotNull(state.id)))
            assertTrue(UnityJobs.states.value.getValue(a).stopping)
        } finally { release.countDown() }
        assertEquals(UnityJobs.CANCELLED,done(a).message)
        assertFalse(a.root.resolve("BepInEx").exists())
        assertFalse(b.root.resolve("BepInEx").exists())
        assertFalse(UnityJobs.interrupted(app,a))
        review(b)
    }

    @Test fun protectionAppearingAfterReviewBlocksBeforeAnyTransfer() {
        val key = game()
        val plan = review(key)
        val guard = key.root.resolve("EasyAntiCheat.dll").apply { writeText("synthetic") }
        var fetched = false
        assertNull(UnityJobs.start(app,key,UnityRequest(UnityAction.INSTALL,plan,offline = true),true) { _,_,_ ->
            fetched = true
            byteArrayOf()
        })
        dispatchUnityService()
        val state = done(key)
        assertTrue(state.message.contains("DD-XUNITY-ONLINE"))
        assertFalse(fetched)
        assertEquals("synthetic",guard.readText())
        assertFalse(key.root.resolve("BepInEx").exists())
        assertFalse(state.log!!.display(System.nanoTime(),false,true).contains(guard.name))
    }

    @Test fun pendingCancellationNeverAppliesAndDismissalCannotRemoveANewerReview() {
        val key = game()
        val plan = review(key)
        val approved = UnityRequest(UnityAction.INSTALL,plan,offline = true)
        var fetched = false
        assertNull(UnityJobs.start(app,key,approved,true) { _,_,_ -> fetched = true; byteArrayOf() })
        UnityJobs.cancel(UnityJobs.states.value.getValue(key).id)
        dispatchUnityService()
        assertEquals(UnityJobs.CANCELLED,done(key).message)
        assertFalse(fetched)
        assertFalse(key.root.resolve("BepInEx").exists())
        val next = review(key)
        UnityJobs.dismiss(key,plan)
        assertSame(next,done(key).result)
        assertNotNull(UnityJobs.start(app,key,approved,true))
        UnityJobs.dismiss(key,next)
        assertFalse(key in UnityJobs.states.value)
    }

    @Test fun startupTimeoutMemoryAndGameEpochFailClosed() {
        val key = game()
        val request = UnityRequest(UnityAction.REVIEW)
        assertNotNull(UnityJobs.start(app,key,request,false))
        assertNull(shadowOf(app).nextStartedService)
        assertNull(UnityJobs.start(app,key,request,true))
        assertTrue(UnityJobs.interrupted(app,key))
        assertTrue(UnityJobs.interrupted(app,key.copy(guide = UnityToolGuide(UnityToolGuide.Runtime.UNKNOWN,false))))
        assertFalse(UnityJobs.interrupted(app,key.copy(scope = "123")))
        assertFalse(UnityJobs.interrupted(app,key.copy(epic = null)))
        val id = requireNotNull(shadowOf(app).nextStartedService).action
        shadowOf(android.os.Looper.getMainLooper()).idleFor(16,TimeUnit.SECONDS)
        assertNull(UnityJobs.pending(id))
        assertEquals(UnityJobs.START_FAILED,done(key).message)
        assertNull(UnityJobs.start(app,key,request,true))
        dispatchUnityService(true)
        assertEquals(UnityJobs.MEMORY,done(key).message)
        assertNull(UnityJobs.start(app,key,request,true))
        AiGameGate.cancelForGame()
        dispatchUnityService()
        assertEquals(UnityJobs.CANCELLED,done(key).message)
        assertFalse(key.root.resolve("BepInEx").exists())
    }
    @Test fun failedProfileRequestPersistsExactReasonWithoutGamePath() {
        val key = game().copy(scope = "2147483649")
        val original = key.root.walk().filter { it.isFile }.associate { it.relativeTo(key.root).path to it.readBytes().toList() }
        assertNull(UnityJobs.start(app,key,UnityRequest(UnityAction.PROFILE),true))
        dispatchUnityService()
        val state = done(key)
        assertEquals(WorkStage.FAILED,state.log?.entries?.last()?.stage)
        assertTrue(state.message.contains("DD-XUNITY-PROFILE-SCOPE"))
        val log = requireNotNull(com.droiddeck.launcher.session.AppEventLog.read(app))
        assertTrue(log.contains("DD-XUNITY-UNITY_PROFILE-PROFILE_SCOPE"))
        assertFalse(log.contains(key.root.absolutePath))
        assertEquals(original,key.root.walk().filter { it.isFile }.associate { it.relativeTo(key.root).path to it.readBytes().toList() })
    }
}
