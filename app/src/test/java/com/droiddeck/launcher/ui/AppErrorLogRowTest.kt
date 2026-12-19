package com.droiddeck.launcher.ui

import android.app.Application
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.droiddeck.launcher.session.AiTabCrash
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

    @Test fun appCrashOutsideTheGameIsReadableAndThePrivateMessageIsOmitted() {
        val context = RuntimeEnvironment.getApplication()
        AiTabCrash.record(context, IllegalStateException("PRIVATE_APP_MESSAGE"), outsideSession = true)
        try {
            compose.setContent { DroidDeckTheme { AppErrorLogRow(0) } }
            compose.waitUntil(10_000) {
                compose.onAllNodes(androidx.compose.ui.test.hasText("Stored on this device only.", substring = true))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("View").performClick()
            compose.onNodeWithText("java.lang.IllegalStateException", substring = true).assertExists()
            compose.onNodeWithText("PRIVATE_APP_MESSAGE", substring = true).assertDoesNotExist()
            compose.onNodeWithText("Copy summary").assertExists()
        } finally {
            context.noBackupFilesDir.resolve("ai-tab-crash-summary.txt").delete()
        }
    }
}
