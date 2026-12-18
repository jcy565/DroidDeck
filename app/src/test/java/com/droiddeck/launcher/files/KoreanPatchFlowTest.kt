package com.droiddeck.launcher.files

import android.app.Application
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.core.app.ActivityOptionsCompat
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w420dp-h860dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KoreanPatchFlowTest {
    @get:Rule val compose = createRobolectricComposeRule()
    @get:Rule val temp = TemporaryFolder()

    private fun awaitText(text: String) {
        compose.waitUntil(10_000) {
            compose.mainClock.advanceTimeBy(80)
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        println("Verified: $text")
    }

    private fun tap(text: String) {
        awaitText(text)
        compose.onNodeWithText(text).performScrollTo()
        compose.mainClock.advanceTimeBy(160)
        compose.onNodeWithText(text).assertIsDisplayed().assertIsEnabled().performClick()
        compose.mainClock.advanceTimeBy(160)
    }

    @Test fun chatDraftToDocumentThenImportPreviewApplyReopenAndRestore() {
        val original = "\uFEFF; Sample game\r\n[Menu]\r\nplay = Start game\r\nhello = Hello, {name}!\r\n"
        val localized = original.replace("Start game", "게임 시작").replace("Hello, {name}!", "안녕하세요, {name}!")
        val path = "locales/en.ini"
        fun game(id: String) = temp.newFolder(id).apply {
            resolve(path).apply { parentFile!!.mkdirs(); writeText(original) }
        }
        val author = game("author")
        val player = game("player")
        val saveBytes = byteArrayOf(0, -1, 3, 9, 13, 10)
        val save = player.resolve("saves/en.ini").apply { parentFile!!.mkdirs(); writeBytes(saveBytes) }
        val document = File(temp.root, "translation.ddko")
        val picker = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I,
                                             options: ActivityOptionsCompat?) {
                    if (input is String) assertEquals(document.name, input)
                    dispatchResult(requestCode, Uri.fromFile(document))
                }
            }
        }
        val root = mutableStateOf(author)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
                DroidDeckTheme {
                    key(root.value) {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            GameAiPanel("Sample game", root.value, sessionRunning = false)
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(320)
        compose.onNode(hasSetTextAction()).performTextReplacement("한글 패치 만들어줘")
        tap("AI에게 보내기")
        awaitText("현재 버전에 맞는 번역 2 / 2 · 현재 1번째")
        tap("설치 미리보기")
        awaitText("− Hello, {name}!")
        awaitText("+ 안녕하세요, {name}!")
        tap("패치 내보내기")
        awaitText("패치를 내보냈습니다.")
        assertTrue(document.length() > 0)
        assertArrayEquals(original.toByteArray(), author.resolve(path).readBytes())
        compose.onNodeWithText("닫기").assertIsEnabled().performClick()
        compose.mainClock.advanceTimeBy(320)
        compose.runOnIdle { root.value = player }

        val entry = "한글 패치 · 제작·가져오기·복원"
        tap(entry)
        awaitText("현재 버전에 맞는 번역 0 / 2 · 현재 1번째")
        tap("패치 가져오기")
        awaitText("현재 원문과 일치하는 번역 2개를 가져왔습니다.")
        compose.onNodeWithText("백업 후 설치").assertDoesNotExist()
        tap("설치 미리보기")
        awaitText("+ 게임 시작")
        awaitText("+ 안녕하세요, {name}!")
        assertArrayEquals(original.toByteArray(), player.resolve(path).readBytes())
        assertArrayEquals(saveBytes, save.readBytes())
        tap("백업 후 설치")
        awaitText("패치를 적용했습니다. 게임에서 표시를 확인하세요.")
        assertArrayEquals(localized.toByteArray(), player.resolve(path).readBytes())
        assertArrayEquals(saveBytes, save.readBytes())
        compose.onNodeWithText("닫기").assertIsEnabled().performClick()
        compose.mainClock.advanceTimeBy(320)
        tap(entry)
        tap("패치 제거 · 원본 복원")
        awaitText("원본으로 복원했습니다.")
        assertArrayEquals(original.toByteArray(), player.resolve(path).readBytes())
        assertArrayEquals(saveBytes, save.readBytes())
    }
}
