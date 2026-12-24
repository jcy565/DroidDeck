package com.droiddeck.launcher.files

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.droiddeck.launcher.ui.DroidDeckTheme
import com.droiddeck.launcher.ui.createRobolectricComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w420dp-h860dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatGptConnectionPanelTest {
    @get:Rule val compose = createRobolectricComposeRule()
    @get:Rule val temporary = TemporaryFolder()

    @Test fun loginFailureCodesAreSpecificAndNeverExposeServerDetails() {
        val login = ChatGptPlanAi(RuntimeEnvironment.getApplication())
        val expired = login.httpLoginFailure(ChatGptPlanAi.LoginStage.TOKEN, 400, "invalid_grant")
        org.junit.Assert.assertEquals(ChatGptPlanAi.LoginReason.INVALID_GRANT, expired.reason)
        org.junit.Assert.assertTrue(expired.label.contains("DD-GPT-LOGIN-TOKEN-INVALID_GRANT-400"))
        val denied = login.httpLoginFailure(ChatGptPlanAi.LoginStage.TOKEN, 403, "PRIVATE_SERVER_ERROR")
        org.junit.Assert.assertTrue(denied.label.contains("DD-GPT-LOGIN-TOKEN-AUTH-403"))
        org.junit.Assert.assertFalse(denied.label.contains("PRIVATE_SERVER_ERROR"))
        val local = login.loginFailure(ChatGptPlanAi.LoginStage.SAVE, IllegalStateException("PRIVATE_TOKEN"))
        org.junit.Assert.assertTrue(local.label.contains("DD-GPT-LOGIN-SAVE-LOCAL"))
        org.junit.Assert.assertFalse(local.label.contains("PRIVATE_TOKEN"))
    }

    @Test fun firstRegistrationRetainsOnlyPendingClientAndNeverReplacesExistingAccount() {
        val login = ChatGptPlanAi(RuntimeEnvironment.getApplication())
        val start = org.json.JSONObject()
        val pending = login.retainIssuedRegistration(start, "oaiapp_fixture")
        org.junit.Assert.assertFalse(start.has("pendingClient"))
        org.junit.Assert.assertEquals("oaiapp_fixture", pending.getString("pendingClient"))
        for (name in listOf("access", "refresh", "id", "scope", "sub", "client"))
            org.junit.Assert.assertFalse(pending.has(name))
        org.junit.Assert.assertEquals(pending.toString(), login.retainIssuedRegistration(pending, "oaiapp_fixture").toString())
        org.junit.Assert.assertTrue(runCatching { login.retainIssuedRegistration(pending, "oaiapp_other") }.isFailure)
        val existing = org.json.JSONObject().put("client", "oaiapp_current").put("access", "fixture-token")
        org.junit.Assert.assertTrue(runCatching { login.retainIssuedRegistration(existing, "oaiapp_other") }.isFailure)
        org.junit.Assert.assertEquals("fixture-token", existing.getString("access"))
    }

    @Test fun gameAiSettingsExposeChatGptEvenWithoutLocalModel() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("ai_model_ui", Context.MODE_PRIVATE)
            .edit().putBoolean("automatic", false).commit()
        val root = temporary.newFolder("game")
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Game", root, false)
                }
            }
        }
        compose.onNodeWithText("AI 설정").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("gpt_settings_connect").fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithTag("gpt_settings_connect").performScrollTo().assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag("gpt_settings_usage").assertExists()
        compose.onNodeWithTag("gpt_settings_test").assertDoesNotExist()
    }

    @Test fun unsupportedHadesIiDoesNotPresentFpsCapAsGraphicsOptimization() {
        val root = temporary.newFolder("hades")
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Hades II", root, false, gameId = "1145350", steamId = 1145350, graphicsIo = kotlinx.coroutines.Dispatchers.Unconfined)
                }
            }
        }
        compose.onNodeWithText("게임 최적화").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("optimization_fps_only").fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithTag("optimization_fps_only").assertExists()
        compose.onNodeWithText("Hades II · 게임 내부 설정의 자동 변경은 현재 지원되지 않습니다.").assertExists()
        compose.onNodeWithText("FPS 설정").assertExists()
    }
}
