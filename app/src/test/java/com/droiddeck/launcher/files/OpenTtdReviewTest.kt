package com.droiddeck.launcher.files

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.droiddeck.launcher.core.GameResolution.Fixed
import com.droiddeck.launcher.frontend.AddedGames
import com.droiddeck.launcher.session.GameEnvironmentStore
import com.droiddeck.launcher.session.NoSteamLaunch
import com.droiddeck.launcher.session.SessionPrefs
import com.droiddeck.launcher.session.SessionState
import com.droiddeck.launcher.ui.DroidDeckTheme
import com.droiddeck.launcher.ui.createRobolectricComposeRule
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w420dp-h860dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OpenTtdReviewTest {
    @get:Rule val compose = createRobolectricComposeRule()
    @get:Rule val temp = TemporaryFolder()
    private val context get() = RuntimeEnvironment.getApplication()
    private val appId = 0x80000001L
    private val scope = appId.toString()
    private val game = (appId shl 32) or 0x02000000L
    private val id = java.lang.Long.toUnsignedString(game)
    private lateinit var root: File
    private val file get() = root.resolve("openttd.cfg")
    private val original = "[version]\r\nversion_string = 14.1\r\n[misc]\r\nfullscreen = false\r\nvideo_vsync = false\r\n" +
        "resolution = 1920,1080\r\nlanguage = korean.lng\r\n[gui]\r\nrefresh_rate = 60\r\n"
    private val full = Fixed(1920,1080)
    private fun plan() = OpenTtdReview.preview(context,root,scope,id)
    private fun size() = NoSteamLaunch.resolution(GameEnvironmentStore.inspect(context),scope,2560 to 1440)

    @Before fun setup() {
        root = temp.newFolder("OpenTTD").canonicalFile
        val exe = root.resolve("openttd.exe").apply { writeText("synthetic") }
        file.writeText(original)
        SessionPrefs.addedGameAppId(context,root.path,appId)
        SessionPrefs.setAddedGameExe(context,root.path,exe.path)
        SessionPrefs.setAddedGameLaunch(context,root.path,"-c openttd.cfg")
        GameEnvironmentStore.setGameNoSteam(context,scope,true)
        GameEnvironmentStore.setGameResolution(context,"440",full)
        GameEnvironmentStore.setGameResolution(context,scope,full)
    }

    private fun await(label: String) {
        compose.waitUntil(10000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun tap(label: String) {
        await(label)
        compose.onNodeWithText(label).performScrollTo().assertIsEnabled().performClick()
    }

    @Test fun reviewAndApproveBothThenRestoreBoth() {
        val originalProfile = GameEnvironmentStore.inspect(context)
        val save = root.resolve("save.sav").apply { writeText("keep") }
        val exe = root.resolve("openttd.exe")
        val added = AddedGames.Game(root,"OpenTTD",exe,"/games/ttd/openttd.exe","/games/ttd",appId,game,
            listOf(exe),launchOptions = SessionPrefs.addedGameLaunch(context,root.path))
        assertEquals(listOf("--app",scope,"--dir","/games/ttd","--options","-c openttd.cfg","--","/games/ttd/openttd.exe"),
            NoSteamLaunch.addedCommand(added).args)
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("OpenTTD",root,false,gameId=id,addedScope=scope,graphicsIo=Dispatchers.Unconfined)
                }
            }
        }
        tap("게임 최적화")
        tap("OpenTTD · 부하 절감 검토")
        await("화면 갱신 설정 · 60 → 30 Hz")
        assertEquals(original,file.readText())
        assertEquals(originalProfile,GameEnvironmentStore.inspect(context))
        compose.onNodeWithText("통합 적용 승인").assertIsEnabled().performClick()
        await("OpenTTD 설정 저장 완료")
        assertEquals(1280 to 720,size())
        assertEquals(original.replace("1920,1080","1280,720").replace("60","30"),file.readText())
        assertEquals(full,GameEnvironmentStore.publishedResolution(context,"440"))
        tap("게임 최적화")
        tap("OpenTTD · 통합 복원 검토")
        compose.onNodeWithText("통합 복원 승인").assertIsEnabled().performClick()
        await("OpenTTD 설정 복원 완료")
        assertArrayEquals(original.toByteArray(),file.readBytes())
        assertEquals(originalProfile,GameEnvironmentStore.inspect(context))
        assertEquals("keep",save.readText())
        // The generic foreground scan also ran when this dedicated OpenTTD
        // review opened. Robolectric records service starts without dispatching
        // onStartCommand, so exercise the production watchdog before leaving.
        val targets = GraphicsJobs.jobs.states.value.keys.filter { it.root == root }
        for (target in targets) {
            val state = requireNotNull(GraphicsJobs.jobs.states.value[target])
            if (state.id != null) {
                assertNotNull(GraphicsJobs.jobs.pending(state.id))
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                    .idleFor(16, java.util.concurrent.TimeUnit.SECONDS)
                compose.waitUntil(10_000) { GraphicsJobs.jobs.states.value[target]?.id == null }
                assertEquals(GraphicsJobs.START_FAILED, GraphicsJobs.jobs.states.value[target]?.message)
            }
            GraphicsJobs.jobs.forget(target)
        }
        assertTrue(GraphicsJobs.jobs.states.value.none { (key,state) -> key.root == root && state.id != null })
    }

    @Test fun wrongIdentityOverridesStaleOrRunningDoNotWrite() {
        val before = plan()
        fun apply() = OpenTtdReview.apply(context,root,scope,id,before)
        assertTrue(runCatching { OpenTtdReview.preview(context,root,scope,"440") }.isFailure)
        SessionPrefs.setAddedGameLaunch(context,root.path,"-r 800x600")
        assertTrue(runCatching { apply() }.isFailure)
        SessionPrefs.setAddedGameLaunch(context,root.path,"-c openttd.cfg")
        file.appendText("# changed")
        assertTrue(runCatching { apply() }.isFailure)
        assertEquals(original+"# changed",file.readText())
        file.writeText(original)
        val running = SessionState.running
        try {
            SessionState.running = true
            assertTrue(runCatching { apply() }.isFailure)
        } finally { SessionState.running = running }
        val other = temp.newFile("other.cfg").apply { writeText(original) }
        Files.delete(file.toPath())
        Files.createSymbolicLink(file.toPath(),other.toPath())
        assertTrue(runCatching { apply() }.isFailure)
        assertEquals(original,other.readText())
        assertEquals(1920 to 1080,size())
    }

    @Test fun failedSecondWriteCompensatesApplyAndRestoreAndRejectsConflicts() {
        fun fail(plan: OpenTtdReview.Plan) {
            assertThrows(IllegalStateException::class.java) {
                OpenTtdReview.apply(context,root,scope,id,plan) { ctx, key, mode ->
                    GameEnvironmentStore.setGameResolution(ctx,key,Fixed(mode.width,mode.height))
                    error("simulated publication failure")
                }
            }
        }
        fail(plan())
        assertEquals(original,file.readText())
        assertEquals(1920 to 1080,size())
        OpenTtdReview.apply(context,root,scope,id,plan())
        val modified = file.readText()
        val restore = plan()
        fail(restore)
        assertEquals(modified,file.readText())
        assertEquals(1280 to 720,size())
        file.appendText("# conflict")
        assertTrue(runCatching { OpenTtdReview.apply(context,root,scope,id,restore) }.isFailure)
        assertEquals(modified+"# conflict",file.readText())
        file.writeText(modified)
        OpenTtdReview.apply(context,root,scope,id,restore)
        assertEquals(original,file.readText())
        assertEquals(1920 to 1080,size())
    }
}
