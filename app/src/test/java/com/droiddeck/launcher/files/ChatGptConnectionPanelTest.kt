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

    @Test fun confirmedRefreshExpiryClearsOnlyUnusableCredentials() {
        val login = ChatGptPlanAi(RuntimeEnvironment.getApplication())
        val record = org.json.JSONObject().put("client", "oaiapp_fixture").put("sub", "fixture-sub")
            .put("email", "fixture@example.invalid").put("id", "prior-verified-id")
            .put("access", "old-access").put("refresh", "old-refresh")
            .put("scope", "resource.invoke chatgpt.tokens.use.direct").put("expires", 1L).put("paused", true)
        for (code in listOf("invalid_grant", "invalid_refresh_token", "token_expired", "refresh_token_expired",
            "refresh_token_invalidated", "refresh_token_reused")) {
            val cleared = requireNotNull(login.expiredRefreshRecord(record, 400, code))
            for (name in listOf("access", "refresh", "scope", "expires", "paused"))
                org.junit.Assert.assertFalse(cleared.has(name))
            for (name in listOf("client", "sub", "email", "id"))
                org.junit.Assert.assertEquals(record.getString(name), cleared.getString(name))
        }
        org.junit.Assert.assertNull(login.expiredRefreshRecord(record, 503, "invalid_grant"))
        org.junit.Assert.assertNull(login.expiredRefreshRecord(record, 429, "subscription_sharing_usage_limit_exceeded"))
        org.junit.Assert.assertNull(login.expiredRefreshRecord(record, 401, "unknown"))
        org.junit.Assert.assertEquals("old-refresh", record.getString("refresh"))
    }

    @Test fun documentedInferenceFailuresDistinguishPolicyTemporaryAndLimit() {
        val login = ChatGptPlanAi(RuntimeEnvironment.getApplication())
        val cases = listOf(
            Triple("subscription_sharing_user_not_eligible", 403, ChatGptPlanAi.ConnectionTest.INELIGIBLE),
            Triple("subscription_sharing_route_not_supported", 403, ChatGptPlanAi.ConnectionTest.ROUTE),
            Triple("subscription_sharing_unsupported_capability", 400, ChatGptPlanAi.ConnectionTest.CAPABILITY),
            Triple("subscription_sharing_usage_limit_exceeded", 429, ChatGptPlanAi.ConnectionTest.LIMIT),
            Triple("subscription_sharing_usage_unavailable", 503, ChatGptPlanAi.ConnectionTest.TEMPORARY),
            Triple("subscription_sharing_invalid_user", 401, ChatGptPlanAi.ConnectionTest.AUTH))
        for ((code, status, expected) in cases) {
            org.junit.Assert.assertEquals(status, login.streamFailureStatus(code))
            org.junit.Assert.assertEquals(expected, login.classifyConnectionFailure(status, code))
            org.junit.Assert.assertFalse(expected.label.contains(code))
        }
        org.junit.Assert.assertNull(login.streamFailureStatus("private arbitrary message"))
        org.junit.Assert.assertEquals(ChatGptPlanAi.ConnectionTest.AUTH,
            login.classifyConnectionFailure(403, "unknown"))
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
        // Robolectric records startForegroundService but does not deliver its service
        // callback automatically. Exercise the existing bounded startup watchdog so a
        // pending Hades fixture cannot remain as a global job in the next UI test.
        val target = GraphicsTarget(root,null,"1145350")
        compose.waitUntil(10_000) { GraphicsJobs.jobs.states.value.containsKey(target) }
        val state = requireNotNull(GraphicsJobs.jobs.states.value[target])
        if (state.id != null) {
            org.junit.Assert.assertNotNull(GraphicsJobs.jobs.pending(state.id))
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                .idleFor(16, java.util.concurrent.TimeUnit.SECONDS)
            compose.waitUntil(10_000) { GraphicsJobs.jobs.states.value[target]?.id == null }
            org.junit.Assert.assertEquals(GraphicsJobs.START_FAILED, GraphicsJobs.jobs.states.value[target]?.message)
        }
        GraphicsJobs.jobs.forget(target)
    }
    @Test fun cancelPendingBrowserConsentAllowsFreshLoginWithoutAnInferenceRequest() {
        val attempts = java.util.concurrent.CopyOnWriteArrayList<ChatGptPlanAi.LoginAttempt>()
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ChatGptConnectionPanel(false) { _, login ->
                        attempts.add(login)
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            while (!login.cancelled) kotlinx.coroutines.delay(20)
                        }
                        login.checkpoint()
                        error("cancelled login must stop")
                    }
                }
            }
        }
        repeat(2) {
            val connect = compose.onNodeWithTag("gpt_settings_connect")
            connect.performScrollTo().assertIsEnabled().performClick()
            compose.onNodeWithTag("gpt_settings_cancel").performScrollTo().performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("연결을 취소했어요", substring = true).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodes(hasTestTag("gpt_settings_connect") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("gpt_settings_test").assertDoesNotExist()
        }
        org.junit.Assert.assertEquals(2, attempts.distinct().size)
        org.junit.Assert.assertTrue(attempts.all { it.cancelled })
    }
}
