package com.droiddeck.launcher.files

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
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
class GeneralAiChatFlowTest {
    @get:Rule val compose = createRobolectricComposeRule()
    @get:Rule val temp = TemporaryFolder()

    private fun awaitText(text: String, substring: Boolean = false) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun libraryButtonOpensChatScreenAndDismisses() {
        val open = mutableStateOf(false)
        val headerVisible = mutableStateOf(true)
        compose.setContent {
            DroidDeckTheme {
                if (open.value) GeneralChatScreen { open.value = false }
                else if (headerVisible.value) GeneralChatButton { open.value = true }
            }
        }
        compose.onNodeWithTag("general_chat_open").performClick()
        awaitText("AI 대화")
        compose.runOnIdle { headerVisible.value = false }
        compose.onNodeWithTag("general_chat_screen").assertExists()
        compose.onNodeWithTag("general_chat_input").assertExists()
        compose.onNodeWithTag("general_chat_close").performClick()
        compose.onNodeWithTag("general_chat_screen").assertDoesNotExist()
        compose.runOnIdle { headerVisible.value = true }
        compose.onNodeWithTag("general_chat_open").assertExists()
    }

    @Test fun libraryChatDeliversAfterDismissalAndCanCancelOnReturn() {
        val open = mutableStateOf(false)
        val calls = CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                if (open.value) GeneralChatScreen(localChat = { question,_ ->
                    calls.add(question)
                    "돌아온 답변"
                }) { open.value = false }
                else GeneralChatButton { open.value = true }
            }
        }
        fun openChat() = compose.onNodeWithTag("general_chat_open").performClick()
        fun closeChat() = compose.onNodeWithTag("general_chat_close").performScrollTo().performClick()
        fun send(question: String) {
            compose.onNodeWithTag("general_chat_input").performScrollTo().performTextReplacement(question)
            compose.onNodeWithText("AI에게 보내기").performScrollTo().assertIsEnabled().performClick()
        }
        openChat()
        send("화면 밖 처리")
        closeChat()
        compose.onNodeWithTag("general_chat_screen").assertDoesNotExist()
        compose.runOnIdle { dispatchChatService() }
        openChat()
        awaitText("돌아온 답변")
        compose.onNodeWithTag("work_log").assertExists()
        compose.onAllNodesWithText("화면 밖 처리").assertCountEquals(1)
        send("중지할 질문")
        closeChat()
        openChat()
        compose.onNodeWithTag("general_chat_input").assertTextContains("중지할 질문")
        compose.onNodeWithText("대화 중지").performScrollTo().performClick()
        compose.runOnIdle { dispatchChatService() }
        awaitText("대화를 중단했어요.",substring = true)
        closeChat()
        openChat()
        awaitText("대화를 중단했어요.",substring = true)
        compose.onNodeWithTag("general_chat_input").assertTextContains("중지할 질문")
        assertEquals(listOf("화면 밖 처리"),calls.toList())
    }

    @Test fun runningGamePausesPreparedChatWithoutLosingDraft() {
        val root = temp.newFolder("session")
        val running = mutableStateOf(false)
        val calls = CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("DroidDeck AI", root, running.value, general = true,
                        localChat = { question, _ -> calls.add(question); "답변" })
                }
            }
        }
        val ready = "기기에서만 처리 · 인터넷으로 질문을 보내지 않아요."
        val paused = "게임 실행 중에는 AI가 중지돼요. 게임을 종료하면 질문을 보낼 수 있어요."
        val input = compose.onNodeWithTag("general_chat_input")
        val send = compose.onNodeWithText("AI에게 보내기")
        input.performScrollTo().performTextReplacement("질문 보존")
        awaitText(ready)
        send.assertIsEnabled()
        compose.runOnIdle { running.value = true }
        awaitText(paused)
        compose.onNodeWithText(ready).assertDoesNotExist()
        send.assertIsNotEnabled()
        input.assertTextContains("질문 보존")
        compose.runOnIdle { running.value = false }
        awaitText(ready)
        compose.onNodeWithText(paused).assertDoesNotExist()
        send.assertIsEnabled()
        input.assertTextContains("질문 보존")
        assertTrue(calls.isEmpty())
    }

    @Test fun unpreparedChatKeepsDraftWithoutSending() {
        val root = temp.newFolder("no-model")
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("DroidDeck AI", root, false, general = true)
                }
            }
        }
        compose.onNodeWithTag("general_chat_input").performScrollTo().performTextReplacement("질문 보존")
        compose.onNodeWithText("AI에게 보내기").assertIsNotEnabled()
        compose.onNodeWithTag("general_chat_input").assertTextContains("질문 보존")
    }

    @Test fun invalidModelReplyDoesNotLeakToolOutputAndCanRetry() {
        val root = temp.newFolder("invalid-output")
        val calls = CopyOnWriteArrayList<String>()
        val question = "안녕"
        val raw = "{\"tool\":\"read_text\",\"private\":\"PRIVATE_MODEL_OUTPUT_FIXTURE\"}"
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("DroidDeck AI", root, false, general = true, localChat = { input, _ ->
                        calls.add(input)
                        if (calls.size == 1) raw else "반가워요."
                    })
                }
            }
        }
        val input = compose.onNodeWithTag("general_chat_input")
        val send = compose.onNodeWithText("AI에게 보내기")
        input.performScrollTo().performTextReplacement(question)
        send.performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { dispatchChatService() }
        awaitText("DD-CHAT-REPLY-MODEL_OUTPUT")
        input.assertTextContains(question)
        compose.onNodeWithText("PRIVATE_MODEL_OUTPUT_FIXTURE", substring = true).assertDoesNotExist()
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val log = com.droiddeck.launcher.session.AppEventLog.read(ctx).orEmpty()
        assertTrue(log.contains("DD-CHAT-REPLY-MODEL_OUTPUT"))
        assertFalse(log.contains("PRIVATE_MODEL_OUTPUT_FIXTURE"))
        send.performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { dispatchChatService() }
        awaitText("반가워요.")
        compose.onNodeWithText("DD-CHAT-REPLY-MODEL_OUTPUT").assertDoesNotExist()
        assertEquals(listOf(question, question), calls.toList())
        assertTrue(root.listFiles().isNullOrEmpty())
    }

    @Test fun failedSendPreservesDraftAndRetryReturnsReadOnlyAnswer() {
        val root = temp.newFolder("retry")
        val calls = CopyOnWriteArrayList<Pair<String, String>>()
        val question = "안녕"
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("DroidDeck AI", root, false, general = true, localChat = { input, history ->
                        calls.add(input to history)
                        if (calls.size == 1) throw com.droiddeck.launcher.session.AppEventLog.ModelFailure(
                            com.droiddeck.launcher.session.AppEventLog.Hint.WORKER_LOW_MEMORY)
                        "반가워요."
                    })
                }
            }
        }
        val send = compose.onNodeWithText("AI에게 보내기")
        val input = compose.onNodeWithTag("general_chat_input")
        input.performScrollTo().performTextReplacement(question)
        send.performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { dispatchChatService() }
        awaitText("질문은 그대로 남아 있어요.", substring = true)
        input.assertTextContains(question)
        val code = "DD-CHAT-REPLY-WORKER_LOW_MEMORY"
        compose.onNodeWithText(code).assertExists()
        compose.onNodeWithText("오류 코드 복사").performScrollTo().performClick()
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val clipboard = ctx.getSystemService(android.content.ClipboardManager::class.java)
        assertEquals(code, clipboard?.primaryClip?.getItemAt(0)?.text?.toString())
        send.performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { dispatchChatService() }
        awaitText("반가워요.")
        compose.onNodeWithText(code).assertDoesNotExist()
        assertEquals(listOf(question to "", question to ""), calls.toList())
        assertTrue(root.listFiles().isNullOrEmpty())
    }

    @Test fun gameChatRetainsWorkerFailureAndRetriesWithoutDuplicatingTheQuestion() {
        val root = temp.newFolder("game-chat")
        val running = mutableStateOf(false)
        val question = "이 게임을 처음 시작해요"
        val calls = CopyOnWriteArrayList<Pair<String,String>>()
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Example",root,running.value,localChat = { request, data ->
                        calls.add(request to data)
                        if (calls.size == 1) throw com.droiddeck.launcher.session.AppEventLog.ModelFailure(
                            com.droiddeck.launcher.session.AppEventLog.Hint.WORKER_LOW_MEMORY)
                        "다시 받은 답변"
                    })
                }
            }
        }
        compose.onNodeWithTag("game_chat_open").performScrollTo().performClick()
        compose.onNodeWithTag("game_chat_screen").assertIsDisplayed()
        val input = compose.onNodeWithTag("game_chat_input")
        val send = compose.onNodeWithText("AI에게 보내기")
        input.performScrollTo().performTextReplacement(question)
        send.performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { dispatchChatService() }
        val code = "DD-CHAT-REPLY-WORKER_LOW_MEMORY"
        awaitText(code)
        compose.onNodeWithTag("game_chat_close").performClick()
        compose.onNodeWithTag("game_chat_screen").assertDoesNotExist()
        compose.onNodeWithTag("game_chat_open").performScrollTo().performClick()
        compose.onNodeWithTag("game_chat_screen").assertIsDisplayed()
        awaitText(code)
        input.assertTextContains(question)
        compose.onNodeWithText("오류 코드 복사").assertExists()
        compose.runOnIdle { running.value = true }
        send.assertIsNotEnabled()
        compose.runOnIdle { running.value = false }
        assertEquals(1,calls.size)
        input.assertTextContains(question)
        send.performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { dispatchChatService() }
        awaitText("다시 받은 답변")
        compose.onNodeWithText(code).assertDoesNotExist()
        assertEquals(2,calls.size)
        assertEquals(calls.first(),calls.last())
        assertFalse(calls.last().second.contains(question))
        compose.onAllNodesWithText(question).assertCountEquals(1)
        assertTrue(root.listFiles().isNullOrEmpty())
    }

    @Test fun gameDetailFpsProposalReturnsOnlyToItsGameAndRejectsStaleSettings() {
        val first = temp.newFolder("first")
        val second = temp.newFolder("second")
        val source = first.resolve("settings.ini").apply { writeText("fps=60\n") }
        val screen = mutableStateOf(1)
        val calls = CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (screen.value != 0) {
                        val one = screen.value == 1
                        GameAiPanel("Game",if (one) first else second,false,
                            identity = if (one) "one" else "two",gameId = if (one) "123" else "456",
                            localChat = { question,_ ->
                                calls.add(question)
                                """{"tool":"propose_fps_limit","id":30}"""
                            })
                    }
                }
            }
        }
        val question = "게임 환경을 확인해 줘"
        compose.onNodeWithTag("game_chat_input").performScrollTo().performTextReplacement(question)
        compose.onNodeWithText("AI에게 보내기").performScrollTo().performClick()
        compose.runOnIdle { screen.value = 0 }
        compose.onNodeWithTag("game_chat_input").assertDoesNotExist()
        compose.runOnIdle { dispatchChatService() }
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val store = ConversationStore(app,"one|${first.absolutePath}")
        compose.waitUntil(10_000) { ChatJobs.jobs.states.value[store.key]?.result?.game != null }
        compose.runOnIdle { screen.value = 2 }
        compose.onNodeWithText("제한 변경 승인").assertDoesNotExist()
        compose.onNodeWithText(question).assertDoesNotExist()
        compose.runOnIdle { screen.value = 1 }
        awaitText("제한 변경 승인")
        val plan = RuntimeReview.preview(app,"123",30)
        assertEquals(0,plan.before)
        compose.runOnIdle { screen.value = 0 }
        compose.onNodeWithTag("game_chat_input").assertDoesNotExist()
        app.getSharedPreferences("session",0).edit().putInt(plan.key,60).commit()
        compose.runOnIdle { screen.value = 1 }
        awaitText("원본이 변경되어",substring = true)
        compose.onNodeWithText("제한 변경 승인").assertDoesNotExist()
        assertEquals(60,RuntimeReview.preview(app,"123",30).before)
        assertEquals("fps=60\n",source.readText())
        assertEquals(listOf(question),calls.toList())
    }

    @Test fun gameDetailCanCancelAfterReopeningBeforeWorkerStarts() {
        val root = temp.newFolder("cancel")
        val open = mutableStateOf(true)
        val calls = CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (open.value) GameAiPanel("Game",root,false,localChat = { q,_ ->
                        calls.add(q)
                        "늦은 답변"
                    })
                }
            }
        }
        val input = compose.onNodeWithTag("game_chat_input")
        input.performScrollTo().performTextReplacement("게임 환경 질문")
        compose.onNodeWithText("AI에게 보내기").performScrollTo().performClick()
        compose.runOnIdle { open.value = false }
        input.assertDoesNotExist()
        compose.runOnIdle { open.value = true }
        compose.onNodeWithText("대화 중지").performScrollTo().performClick()
        compose.runOnIdle { dispatchChatService() }
        awaitText(ChatJobs.CANCELLED,substring = true)
        input.assertTextContains("게임 환경 질문")
        assertTrue(calls.isEmpty())
    }
}
