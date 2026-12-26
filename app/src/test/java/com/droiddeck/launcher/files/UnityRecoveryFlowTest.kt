package com.droiddeck.launcher.files

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w420dp-h860dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UnityRecoveryFlowTest {
    @get:Rule val compose = createRobolectricComposeRule()
    @get:Rule val temp = TemporaryFolder()

    @Test fun pendingEndpointRequiresSeparateApprovalAndRejectsLaterEdit() {
        val root = temp.newFolder("game").canonicalFile
        val files = org.robolectric.RuntimeEnvironment.getApplication().filesDir
        val receipt = files.resolve("xunity-564-" + UnityRelease.sha(root.path.toByteArray()))
        receipt.writeText("en0")
        val pending = files.resolve(receipt.name + ".online-pending")
        val before = UnitySetup.Plan(root,UnitySetup.Source.en,false,false).config.toByteArray()
        val after = UnityOnlineConfig.changed(before,UnitySetup.Source.en,true)
        val config = root.resolve(UnitySetup.CONFIG).apply { parentFile!!.mkdirs(); writeBytes(after) }
        pending.writeText(org.json.JSONObject().put("record","en0").put("createdDir",false)
            .put("before",java.util.Base64.getEncoder().encodeToString(before)).toString())
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    HanpaToolCard(root,"Fixture",UnityToolGuide(UnityToolGuide.Runtime.MONO,false))
                }
            }
        }
        fun await(text:String) = compose.waitUntil(10000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        val button = "중단된 온라인 번역 설정 복구 검토"
        fun open() {
            await(button)
            compose.onNodeWithText(button).performScrollTo().performClick()
            await("이전 설정 복구")
        }
        open()
        compose.onNodeWithText("취소").performClick()
        assertArrayEquals(after,config.readBytes())
        open()
        config.appendText("manual=true")
        compose.onNodeWithText("이전 설정 복구").performClick()
        await(OnlineFailure(OnlineStage.RECOVERY).message!!)
        assertTrue(config.readText().endsWith("manual=true"))
        assertTrue(pending.exists())
        config.writeBytes(after)
        open()
        compose.onNodeWithText("이전 설정 복구").performClick()
        await("중단된 온라인 번역 설정을 원래대로 복구했어요.")
        assertArrayEquals(before,config.readBytes())
        assertFalse(pending.exists())
    }

    @Test fun epicWrapperStillRequiresOfflineConfirmationInInstallDialog() {
        val root = temp.newFolder("epic").canonicalFile
        val epic = UnitySetupDiagnosisTest().epicFixture(root)
        val sdk = root.resolve("Crying Suns_Data/Managed/com.Epic.OnlineServices.dll")
        val bytes = eosFixture("com.Epic.OnlineServices")
        sdk.writeBytes(bytes)
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    HanpaToolCard(root,"Fixture",UnityToolGuide(UnityToolGuide.Runtime.MONO,false),epic)
                }
            }
        }
        compose.onNodeWithText("이 게임에 번역 도구 설치").performScrollTo().performClick()
        compose.waitUntil(10000) {
            compose.onAllNodesWithText("상점 서비스 SDK가 확인됐어요.",substring=true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("설치 승인").assertIsNotEnabled()
        compose.onNodeWithText("취소").performClick()
        assertArrayEquals(bytes,sdk.readBytes())
        assertFalse(root.resolve("BepInEx").exists())
    }
}
