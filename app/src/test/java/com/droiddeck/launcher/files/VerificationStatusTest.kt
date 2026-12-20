package com.droiddeck.launcher.files

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import com.droiddeck.launcher.ui.DroidDeckTheme
import com.droiddeck.launcher.ui.createRobolectricComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.os.SystemClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class VerificationStatusTest {
    @get:Rule val compose = createRobolectricComposeRule()

    @Test fun timerAndSampleChangesStayVisibleWhenReattached() {
        val visible = mutableStateOf(true)
        val start = SystemClock.elapsedRealtime()
        val progress = mutableStateOf(VerificationProgress(VerificationStep.NAME, start, start))
        compose.setContent {
            DroidDeckTheme { if (visible.value) VerificationStatus(progress.value) }
        }
        compose.onNodeWithText("1/3 · 이름 변수 번역", substring = true).assertIsDisplayed()
        compose.runOnIdle { visible.value = false }
        compose.onNodeWithText("1/3 · 이름 변수 번역", substring = true).assertDoesNotExist()
        compose.runOnIdle {
            progress.value = VerificationProgress(VerificationStep.EDIT, start, SystemClock.elapsedRealtime())
            visible.value = true
        }
        compose.onNodeWithText("3/3 · 설정 변경 시험", substring = true).assertIsDisplayed()
        compose.onNodeWithText("전체", substring = true).assertIsDisplayed()
    }
}
