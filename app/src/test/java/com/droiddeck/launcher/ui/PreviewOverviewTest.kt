package com.droiddeck.launcher.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w420dp-h860dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreviewOverviewTest {
    @get:Rule val compose = createRobolectricComposeRule()

    @Test fun previewCheckIsFirstAndDisabledWhileChecking() {
        val checking = androidx.compose.runtime.mutableStateOf(false)
        compose.setContent {
            DroidDeckTheme {
                PreviewOverview(33, true, true, checking.value, { checking.value = true }) {
                    androidx.compose.material3.TextButton(onClick = {}) { androidx.compose.material3.Text("GitHub 연결") }
                }
            }
        }
        compose.onNodeWithText("설치된 Preview · 33").assertIsDisplayed()
        val check = compose.onNodeWithText("Preview 확인").assertIsDisplayed().assertIsEnabled()
        val login = compose.onNodeWithText("GitHub 연결").assertIsDisplayed()
        assertTrue(check.fetchSemanticsNode().boundsInRoot.bottom <= login.fetchSemanticsNode().boundsInRoot.top)
        check.performClick()
        compose.onNodeWithText("Preview 확인 중").assertIsNotEnabled()
    }
}
