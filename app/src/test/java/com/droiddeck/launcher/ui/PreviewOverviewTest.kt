package com.droiddeck.launcher.ui

import android.app.Application
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.compositeOver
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

    @Test fun readableTextForAllPresetsAndConflictingCustomColors() {
        for (theme in listOf(Themes.GRAPHITE, Themes.PAPER, Themes.ICON_BLUE, Themes.ELECTRIC,
            Themes.INNER_GAMER, Themes.GRADIENT, Themes.CUSTOM, Themes.WHITE_RED, Themes.TRUE_BLACK)) {
            val palette = Themes.byId(theme)
            val surface = palette.surface.copy(alpha = 1f)
            for (preferred in listOf(palette.onBackground, palette.onSurfaceVariant, surface)) {
                val text = readablePanelText(surface, preferred).compositeOver(surface).luminance() + 0.05f
                val base = surface.luminance() + 0.05f
                assertTrue(theme, maxOf(text, base) / minOf(text, base) >= 4.5f)
            }
        }
    }

    @Test fun previewCheckIsFirstAndDisabledWhileChecking() {
        val checking = androidx.compose.runtime.mutableStateOf(false)
        lateinit var fixtureView: android.view.View
        compose.setContent {
            fixtureView = androidx.compose.ui.platform.LocalView.current
            DroidDeckTheme {
                PreviewOverview(33, true, true, checking.value, { checking.value = true }) {
                    androidx.compose.material3.TextButton(onClick = {}) { androidx.compose.material3.Text("GitHub 연결") }
                }
            }
        }
        compose.onNodeWithText("설치된 버전 · 33").assertIsDisplayed()
        val check = compose.onNodeWithText("Preview 확인").assertIsDisplayed().assertIsEnabled()
        val login = compose.onNodeWithText("GitHub 연결").assertIsDisplayed()
        assertTrue(check.fetchSemanticsNode().boundsInRoot.bottom <= login.fetchSemanticsNode().boundsInRoot.top)
        compose.runOnIdle { checkFixturePixels(fixtureView) }
        check.performClick()
        compose.onNodeWithText("Preview 확인 중").assertIsNotEnabled()
    }
}
