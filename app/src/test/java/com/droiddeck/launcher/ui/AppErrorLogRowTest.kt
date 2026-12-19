package com.droiddeck.launcher.ui

import android.app.Application
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.droiddeck.launcher.session.AiTabCrash
import com.droiddeck.launcher.session.AppEventLog
import java.net.SocketTimeoutException
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS-w420dp-h860dp-port", application = Application::class)
class AppErrorLogRowTest {
    @get:Rule val compose = createRobolectricComposeRule()

    @Test fun appLogShowsTaskAndCauseButKeepsTheOldStackTraceCollapsed() {
        val context = RuntimeEnvironment.getApplication()
        AiTabCrash.record(context, IllegalStateException("PRIVATE_APP_MESSAGE"), outsideSession = true)
        AppEventLog.record(context, AppEventLog.Work.MODEL, AppEventLog.Step.DOWNLOAD,
            AppEventLog.Result.FAILED, AppEventLog.hint(SocketTimeoutException("PRIVATE_NETWORK")))
        try {
            compose.setContent { DroidDeckTheme { AppErrorLogRow(0) } }
            compose.waitUntil(10_000) {
                compose.onAllNodes(androidx.compose.ui.test.hasText("Stored on this device only.", substring = true))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("View").performClick()
            compose.onNodeWithText("내장 모델 설치 → 파일 다운로드 · 실패", substring = true).assertExists()
            compose.onNodeWithText("서버 응답이 늦어", substring = true).assertExists()
            compose.onNodeWithText("java.lang.IllegalStateException", substring = true).assertDoesNotExist()
            compose.onNodeWithText("PRIVATE", substring = true).assertDoesNotExist()
            compose.onNodeWithText("Copy log").assertExists()
            compose.onNodeWithText("Show crash details").performClick()
            compose.onNodeWithText("java.lang.IllegalStateException", substring = true).assertExists()
            compose.onNodeWithText("PRIVATE", substring = true).assertDoesNotExist()
        } finally {
            context.noBackupFilesDir.resolve("ai-tab-crash-summary.txt").delete()
            context.getSharedPreferences("dd_local_app_events", 0).edit().clear().commit()
        }
    }
}
