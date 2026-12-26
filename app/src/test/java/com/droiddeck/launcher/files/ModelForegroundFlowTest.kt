package com.droiddeck.launcher.files

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.droiddeck.launcher.ui.DroidDeckTheme
import com.droiddeck.launcher.ui.createRobolectricComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w420dp-h860dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ModelForegroundFlowTest {
    @get:Rule val compose = createRobolectricComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun profileSwitchSurvivesDismissalAndCanBePausedBeforeAnyDownload() {
        app.getSharedPreferences("ai_model_ui",Context.MODE_PRIVATE).edit().putBoolean("automatic",false).commit()
        val open = mutableStateOf(true)
        compose.setContent {
            DroidDeckTheme {
                if (open.value) Column(Modifier.verticalScroll(rememberScrollState())) { AiModelPanel(false) }
            }
        }
        compose.onNodeWithText("경량 모델 선택 ·",substring=true).performScrollTo().performClick()
        val intent = requireNotNull(shadowOf(app).nextStartedService)
        assertEquals(GraphicsAnalysisService::class.java.name,intent.component!!.className)
        val task = requireNotNull(ModelDownloads.foreground.pending(intent.action))
        assertEquals(ModelAction.LIGHT,task.action)
        compose.runOnIdle { open.value = false }
        compose.waitForIdle()
        assertTrue(ModelDownloads.state.value.busy)
        CancelGraphicsReceiver().onReceive(app,Intent("old"))
        assertFalse(ModelDownloads.state.value.paused)
        compose.runOnIdle { open.value = true }
        compose.onNodeWithText("일시중지").performScrollTo().performClick()
        assertTrue(task.job.isCancelled)
        assertNull(ModelDownloads.foreground.pending(intent.action))
        assertEquals(AiModelCatalog.initial,AiModelCatalog.selected(app))
        assertFalse(HighQualityAiModel.installed(app,AiModelCatalog.light))
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun savedOnlyVerificationDispatchesButNeverActivatesMissingFile() {
        val service = Robolectric.buildService(GraphicsAnalysisService::class.java).create()
        for (ctx in listOf<Context>(app,service.get())) {
            shadowOf(requireNotNull(ctx.getSystemService(ActivityManager::class.java))).setMemoryInfo(
                ActivityManager.MemoryInfo().apply {
                    totalMem = 8L shl 30
                    availMem = 3L shl 30
                    threshold = 512L shl 20
                })
        }
        ModelDownloads.start(app,false,visible=true,verifySaved=true)
        val intent = requireNotNull(shadowOf(app).nextStartedService)
        val task = requireNotNull(ModelDownloads.foreground.pending(intent.action))
        try {
            service.get().onStartCommand(intent,0,1)
            kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeout(10_000) { task.job.join() } }
            val state = ModelDownloads.state.value
            assertFalse(state.busy)
            assertTrue(state.message,state.message.contains("DD-MODEL-VERIFY-FILE-MODEL_FILE"))
            assertFalse(HighQualityAiModel.tested(app,AiModelCatalog.initial))
            assertEquals(AiModelCatalog.initial,AiModelCatalog.selected(app))
        } finally { service.destroy() }
    }
}
