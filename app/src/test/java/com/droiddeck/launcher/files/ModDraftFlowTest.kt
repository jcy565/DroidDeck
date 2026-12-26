package com.droiddeck.launcher.files

import android.app.Application
import androidx.compose.runtime.mutableStateOf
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

    private fun tap(label: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText(label) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(label).performScrollTo().performClick()
    }

    @Test fun localButtonContinuesAfterCloseAndRevalidatesOnReopen() {
        val root = folder.newFolder("first")
        val other = folder.newFolder("other")
        val file = root.resolve("settings.ini").apply { writeText("fps=60\n") }
        other.resolve(file.name).writeText(file.readText())
        val screen = mutableStateOf(1)
        val requests = CopyOnWriteArrayList<String>()
        val target = ModTarget(root,file.name,"one")
        compose.setContent {
            DroidDeckTheme {
                if (screen.value != 0) {
                    val first = screen.value == 1
                    ModStudioDialog(if (first) root else other,file.name,identity = if (first) "one" else "two",
                        local = {
                            requests.add("local")
                            """{"section":null,"updates":{"fps":"30"}}"""
                        }) { screen.value = 0 }
                }
            }
        }
        val input = compose.onNodeWithTag("mod_request")
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("mod_request") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        input.performScrollTo().performTextReplacement("프레임 제한 변경")
        tap("AI 모드 초안 제작")
        tap("닫기")
        input.assertDoesNotExist()
        compose.runOnIdle { dispatchModDraft() }
        compose.waitUntil(10_000) { ModDraftJobs.jobs.states.value[target]?.result?.draft != null }
        compose.runOnIdle { screen.value = 2 }
        assertEquals("",input.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text)
        compose.onNodeWithText("확인 · 백업 후 적용").assertDoesNotExist()
        tap("닫기")
        compose.runOnIdle { screen.value = 1 }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("fps: 60 → 30").fetchSemanticsNodes().isNotEmpty() }
        input.assertTextContains("프레임 제한 변경")
        compose.onNodeWithText("확인 · 백업 후 적용").assertExists()
        assertEquals("fps=60\n",file.readText())
        tap("닫기")
        file.writeText("fps=90\n")
        compose.runOnIdle { screen.value = 1 }
        compose.waitUntil(10_000) { compose.onAllNodesWithText(ModDraftJobs.STALE).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("확인 · 백업 후 적용").assertDoesNotExist()
        assertEquals("fps=90\n",file.readText())
        assertEquals(1,requests.size)
    }

    @Test fun reopenAndCancelBeforeWorkerDispatchKeepsRequest() {
        val root = folder.newFolder("cancel")
        root.resolve("settings.ini").writeText("fps=60\n")
        val open = mutableStateOf(true)
        val calls = CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                if (open.value) ModStudioDialog(root,"settings.ini","제한 변경",local = {
                    calls.add("local")
                    "invalid"
                }) { open.value = false }
            }
        }
        tap("AI 모드 초안 제작")
        tap("닫기")
        compose.onNodeWithTag("mod_request").assertDoesNotExist()
        compose.runOnIdle { open.value = true }
        tap("초안 제작 중지")
        compose.runOnIdle { dispatchModDraft() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText(ModDraftJobs.CANCELLED).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("mod_request").assertTextContains("제한 변경")
        compose.onNodeWithText("확인 · 백업 후 적용").assertDoesNotExist()
        assertTrue(calls.isEmpty())
    }
}
