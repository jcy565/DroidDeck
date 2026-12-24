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
