package com.droiddeck.launcher.files

import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Synthetic game, official pinned ZIPs as data only. No network or executable launch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class UnityJobsPinnedHostTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun approvedInstallOnlineToggleAndRemovalUseTheSameBoundService() {
        val app = RuntimeEnvironment.getApplication()
        val root = temp.newFolder().canonicalFile
        val epic = UnitySetupDiagnosisTest().epicFixture(root)
        val key = UnityTarget(root,requireNotNull(UnityToolGuide.detect(root)),epic,null)
        fun snapshot() = root.walk().filter { it.isFile }.associate { it.relativeTo(root).path to UnityRelease.sha(it.readBytes()) }
        val baseline = snapshot()
        val requests = mutableListOf<UnityRelease>()
        fun run(request: UnityRequest, beforeReturn: (UnityRelease) -> Unit = {}): LocalJobCoordinator.State<UnityResult> {
            assertNull(UnityJobs.start(app,key,request,true) { asset,check,progress ->
                check()
                requests.add(asset)
                val name = if (asset == UnityRelease.MONO) "XUNITY_MONO_ZIP" else "XUNITY_LOADER_ZIP"
                val bytes = File(requireNotNull(System.getenv(name))).readBytes()
                asset.verify(bytes)
                progress(100)
                beforeReturn(asset)
                bytes
            })
            dispatchUnityService()
            return runBlocking { withTimeout(15000) { UnityJobs.states.first { it[key]?.id == null }.getValue(key) } }
        }
        fun review() = requireNotNull(run(UnityRequest(UnityAction.REVIEW)).result)
        val first = review()
        assertEquals(baseline,snapshot())
        assertTrue(requests.isEmpty())
        val cancelled = run(UnityRequest(UnityAction.INSTALL,first,offline = true)) {
            if (it == UnityRelease.LOADER) UnityJobs.cancel(UnityJobs.states.value.getValue(key).id)
        }
        assertEquals(UnityJobs.CANCELLED,cancelled.message)
        assertEquals(baseline,snapshot())
        requests.clear()
        val installed = run(UnityRequest(UnityAction.INSTALL,review(),offline = true))
        assertNotNull(installed.message,installed.result)
        assertEquals(listOf(UnityRelease.MONO,UnityRelease.LOADER),requests)
        assertEquals(UnitySetup.OnlineStatus.OFF,UnitySetup.onlineStatus(root,app.filesDir))
        val remove = review()
        assertTrue(remove.plan!!.removing)
        assertNotNull(run(UnityRequest(UnityAction.INSTALL,remove)).result)
        assertEquals(baseline,snapshot())

        assertNotNull(run(UnityRequest(UnityAction.INSTALL,review(),offline = true)).result)
        requests.clear()
        fun online(enable: Boolean) = requireNotNull(run(UnityRequest(UnityAction.ONLINE,google = enable)).result)
        val denied = run(UnityRequest(UnityAction.CHANGE,online(true),offline = true))
        assertEquals(OnlineFailure(OnlineStage.CONSENT).message,denied.message)
        assertTrue(requests.isEmpty())
        val cache = root.resolve("BepInEx/Translation/ko/Text/cache.txt").apply { parentFile!!.mkdirs(); writeText("keep") }
        val config = root.resolve(UnitySetup.CONFIG)
        config.appendText("[Generated]\r\nPrivate=yes\r\n")
        val original = config.readBytes()
        assertNotNull(run(UnityRequest(UnityAction.CHANGE,online(true),offline = true,transfer = true)).result)
        assertEquals(UnitySetup.OnlineStatus.ON,UnitySetup.onlineStatus(root,app.filesDir))
        assertNotNull(run(UnityRequest(UnityAction.CHANGE,online(false))).result)
        assertEquals(listOf(UnityRelease.MONO),requests)
        assertArrayEquals(original,config.readBytes())
        assertEquals("keep",cache.readText())
    }
}
