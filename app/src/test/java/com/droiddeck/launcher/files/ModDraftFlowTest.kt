package com.droiddeck.launcher.files

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.test.*
import com.droiddeck.launcher.ui.DroidDeckTheme
import com.droiddeck.launcher.ui.createRobolectricComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w420dp-h860dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ModDraftFlowTest {
    @get:Rule val compose = createRobolectricComposeRule()
    @get:Rule val folder = TemporaryFolder()

    // Drive the actual dialog window in bounded frames, as in FocusGlideRenderingTest.
    // A visible, interactive window need not have finished every animation.
    @org.junit.Before fun useExplicitFrames() {
        compose.mainClock.autoAdvance = false
    }

    private fun awaitUi(condition: () -> Boolean) {
        compose.waitUntil(10_000) {
            compose.mainClock.advanceTimeByFrame()
            condition()
        }
    }

    private fun openEditor(label: String) {
        compose.mainClock.advanceTimeBy(320)
        compose.onNodeWithText(label).assertIsDisplayed().performClick()
        compose.mainClock.advanceTimeBy(320)
        awaitUi { compose.onAllNodes(isDialog()).fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText("AI 모드 제작").assertIsDisplayed().assert(hasAnyAncestor(isDialog()))
    }

    private fun tap(label: String) {
        awaitUi {
            compose.onAllNodes(hasText(label) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        val button = compose.onNodeWithText(label)
        if (label != "닫기") button.performScrollTo()
        compose.mainClock.advanceTimeBy(320)
        button.assertIsDisplayed().assertIsEnabled().performClick()
        compose.mainClock.advanceTimeBy(320)
        if (label == "닫기") compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test fun localButtonContinuesAfterCloseAndRevalidatesOnReopen() {
        val root = folder.newFolder("first")
        val other = folder.newFolder("other")
        val file = root.resolve("settings.ini").apply { writeText("fps=60\n") }
        other.resolve(file.name).writeText(file.readText())
        val screen = mutableStateOf(0)
        val requests = CopyOnWriteArrayList<String>()
        val target = ModTarget(root,file.name,"one")
        compose.setContent {
            DroidDeckTheme {
                // Keep a measured activity behind the dialog, including while it is closed.
                Column(Modifier.fillMaxSize()) {
                    TextButton(onClick = { screen.value = 1 }) { Text("첫 게임 모드") }
                    TextButton(onClick = { screen.value = 2 }) { Text("다른 게임 모드") }
                }
                if (screen.value != 0) {
                    val first = screen.value == 1
                    ModStudioDialog(if (first) root else other,file.name,identity = if (first) "one" else "two",
                        readIo = Dispatchers.Unconfined, local = {
                            requests.add("local")
                            """{"section":null,"updates":{"fps":"30"}}"""
                        }) { screen.value = 0 }
                }
            }
        }
        openEditor("첫 게임 모드")
        val input = compose.onNodeWithTag("mod_request")
        awaitUi {
            compose.onAllNodes(hasTestTag("mod_request") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        input.performScrollTo()
        compose.mainClock.advanceTimeBy(320)
        input.assertIsDisplayed().assertIsEnabled().performTextReplacement("프레임 제한 변경")
        tap("AI 모드 초안 제작")
        tap("닫기")
        input.assertDoesNotExist()
        compose.runOnIdle { dispatchModDraft() }
        compose.waitUntil(10_000) { ModDraftJobs.jobs.states.value[target]?.result?.draft != null }
        openEditor("다른 게임 모드")
        assertEquals("",input.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text)
        compose.onNodeWithText("확인 · 백업 후 적용").assertDoesNotExist()
        tap("닫기")
        openEditor("첫 게임 모드")
        awaitUi { compose.onAllNodesWithText("fps: 60 → 30").fetchSemanticsNodes().isNotEmpty() }
        input.assertTextContains("프레임 제한 변경")
        compose.onNodeWithText("확인 · 백업 후 적용").assertExists()
        assertEquals("fps=60\n",file.readText())
        tap("닫기")
        file.writeText("fps=90\n")
        openEditor("첫 게임 모드")
        awaitUi { compose.onAllNodesWithText(ModDraftJobs.STALE).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("확인 · 백업 후 적용").assertDoesNotExist()
        assertEquals("fps=90\n",file.readText())
        assertEquals(1,requests.size)
    }

    @Test fun reopenAndCancelBeforeWorkerDispatchKeepsRequest() {
        val root = folder.newFolder("cancel")
        root.resolve("settings.ini").writeText("fps=60\n")
        val open = mutableStateOf(false)
        val calls = CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.fillMaxSize()) {
                    TextButton(onClick = { open.value = true }) { Text("모드 열기") }
                }
                if (open.value) ModStudioDialog(root,"settings.ini","제한 변경",readIo = Dispatchers.Unconfined,local = {
                    calls.add("local")
                    "invalid"
                }) { open.value = false }
            }
        }
        openEditor("모드 열기")
        tap("AI 모드 초안 제작")
        tap("닫기")
        compose.onNodeWithTag("mod_request").assertDoesNotExist()
        openEditor("모드 열기")
        tap("초안 제작 중지")
        compose.runOnIdle { dispatchModDraft() }
        awaitUi { compose.onAllNodesWithText(ModDraftJobs.CANCELLED).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("mod_request").assertTextContains("제한 변경")
        compose.onNodeWithText("확인 · 백업 후 적용").assertDoesNotExist()
        assertTrue(calls.isEmpty())
    }
}
