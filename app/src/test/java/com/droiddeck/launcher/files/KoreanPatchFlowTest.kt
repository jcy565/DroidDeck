package com.droiddeck.launcher.files

import android.app.Application
import com.droiddeck.launcher.core.GameEnvironment
import com.droiddeck.launcher.core.GameResolution
import com.droiddeck.launcher.session.GameEnvironmentStore
import com.droiddeck.launcher.session.NoSteamLaunch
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
import androidx.compose.ui.semantics.SemanticsActions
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
import kotlinx.coroutines.Dispatchers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w420dp-h860dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KoreanPatchFlowTest {
    @get:Rule val compose = createRobolectricComposeRule()
    @get:Rule val temp = TemporaryFolder()
    private val hanpaServices = HanpaServiceFixture()
    private val reviewBatchServices = ReviewBatchServiceFixture()
    private val explicitGraphicsFixtureRoots = mutableListOf<File>()
    @org.junit.After fun finishFixtureScan() {
        hanpaServices.close(temp.root)
        reviewBatchServices.close(temp.root)
        finishUndeliveredGraphicsScan(temp.root)
        // The Witcher fixtures are placed under the mock Steam library, not TemporaryFolder.
        // Drain only those targets owned by this test before Robolectric drops their watchdog.
        explicitGraphicsFixtureRoots.forEach(::finishUndeliveredGraphicsScan)
    }

    private fun awaitText(text: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        println("Verified: $text")
    }

    private fun tap(text: String, expected: HanpaTarget? = null) {
        awaitText(text)
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText(text) and isEnabled()).fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithText(text).performScrollTo()
        compose.onNodeWithText(text).assertIsDisplayed().assertIsEnabled().performClick()
        if (text in setOf("한패 만들기","기존 한패 검토 · 가져오기","검색한 언어 파일 모두 보기","제작·이어하기"))
            compose.runOnIdle { hanpaServices.dispatch(temp.root,expected) }
        if (text == "이 게임에 번역 도구 설치") compose.runOnIdle { dispatchUnityService() }
        if (text == batch) compose.runOnIdle { reviewBatchServices.dispatch(temp.root) }
    }

    @Test fun manualSelectionCompletesWhileClosedAndReopensOnlyTheChosenDraft() {
        // Opening AI settings otherwise starts a model update check on the same service.
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        assertTrue(app.getSharedPreferences("ai_model_ui",0).edit().putBoolean("automatic",false).commit())
        val root = temp.newFolder("manual").canonicalFile
        val chosen = root.resolve("en.properties").apply { writeText("x=Find {name}") }
        val other = root.resolve("other.properties").apply { writeText("y=Open door") }
        val visible = mutableStateOf(true)
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                if (visible.value) Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Manual",root,false,localKorean = {
                        calls.add(it)
                        entered.countDown()
                        check(release.await(15,java.util.concurrent.TimeUnit.SECONDS))
                        "{name} 찾기"
                    })
                }
            }
        }
        val key = HanpaTarget(root,"Manual")
        tap("AI 설정")
        tap("기존 한패 검토 · 가져오기",key)
        awaitText("한글 패치 검토")
        assertTrue(calls.isEmpty())
        val prior = requireNotNull(HanpaJobs.jobs.states.value[key]?.result)
        assertEquals(HanpaMode.REVIEW,prior.mode)
        val index = prior.scan.tables.indexOfFirst { it.path == chosen.name }
        compose.onAllNodesWithText("제작·이어하기")[index].performScrollTo().performClick()
        compose.runOnIdle { hanpaServices.dispatch(temp.root,key) }
        try {
            compose.waitUntil(10000) { entered.count == 0L }
            awaitText("한패 제작 중지")
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
        } finally { release.countDown() }
        compose.waitUntil(10000) { HanpaJobs.jobs.states.value[key]?.result?.mode == HanpaMode.SELECTED }
        compose.runOnIdle { visible.value = true }
        awaitText("현재 버전에 맞는 번역 1 / 1 · 현재 1번째")
        assertEquals(listOf("Find {name}"),calls.toList())
        compose.onNodeWithText("백업 후 설치").assertDoesNotExist()
        assertEquals("x=Find {name}",chosen.readText())
        assertEquals("y=Open door",other.readText())
        compose.runOnIdle { visible.value = false }
        compose.waitForIdle()
        chosen.writeText("x=Changed {name}")
        compose.runOnIdle { visible.value = true }
        awaitText(HanpaJobs.STALE)
        compose.onNodeWithText("설치 미리보기").assertDoesNotExist()
        assertEquals(1,calls.size)
        assertEquals("x=Changed {name}",chosen.readText())
    }

    @Test fun cancelManualChoiceFromReopenedPanelRejectsLateTranslation() {
        val root = temp.newFolder("cancel-manual").canonicalFile
        val source = root.resolve("en.properties").apply { writeText("x=Find {name}") }
        root.resolve("dialogue.json").writeText("{broken")
        val visible = mutableStateOf(true)
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        compose.setContent {
            DroidDeckTheme {
                if (visible.value) Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Cancel",root,false,localKorean = {
                        entered.countDown()
                        check(release.await(15,java.util.concurrent.TimeUnit.SECONDS))
                        "{name} 찾기"
                    })
                }
            }
        }
        tap("한패 만들기")
        tap("제작·이어하기")
        try {
            compose.waitUntil(10000) { entered.count == 0L }
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
            compose.runOnIdle { visible.value = true }
            tap("한패 제작 중지")
        } finally { release.countDown() }
        val key = HanpaTarget(root,"Cancel")
        compose.waitUntil(10000) { HanpaJobs.jobs.states.value[key]?.id == null }
        awaitText(HanpaJobs.CANCELLED)
        assertNull(HanpaJobs.jobs.states.value[key]?.result)
        assertEquals("x=Find {name}",source.readText())
        assertFalse(KoreanBuild.projectFile(org.robolectric.RuntimeEnvironment.getApplication().filesDir,
            root,source.name).exists())
    }

    @Test fun leaveAndReopenOneTapBatchBeforeReviewWithoutRestarting() {
        val root = temp.newFolder("detached").canonicalFile
        val original = "a=Find {name}"
        val file = root.resolve("en.properties").apply { writeText(original) }
        val visible = mutableStateOf(true)
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val calls = java.util.concurrent.atomic.AtomicInteger()
        compose.setContent {
            DroidDeckTheme {
                if (visible.value) Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Detached",root,false,localKorean = {
                        calls.incrementAndGet()
                        entered.countDown()
                        check(release.await(15,java.util.concurrent.TimeUnit.SECONDS))
                        "{name} 찾기"
                    })
                }
            }
        }
        val target = HanpaTarget(root,"Detached")
        tap("한패 만들기")
        try {
            compose.waitUntil(10_000) { entered.count == 0L }
            val id = requireNotNull(HanpaJobs.jobs.states.value[target]?.id)
            compose.onNodeWithText("한패 만들기").assertIsNotEnabled()
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
            compose.runOnIdle { visible.value = true }
            awaitText("한패 제작 중지")
            assertEquals(id,HanpaJobs.jobs.states.value[target]?.id)
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
        } finally { release.countDown() }
        compose.waitUntil(10_000) { HanpaJobs.jobs.states.value[target]?.result != null }
        compose.runOnIdle { visible.value = true }
        awaitText("현재 버전에 맞는 번역 1 / 1 · 현재 1번째")
        assertEquals(1,calls.get())
        assertEquals(original,file.readText())
        compose.onNodeWithText("백업 후 설치").assertDoesNotExist()
    }

    @Test fun rejectedLanguageFileRequiresReviewAndDisplaysObservedRowsWithoutTranslation() {
        val root = temp.newFolder("partial-language-scan")
        val dir = root.resolve("locales/en").apply { mkdirs() }
        val good = dir.resolve("menu.properties").apply { writeText("play=Start game\nwait=Wait %d") }
        val bad = dir.resolve("dialogue.json").apply { writeText("{broken") }
        val calls = java.util.concurrent.atomic.AtomicInteger()
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Partial language",root,false,localKorean={ calls.incrementAndGet(); "번역" })
                }
            }
        }
        tap("한패 만들기")
        awaitText("한글 패치 검토")
        compose.onNodeWithTag("hanpa_scan_scope").assertTextContains("원문 항목 합계 2개",substring=true)
        compose.onNodeWithTag("hanpa_scan_scope").assertTextContains("읽기 또는 형식 오류 1개",substring=true)
        assertEquals(0,calls.get())
        assertEquals("play=Start game\nwait=Wait %d",good.readText())
        assertEquals("{broken",bad.readText())
    }

    private fun tapTextureControl(tag: String) {
        val control = compose.onNodeWithTag(tag)
        try {
            compose.waitUntil(10_000) { runCatching { control.assertIsEnabled() }.isSuccess }
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError(compose.onAllNodes(isRoot()).fetchSemanticsNodes().indices.joinToString("\n") {
                compose.onAllNodes(isRoot())[it].printToString()
            }, e)
        }
        control.performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
    }

    @Test fun fourRowExportRemainsReviewableBesideLargerDialogue() {
        val root = temp.newFolder("tiny-export")
        val path = "StreamingAssets/localizedText_en.json"
        val original = """{"items":[{"key":"play","value":"Find {name}"},{"key":"options","value":"Options"},{"key":"back","value":"Back"},{"key":"quit","value":"Exit"}]}"""
        val tiny = root.resolve(path).apply { parentFile!!.mkdirs(); writeText(original) }
        val lines = (1..16).joinToString("\n") { "line$it=Wait $it %d" }
        val dialogue = root.resolve("locales/en/dialogue.properties").apply { parentFile!!.mkdirs(); writeText(lines) }
        val dir = org.robolectric.RuntimeEnvironment.getApplication().filesDir
        val file = KoreanBuild.projectFile(dir, root, path)
        val rows = LanguageTable.parse(path,original).zip(listOf("{name} 찾기","설정","뒤로","종료"))
            .associate { (entry,value) -> entry.key to KoreanProperties.Translation(KoreanProperties.digest(entry.source), value) }
        KoreanProperties.save(file,KoreanProperties.Project(path,rows))
        val saved = file.readBytes()
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Export",root,false)
                }
            }
        }
        tap("한패 만들기")
        awaitText("locales/en/dialogue.properties")
        awaitText("경로나 항목 이름이 대사·메뉴와 관련돼요. 이 파일에서 16개를 읽었어요.")
        val close = compose.onNodeWithText("닫기")
        compose.waitUntil(10_000) { runCatching { close.assertIsEnabled() }.isSuccess }
        close.performClick()
        tap("검색한 언어 파일 모두 보기")
        val warning = "이 파일에서 4개만 읽었어요. 게임 전체 분량은 알 수 없어요. 대사·메뉴 후보 locales/en/dialogue.properties에서 16개를 읽었어요."
        awaitText(warning)
        compose.onAllNodesWithText("검토·가져오기")[1].performScrollTo().performClick()
        awaitText(path)
        awaitText(warning)
        awaitText("현재 버전에 맞는 번역 4 / 4 · 현재 1번째")
        awaitText("이 파일의 초안이 모두 준비됐어요. 게임 전체 번역 여부는 확인되지 않았어요.")
        tap("설치 미리보기")
        awaitText("이 파일의 4개 항목이 모두 바뀝니다.")
        assertArrayEquals(saved,file.readBytes())
        assertEquals(original,tiny.readText())
        assertEquals(lines,dialogue.readText())
    }

    @Test fun oneTapShowsFileCompletionAndRemainingGameCandidates() {
        val root = temp.newFolder("multi")
        val en = root.resolve("locales/en").apply { mkdirs() }
        val menu = en.resolve("menu.properties").apply { writeText("a=Start game") }
        val dialogue = en.resolve("dialogue.properties").apply { writeText("b=Find {name}") }
        val sample = en.resolve("demo.json").apply { writeText("""{"test":"Example"}""") }
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Multiple",root,false,localKorean = { calls.add(it); "{name} 찾기" })
                }
            }
        }
        fun closeReview() {
            val button = compose.onNodeWithText("닫기")
            compose.waitUntil(10_000) { runCatching { button.assertIsEnabled() }.isSuccess }
            button.performClick()
        }
        tap("한패 만들기")
        awaitText("locales/en/dialogue.properties")
        awaitText("이 파일의 초안이 모두 준비됐어요. 게임 전체 번역 여부는 확인되지 않았어요.")
        awaitText("검색한 원문 후보 3개 · 아직 안 연 일반 후보 1개 · 예제 후보 1개")
        closeReview()
        tap("다음 초안 검토 · 1개 남음")
        awaitText("locales/en/menu.properties")
        awaitText("검색한 원문 후보 3개 · 아직 안 연 일반 후보 0개 · 예제 후보 1개")
        closeReview()
        tap("검색한 언어 파일 모두 보기")
        awaitText("locales/en/demo.json · 1개")
        awaitText("작은 예제 후보 · 직접 확인 가능")
        assertEquals(listOf("Find {name}"),calls)
        assertEquals("a=Start game",menu.readText())
        assertEquals("b=Find {name}",dialogue.readText())
        assertEquals("""{"test":"Example"}""",sample.readText())
    }

    @Test fun fullKoreanMenuDoesNotMaskPartialDialogueWithoutModel() {
        val root = temp.newFolder("paired")
        val en = """{"items":[{"key":"a","value":"Find {name}"},{"key":"b","value":"Wait %d"}]}"""
        val full = """{"items":[{"key":"a","value":"{name} 찾기"},{"key":"b","value":"%d 대기"}]}"""
        val partial = """{"items":[{"key":"a","value":"{name} 찾기"}]}"""
        for (dir in listOf("Menu","Dialogue")) {
            val folder = root.resolve(dir).apply { mkdirs() }
            folder.resolve("localizedText_en.json").writeText(en)
            folder.resolve("localizedText_ko.json").writeText(if (dir == "Menu") full else partial)
        }
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Paired",root,false)
                }
            }
        }
        tap("한패 만들기")
        awaitText("Dialogue/localizedText_en.json")
        awaitText("검색한 원문 후보 2개 · 아직 안 연 일반 후보 0개 · 한국어 일치 1개")
        awaitText("현재 버전에 맞는 번역 1 / 2 · 현재 2번째")
        awaitText("Wait %d")
        assertEquals(full,root.resolve("Menu/localizedText_ko.json").readText())
        assertEquals(partial,root.resolve("Dialogue/localizedText_ko.json").readText())
        assertEquals(en,root.resolve("Dialogue/localizedText_en.json").readText())
    }

    @Test fun oneTapReusesPartialSiblingThenReviewsInstallsAndRestores() {
        val root = temp.newFolder("partial-sibling")
        val path = "Demo/localizedText_en.json"
        val original = "\uFEFF" + """{"items":[{"key":"open","value":"Open gate"},{"key":"leave","value":"Return home"}]}""" + "\r\n"
        val korean = """{"items":[{"key":"open","value":"문 열기"}]}"""
        val en = root.resolve(path).apply { parentFile!!.mkdirs(); writeText(original) }
        val ko = root.resolve("Demo/localizedText_ko.json").apply { writeText(korean) }
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Demo", root, false, localKorean = { calls.add(it); "집으로 돌아가기" })
                }
            }
        }
        tap("한패 만들기")
        awaitText("현재 버전에 맞는 번역 2 / 2 · 현재 1번째")
        tap("설치 미리보기")
        assertEquals(listOf("Return home"), calls)
        assertArrayEquals(original.toByteArray(), en.readBytes())
        assertArrayEquals(korean.toByteArray(), ko.readBytes())
        tap("백업 후 설치")
        awaitText("패치를 적용했습니다. 게임에서 표시를 확인하세요.")
        assertEquals(original.replace("Open gate", "문 열기").replace("Return home", "집으로 돌아가기"), en.readText())
        assertArrayEquals(korean.toByteArray(), ko.readBytes())
        tap("패치 제거 · 원본 복원")
        awaitText("원본으로 복원했습니다.")
        assertArrayEquals(original.toByteArray(), en.readBytes())
        assertArrayEquals(korean.toByteArray(), ko.readBytes())
    }

    @Test fun packedDialogueWithoutLooseLanguagesNeedsReviewAndRestoresWholeBundle() =
        packedReview(UnityBundleTest().bundle(), "CAB-a/dialogue_en.csv", Charsets.UTF_8)

    @Test fun utf16MenuWithoutLooseLanguagesNeedsReviewAndRestoresWholeBundle() =
        packedReview(UnityBundleTest().menuBundle(), "CAB-a/MainMenu.csv", Charsets.UTF_16LE)

    private fun packedReview(original: ByteArray, source: String, charset: java.nio.charset.Charset) {
        val root = temp.newFolder("Packed")
        val path = "Game_Data/StreamingAssets/Offline Text/dialogue.bundle"
        val file = root.resolve(path).apply { parentFile!!.mkdirs(); writeBytes(original) }
        val save = root.resolve("saves/story.bundle").apply { parentFile!!.mkdirs(); writeBytes(original) }
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        val identity = mutableStateOf("Packed")
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    // Use the real resource transaction and UI, with a deterministic dispatcher
                    // for this tiny local fixture; application defaults remain Dispatchers.IO.
                    GameAiPanel("Packed",root,false,identity = identity.value,localKorean = { calls.add(it); "대기 {name} %d" },
                        resourceIo = Dispatchers.Unconfined)
                }
            }
        }
        tap("한패 만들기")
        tap(source)
        val title = "압축 한패 · $source"
        awaitText(title)
        assertEquals(listOf("Wait {name} %d"),calls.toList())
        tap("백업 후 적용")
        awaitText("위 1개 파일을 백업한 뒤 교체할까요?")
        assertArrayEquals(original,file.readBytes())
        tap("확인")
        val storage = org.robolectric.RuntimeEnvironment.getApplication().noBackupFilesDir
        compose.waitUntil(10_000) { compose.onAllNodesWithText("위 1개 파일을 백업한 뒤 교체할까요?").fetchSemanticsNodes().isEmpty() }
        awaitText("리소스 복원 검토")
        val backup = ContentTransactions.records(storage,root).single()
        assertEquals(title,ContentTransactions.record(storage,root,backup).getString("title"))
        compose.runOnIdle { identity.value = "Packed reopened without chat" }
        compose.waitForIdle()
        tap("리소스 복원 검토")
        val entries = EnginePack.read(file.readBytes()).entries
        assertTrue(UnityText.inspect(entries.first().bytes).single().bytes.toString(charset).contains("Oui,대기 {name} %d"))
        assertArrayEquals(EnginePack.read(original).entries.last().bytes,entries.last().bytes)
        assertArrayEquals(original,save.readBytes())
        try {
            awaitText("$title\n$path")
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError(compose.onAllNodes(isRoot()).fetchSemanticsNodes().indices.joinToString("\n") {
                compose.onAllNodes(isRoot())[it].printToString()
            },e)
        }
        tap("이 백업으로 복원")
        awaitText("$title\n$path\n백업으로 되돌릴까요? 적용 뒤 수정된 파일은 덮어쓰지 않습니다.")
        tap("확인")
        compose.waitUntil(10_000) { ContentTransactions.records(storage,root).isEmpty() }
        assertArrayEquals(original,file.readBytes())
        assertArrayEquals(original,save.readBytes())
    }

    @Test fun multilineUnityExportPreservesManualLineAndRestoresBytes() =
        reviewCsv("unityLine.0.101.a", "\uFEFFKey,Id,Shared Comments,English(en)\r\na,101,\"note,\nprivate\",\"Open gate\r\n\nWait, {name} %d 🌙\"\r\n")

    @Test fun unityExportKeepsManualEditsAndNumericIdsThroughApproval() =
        reviewCsv("unity.101.a", "\uFEFFKey,Id,English(en)\r\na,101,Open gate\r\nb,102,\"Wait, {name} %d 🌙\"\r\n")

    @Test fun quotedDialogueCsvPreservesManualCorrectionsUntilApprovalAndRestoresBytes() =
        reviewCsv("a", "\uFEFF\"key\",\"value\"\r\n\"a\",\"Open gate\"\r\n\"b\",\"Wait, {name} %d 🌙\"\r\n")

    @Test fun multilingualExportFillsOnlyKoreanGapsAndRestoresBytes() {
        val original = "\uFEFFKey,Id,English(en),French(fr),Korean(ko)\r\na,101,Open gate,Oui,\r\n" +
            "b,102,\"Wait, {name} %d 🌙\",Non,\"\"\r\nc,103,Skip,Oui,기존 번역\r\n"
        reviewCsv("unityKo.101.a",original,original.replace("Oui,\r","Oui,문을 열어라\r")
            .replace("Non,\"\"","Non,\"대기, \"\"잠깐\"\" {name} %d 🌙\""))
    }

    @Test fun quotedUnityHeadersUseOnlyEmptyDestinationThroughApproval() {
        val original = "\uFEFF\"Key\",\"Id\",\"English(en)\",\"Korean(ko)\"\r\n" +
            "\"a\",\"101\",\"Open gate\",\"\"\r\n\"b\",\"102\",\"Wait, {name} %d 🌙\","
        reviewCsv("unityKo.101.a",original,original.replace(",\"\"\r",",\"문을 열어라\"\r") +
            "\"대기, \"\"잠깐\"\" {name} %d 🌙\"")
    }

    private fun reviewCsv(key: String, original: String, multilingual: String? = null) {
        val root = temp.newFolder("quoted-dialogue")
        val path = "locales/en/dialogue.csv"
        val file = root.resolve(path).apply { parentFile!!.mkdirs(); writeText(original) }
        val dir = org.robolectric.RuntimeEnvironment.getApplication().filesDir
        val saved = KoreanBuild.projectFile(dir,root,path)
        val correction = KoreanProperties.Translation(KoreanProperties.digest("Open gate"),"문을 열어라")
        KoreanProperties.save(saved,KoreanProperties.Project(path,mapOf(key to correction)))
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Quoted",root,false,localKorean = { calls.add(it); "대기, \"잠깐\" {name} %d 🌙" })
                }
            }
        }
        tap("한패 만들기")
        awaitText("현재 버전에 맞는 번역 2 / 2 · 현재 1번째")
        tap("설치 미리보기")
        awaitText("+ 문을 열어라")
        assertEquals(listOf("Wait, {name} %d 🌙"),calls)
        assertArrayEquals(original.toByteArray(),file.readBytes())
        tap("백업 후 설치")
        awaitText("패치를 적용했습니다. 게임에서 표시를 확인하세요.")
        val expected = multilingual ?: original.replace("Open gate","문을 열어라").replace("Wait,","대기, \"\"잠깐\"\"")
        assertArrayEquals(expected.toByteArray(),file.readBytes())
        tap("패치 제거 · 원본 복원")
        awaitText("원본으로 복원했습니다.")
        assertArrayEquals(original.toByteArray(),file.readBytes())
        assertEquals(correction,saved.inputStream().use { KoreanProperties.decode(it,path) }.rows[key])
    }

    @Test fun largerLooseUnityMenuDoesNotHidePackedDialogueFromActualReview() {
        val root = temp.newFolder("unity-mixed-large").canonicalFile
        root.resolve("UnityPlayer.dll").writeText("fixture")
        val path = "Game_Data/StreamingAssets/Offline Text/dialogue.bundle"
        val original = UnityBundleTest().bundle()
        val bundle = root.resolve(path).apply { parentFile!!.mkdirs(); writeBytes(original) }
        val menuPath = "Game_Data/StreamingAssets/localizedText_en.json"
        val json = """{"items":[{"key":"a","value":"Open"},{"key":"b","value":"Exit"},{"key":"c","value":"Options"},{"key":"d","value":"Back"},{"key":"e","value":"Play"},{"key":"f","value":"Pause"}]}"""
        val menu = root.resolve(menuPath).apply { writeText(json) }
        val save = root.resolve("saves/story.bundle").apply { parentFile!!.mkdirs(); writeBytes(original) }
        val scan = KoreanBuild.scan(root,"") {}
        assertTrue(scan.mixedUnity)
        assertEquals(6,scan.tables.single().count)
        assertEquals(listOf(path),scan.unityTables)
        assertTrue(KoreanBuild.scan(root,"localizedText_en.json") {}.unityTables.isEmpty())
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Mixed large",root,false,resourceIo = Dispatchers.Unconfined)
                }
            }
        }
        tap("한패 만들기")
        awaitText("이 파일에서 6개를 읽었어요. 이 초안에는 Unity 에셋이 포함되지 않아요. 닫은 뒤 추가 검사 결과를 확인하세요.")
        awaitText("현재 버전에 맞는 번역 0 / 6 · 현재 1번째")
        compose.onNodeWithText("닫기").assertIsEnabled().performClick()
        tap("Unity 언어 표 따로 검토")
        awaitText("CAB-a/dialogue_en.csv")
        assertEquals(json,menu.readText())
        assertArrayEquals(original,bundle.readBytes())
        assertArrayEquals(original,save.readBytes())
    }

    @Test fun tinyUnityExportKeepsDirectReviewBeforeOptionalUnsupportedAssetGuide() {
        val root = temp.newFolder("unity-mixed")
        val original = """{"items":[{"key":"a","value":"Open"},{"key":"b","value":"Exit"},{"key":"c","value":"Find {name}"},{"key":"d","value":"Wait %d"}]}"""
        val files = mapOf("UnityPlayer.dll" to "fixture", "Sample_Data/Managed/Assembly-CSharp.dll" to "fixture",
            "MonoBleedingEdge/EmbedRuntime/mono-2.0-bdwgc.dll" to "fixture",
            "Sample_Data/resources.assets" to "unsupported".repeat(8),
            "Sample_Data/StreamingAssets/localizedText_en.json" to original)
        files.forEach { (path,text) -> root.resolve(path).apply { parentFile!!.mkdirs(); writeText(text) } }
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { GameAiPanel("Sample",root,false) }
            }
        }
        tap("한패 만들기")
        awaitText("이 파일에서 4개만 읽었어요. 게임 전체 분량은 알 수 없어요. 이 초안에는 Unity 에셋이 포함되지 않아요. 닫은 뒤 추가 검사 결과를 확인하세요.")
        awaitText("현재 버전에 맞는 번역 0 / 4 · 현재 1번째")
        compose.onNodeWithText("닫기").assertIsEnabled().performClick()
        awaitText("Unity 에셋이 있지만 제한된 검사에서 편집 가능한 언어 표를 확인하지 못했어요. JSON 한패는 에셋 속 대사를 번역하지 않아요.")
        compose.onNodeWithText("Unity 번역 도구 받기").assertDoesNotExist()
        compose.onNodeWithText("Unity 언어 표 따로 검토").assertDoesNotExist()
        tap("외부 번역 도구 호환 정보 보기")
        awaitText("XUnity.AutoTranslator-BepInEx-5.6.4.zip")
        compose.onNodeWithText("설치 승인").assertDoesNotExist()
        assertEquals(files,root.walk().filter { it.isFile }.associate { it.relativeTo(root).path to it.readText() })
    }

    @Test fun epicUnityRegistrationCanBeCorrectedAndReviewedWithoutTransfer() {
        val root = temp.newFolder("Epic").canonicalFile.resolve("Crying Suns")
        val epic = UnitySetupDiagnosisTest().epicFixture(root)
        val record = root.resolve(".droiddeck-store.json")
        val original = record.readText()
        record.writeText(original.replace("fixture-id","different"))
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Crying Suns",root.parentFile!!.resolve("./Crying Suns"),false,epicInstall=epic)
                }
            }
        }
        tap("한패 만들기")
        tap("이 게임에 번역 도구 설치")
        awaitText(UnitySetup.Blocked(UnitySetup.BlockReason.EPIC).userText)
        record.writeText(original)
        tap("이 게임에 번역 도구 설치")
        awaitText("XUnity 한국어 설정")
        awaitText(root.path)
        compose.onNodeWithText("설치 승인").assertIsNotEnabled()
        compose.onNodeWithText("취소").performClick()
        assertFalse(root.resolve("BepInEx").exists())
        assertFalse(root.resolve("winhttp.dll").exists())
        assertEquals(original,record.readText())
    }

    @Test fun noLanguageResourceOffersOptionalUnityDownloadOnlyAfterHanpaTap() {
        val root = temp.newFolder("unity-example")
        val files = listOf("UnityPlayer.dll", "Sample_Data/Managed/Assembly-CSharp.dll",
            "MonoBleedingEdge/EmbedRuntime/mono-2.0-bdwgc.dll")
        files.forEach { root.resolve(it).apply { parentFile!!.mkdirs(); writeText("fixture") } }
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Sample", root, false, localKorean = { error("No source") })
                }
            }
        }
        compose.onNodeWithText("Unity 번역 도구 받기").assertDoesNotExist()
        tap("한패 만들기")
        awaitText("Unity 번역 도구 받기")
        awaitText("XUnity.AutoTranslator-BepInEx-5.6.4.zip")
        tap("이 게임에 번역 도구 설치")
        awaitText("Windows 64비트 Unity 실행 파일과 라이브러리를 확인하지 못했어요. [DD-XUNITY-BINARY]")
        compose.onNodeWithText("설치 승인").assertDoesNotExist()
        assertEquals(files.sorted(), root.walk().filter { it.isFile }.map { it.relativeTo(root).path }.toList().sorted())
    }

    @Test fun manualRepairInsertsExactVariablesAndSkipsCompletedRows() {
        val root = temp.newFolder("repair")
        val path = "en.properties"
        val text = "a=Find {name}\nb=Exit\nc=Wait %d\n"
        root.resolve(path).writeText(text)
        val dir = org.robolectric.RuntimeEnvironment.getApplication().filesDir
        val file = KoreanBuild.projectFile(dir, root, path)
        val saved = KoreanProperties.Translation(KoreanProperties.digest("Exit"), "종료")
        KoreanProperties.save(file, KoreanProperties.Project(path, mapOf("b" to saved)))
        compose.setContent {
            DroidDeckTheme { KoreanPatchDialog(root, path, { error("manual") }, close = {}) }
        }
        awaitText("Find {name}")
        val editableTranslation = hasSetTextAction() and isEnabled()
        compose.waitUntil(10_000) {
            compose.onAllNodes(editableTranslation).fetchSemanticsNodes().size == 1
        }
        compose.onNode(editableTranslation).assertIsDisplayed().performTextReplacement("찾기 ")
        tap("끝에 추가 · {name}")
        tap("저장 후 다음 미완료 항목")
        awaitText("현재 버전에 맞는 번역 2 / 3 · 현재 3번째")
        awaitText("끝에 추가 · %d")
        val rows = file.inputStream().use { KoreanProperties.decode(it, path) }.rows
        assertEquals("찾기 {name}", rows.getValue("a").value)
        assertEquals(saved, rows["b"])
        assertEquals(text, root.resolve(path).readText())
    }

    @Test fun patchStartsWithLocalDraftActionAndKeepsExternalSettingsCollapsed() {
        val root = temp.newFolder("simple-ui")
        root.resolve("strings.properties").writeText("menu=Start game\n")
        compose.setContent {
            DroidDeckTheme {
                KoreanPatchDialog(root, "strings.properties", { "게임 시작" }, close = {})
            }
        }
        awaitText("AI 초안 만들기 · 최대 10개")
        compose.onNodeWithText("Continue with ChatGPT").assertDoesNotExist()
        compose.onNodeWithText("무료 OpenRouter 도움 허용").assertDoesNotExist()
        compose.onNodeWithText("menu").assertDoesNotExist()
        tap("파일 세부 정보")
        awaitText("menu")
        tap("파일 세부 정보 접기")
        compose.onNodeWithText("menu").assertDoesNotExist()
        tap("외부 AI 설정")
        awaitText("무료 OpenRouter 도움 허용")
        tap("외부 AI 설정 접기")
        compose.onNodeWithText("무료 OpenRouter 도움 허용").assertDoesNotExist()
    }

    @Test fun gameTabKeepsConversationAndComposerAcrossSettingsBack() {
        val root = temp.newFolder("settings-game")
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        context.getSharedPreferences("ai_model_ui", 0).edit().putBoolean("automatic", false).commit()
        val stored = ConversationStore(context, "Test|${root.absolutePath}")
        stored.append("나", "첫 질문")
        stored.append("도구 fixture", "debug fixture")
        stored.append("DroidDeck AI · 답변", "첫 답변")
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Test", root, false, gameId = "663003")
                }
            }
        }
        awaitText("첫 답변")
        compose.onNodeWithText("한패 만들기").assertIsEnabled()
        compose.onNodeWithText("게임 최적화").assertIsEnabled()
        for (hidden in listOf("debug fixture", "AI 모델 관리", "복사", "고급 도구", "파일 작업 시작"))
            compose.onNodeWithText(hidden).assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextReplacement("다음 질문")
        tap("AI 설정")
        awaitText("AI 모델 관리")
        awaitText("작업 기록")
        compose.runOnIdle {
            val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog
            dialog.onBackPressedDispatcher.onBackPressed()
        }
        awaitText("다음 질문")
        compose.onNodeWithText("AI 모델 관리").assertDoesNotExist()
        assertEquals(3, stored.load().size)
    }

    @Test fun oneTapBuildsOfflineDraftAndWaitsForReview() {
        val root = temp.newFolder("single-source")
        val source = root.resolve("strings.properties").apply { writeText("menu=Start game\n") }
        val save = root.resolve("slot.sav").apply { writeText("keep") }
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Draft", root, false, localKorean = { "게임 시작" })
                }
            }
        }
        tap("한패 만들기")
        awaitText("현재 버전에 맞는 번역 1 / 1 · 현재 1번째")
        compose.onNodeWithText("백업 후 설치").assertDoesNotExist()
        tap("설치 미리보기")
        awaitText("+ 게임 시작")
        assertEquals("menu=Start game\n", source.readText())
        assertEquals("keep", save.readText())
    }

    @Test fun oneTapPrioritizesRealMenuOverDemoAndLeavesBothUntouched() {
        val root = temp.newFolder("ranked")
        val menu = root.resolve("en/menu.properties").apply {
            parentFile!!.mkdirs()
            writeText("play=Start game\n")
        }
        val sample = root.resolve("Demo/en.json").apply {
            parentFile!!.mkdirs()
            writeText("""{"test":"Sample text"}""")
        }
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Ranked",root,false,localKorean = { error("expected glossary") })
                }
            }
        }
        tap("한패 만들기")
        awaitText("현재 버전에 맞는 번역 1 / 1 · 현재 1번째")
        tap("설치 미리보기")
        awaitText("+ 게임 시작")
        assertEquals("play=Start game\n",menu.readText())
        assertEquals("""{"test":"Sample text"}""",sample.readText())
    }

    @Test fun nativeKoreanTextIsPreferredWithoutDraftOrWrites() {
        val root = temp.newFolder("native-korean")
        val ko = root.resolve("ko.properties").apply { writeText("menu=게임 시작\n") }
        val en = root.resolve("en.properties").apply { writeText("menu=Start game\n") }
        val calls = java.util.concurrent.atomic.AtomicInteger()
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Native", root, false, localKorean = { calls.incrementAndGet(); "번역" })
                }
            }
        }
        tap("한패 만들기")
        awaitText("한국어 문장을 찾았어요. 게임 언어 설정에서 한국어를 확인하세요.")
        assertEquals(0, calls.get())
        assertEquals("menu=게임 시작\n", ko.readText())
        assertEquals("menu=Start game\n", en.readText())
    }

    @Test fun automaticBatchRequiresOneBoundedLocaleDirectory() {
        val entries = listOf("en/menu.properties", "en/story.properties").map { KoreanBuild.Table(it, 2) }
        val scan = KoreanBuild.Scan(entries, emptyList(), "")
        assertEquals(entries, KoreanBuild.automaticSources(scan))
        assertTrue(KoreanBuild.automaticSources(scan.copy(incomplete = true)).isEmpty())
        assertTrue(KoreanBuild.automaticSources(scan.copy(tables = entries + KoreanBuild.Table("other/en.ini", 3))).isEmpty())
        assertTrue(KoreanBuild.automaticSources(scan.copy(existing = listOf("ko.ini"))).isEmpty())
    }

    @Test fun gameToolsOpenExistingPatchEditorAndReviewFpsBeforeWriting() {
        val root = temp.newFolder("game-tools")
        val language = root.resolve("strings.properties").apply { writeText("menu=Start game\n") }
        val save = root.resolve("slot1.sav").apply { writeText("save data") }
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val gameId = "663001"
        val fpsKey = com.droiddeck.launcher.session.SessionPrefs.fpsLimitKey(
            com.droiddeck.launcher.session.SessionService.MODE_RUN, gameId
        )
        fun fps() = com.droiddeck.launcher.session.SessionPrefs.savedFpsLimit(context, fpsKey)
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Game tools", root, sessionRunning = false, gameId = gameId)
                }
            }
        }
        tap("한패 만들기")
        awaitText("한글 패치 제작")
        awaitText("현재 버전에 맞는 번역 0 / 1 · 현재 1번째")
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText("닫기") and isEnabled()).fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithText("닫기").assertIsEnabled().performClick()
        awaitText("게임 최적화")
        compose.onNodeWithText("한글 패치 제작").assertDoesNotExist()
        assertEquals(0, fps())
        tap("게임 최적화")
        awaitText("FPS 설정")
        tap("30 FPS")
        awaitText("제한 변경 승인")
        assertEquals(0, fps())
        tap("제한 변경 승인")
        compose.waitUntil(10_000) { fps() == 30 }
        tap("게임 최적화")
        tap("이전 제한 검토")
        tap("이전 제한 복원 승인")
        compose.waitUntil(10_000) { fps() == 0 }
        assertEquals("menu=Start game\n", language.readText())
        assertEquals("save data", save.readText())
    }

    @Test fun gameToolsAreSafelyDisabledDuringGameplay() {
        val root = temp.newFolder("running-game-tools")
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Running game", root, sessionRunning = true, gameId = "663002")
                }
            }
        }
        compose.onNodeWithText("한패 만들기").assertIsNotEnabled()
        compose.onNodeWithText("게임 최적화").assertIsNotEnabled()
        awaitText("게임을 종료하면 한패와 최적화를 사용할 수 있어요.")
        compose.onNodeWithText("FPS 설정").assertDoesNotExist()
        compose.onNodeWithText("한글 패치 제작").assertDoesNotExist()
    }

    private fun pickerFor(document: File, beforeResult: () -> Unit = {}) =
        object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I,
                                             options: ActivityOptionsCompat?) {
                    if (input is String) assertEquals(document.name, input)
                    beforeResult()
                    dispatchResult(requestCode, Uri.fromFile(document))
                }
            }
        }

    private fun ferryResource(name: String) =
        requireNotNull(javaClass.getResourceAsStream("/korean/ferry/$name")).use { it.readBytes() }

    private fun ferryTable(column: Int) = buildString {
        append("\uFEFF; Night Ferry\r\n")
        var section = ""
        for (line in ferryResource("lines.tsv").decodeToString().lineSequence().drop(1).filter { it.isNotEmpty() }) {
            val fields = line.split('\t')
            val (group, key) = fields.first().split('.')
            if (section != group) {
                section = group
                append("[$section]\r\n")
            }
            append("$key = ${fields[column]}\r\n")
        }
    }.toByteArray()

    private fun showFerry(document: File, localKorean: ((String) -> String)? = null): File {
        org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("ai_model_ui", 0)
            .edit().putBoolean("automatic", false).commit()
        val root = temp.newFolder("ferry")
        root.resolve("locales/en.ini").apply { parentFile!!.mkdirs(); writeBytes(ferryTable(1)) }
        root.resolve("saves/slot1").apply { parentFile!!.mkdirs(); writeText("Mina\n7\n") }
        root.resolve("controls.cfg").writeText("Tab\r\n")
        val picker = pickerFor(document)
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
                DroidDeckTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        GameAiPanel("Night Ferry", root, sessionRunning = false, localKorean = localKorean)
                    }
                }
            }
        }
        return root
    }

    private fun openFerry(document: File, count: Int): File {
        val root = showFerry(document)
        tap("한패 만들기")
        awaitText("현재 버전에 맞는 번역 0 / 12 · 현재 1번째")
        tap("패치 가져오기")
        awaitText("현재 원문과 일치하는 번역 ${count}개를 가져왔습니다.")
        return root
    }

    private val choice = "Light a lamp (Left Mouse Button)"
    private val recovery = "미번역 항목이 1개 남았습니다. 직접 입력하거나 ‘이 항목 AI 번역’을 누르세요."
    private val menu = "한패 만들기"
    private val batch = "AI 초안 만들기 · 최대 10개"

    private fun assertMissingChoice() {
        awaitText("현재 버전에 맞는 번역 11 / 12 · 현재 7번째")
        awaitText(choice)
        awaitText(recovery)
        compose.onNodeWithText("다음 번역 대상").assertDoesNotExist()
        compose.onNodeWithText("번역 저장").assertIsNotEnabled()
    }

    private fun verifyFiles(root: File, expected: ByteArray = ferryTable(1)) {
        assertArrayEquals(expected, root.resolve("locales/en.ini").readBytes())
        assertArrayEquals("Mina\n7\n".toByteArray(), root.resolve("saves/slot1").readBytes())
        assertArrayEquals("Tab\r\n".toByteArray(), root.resolve("controls.cfg").readBytes())
    }

    private fun interrupted() = KoreanProperties.decode(
        ferryResource("interrupted.ddko").inputStream(), "locales/en.ini"
    )

    private fun projectFile(root: File) = KoreanBuild.projectFile(
        org.robolectric.RuntimeEnvironment.getApplication().filesDir, root, "locales/en.ini"
    )

    @Test fun importingSharedPatchFillsTheGapButKeepsMyCorrection() {
        val root = temp.newFolder("korean-import")
        val path = "locales/en.properties"
        val source = "a=Open door\nb=Next {name}\nc=Find {item}\n"
        val target = root.resolve(path).apply { parentFile!!.mkdirs(); writeText(source) }
        val save = root.resolve("slot.sav").apply { writeText("keep progress") }
        fun row(key: String, value: String) = KoreanProperties.Translation(KoreanProperties.digest(key), value)
        val saved = KoreanProperties.Project(path, mapOf("a" to row("Open door", "문을 연다")))
        val file = KoreanBuild.projectFile(org.robolectric.RuntimeEnvironment.getApplication().filesDir, root, path)
        KoreanProperties.save(file, saved)
        val document = temp.newFile("share.ddko").apply {
            writeBytes(KoreanProperties.encode(KoreanProperties.Project(path, mapOf(
                "a" to row("Open door", "문 열기"),
                "b" to row("Next {name}", "다음 {name}"),
                "c" to row("Find {item}", "찾기"),
            ))))
        }
        val picker = pickerFor(document)
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
                DroidDeckTheme {
                    KoreanPatchDialog(root, path, { error("Import must not run inference") }, close = {})
                }
            }
        }
        tap("패치 가져오기")
        awaitText("현재 원문과 일치하는 번역 1개를 가져왔습니다. · 기존 번역 1개 유지 · 형식 오류 1개 제외")
        val merged = file.inputStream().use { KoreanProperties.decode(it, path) }
        assertEquals(saved.rows + ("b" to row("Next {name}", "다음 {name}")), merged.rows)
        assertEquals(source, target.readText())
        assertEquals("keep progress", save.readText())
    }

    @Test fun importedPartialSurvivesBackTimeoutBatchFailureAndExplicitSingleRetry() {
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        val document = temp.newFile("translation.ddko").apply { writeBytes(ferryResource("interrupted.ddko")) }
        val correction = "목적지: 유리항"
        val translated = "등불 켜기 (Left Mouse Button)"
        val root = showFerry(document) { source ->
            calls.add(source)
            if (calls.size < 3) throw com.droiddeck.launcher.session.AppEventLog.ModelFailure(com.droiddeck.launcher.session.AppEventLog.Hint.ENGINE_DEADLINE)
            translated
        }
        tap("AI 설정")
        tap("기존 한패 검토 · 가져오기")
        awaitText("현재 버전에 맞는 번역 0 / 12 · 현재 1번째")
        tap("패치 가져오기")
        awaitText("현재 원문과 일치하는 번역 11개를 가져왔습니다.")
        assertMissingChoice()
        tap("번역문 누락 확인 · 1개")
        compose.onNode(hasSetTextAction()).performScrollTo().performTextReplacement(correction)
        tap("번역 저장")
        awaitText("번역을 저장했습니다.")
        val raw = interrupted()
        val manual = raw.copy(rows = raw.rows + ("Dock.route" to raw.rows.getValue("Dock.route").copy(value = correction)))
        val saved = projectFile(root)
        assertArrayEquals(KoreanProperties.encode(manual), saved.readBytes())
        compose.runOnIdle {
            val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog
            dialog.onBackPressedDispatcher.onBackPressed()
        }
        tap("AI 설정")
        tap("기존 한패 검토 · 가져오기")
        assertMissingChoice()
        assertTrue(calls.isEmpty())
        tap("이 항목 AI 번역")
        awaitText("번역 실패 [DD-PATCH-TRANSLATE-ENGINE_DEADLINE] · AI 엔진이 180초 안에 이 요청을 끝내지 못했어요.")
        assertMissingChoice()
        assertEquals(listOf(choice), calls)
        assertArrayEquals(KoreanProperties.encode(manual), saved.readBytes())
        verifyFiles(root)
        compose.onNodeWithText("닫기").assertIsEnabled().performClick()
        tap("AI 설정")
        tap("기존 한패 검토 · 가져오기")
        assertMissingChoice()
        assertEquals(listOf(choice), calls)
        tap(batch)
        awaitText("이번 작업 · AI 생성 0개 · 새로 저장 0개 · 실패 1개\n이 파일 · 유효한 저장본 11개 · 검토 필요 1개\n번역 첫 실패 [DD-PATCH-TRANSLATE-ENGINE_DEADLINE] · AI 엔진이 180초 안에 이 요청을 끝내지 못했어요.\n실패한 항목은 다시 시도하거나 직접 편집하세요.")
        assertMissingChoice()
        assertEquals(listOf(choice, choice), calls)
        assertArrayEquals(KoreanProperties.encode(manual), saved.readBytes())
        verifyFiles(root)
        tap("이 항목 AI 번역")
        awaitText("내장 AI 초안 · 번역문을 확인한 뒤 저장하세요.")
        compose.onNodeWithText("번역 저장").assertIsEnabled()
        compose.onNodeWithText(batch).assertIsNotEnabled()
        assertArrayEquals(KoreanProperties.encode(manual), saved.readBytes())
        verifyFiles(root)
        tap("번역 저장")
        awaitText("현재 버전에 맞는 번역 12 / 12 · 현재 7번째")
        compose.onNodeWithText(recovery).assertDoesNotExist()
        val expected = manual.copy(rows = manual.rows + ("Deck.choice" to
            KoreanProperties.Translation(KoreanProperties.digest(choice), translated)))
        assertArrayEquals(KoreanProperties.encode(expected), saved.readBytes())
        compose.onNodeWithText("닫기").assertIsEnabled().performClick()
        tap("AI 설정")
        tap("기존 한패 검토 · 가져오기")
        awaitText("현재 버전에 맞는 번역 12 / 12 · 현재 1번째")
        compose.onNodeWithText(batch).assertIsNotEnabled()
        tap("패치 내보내기")
        awaitText("패치를 내보냈습니다.")
        assertArrayEquals(KoreanProperties.encode(expected), document.readBytes())
        tap("설치 미리보기")
        awaitText("+ $correction")
        tap("다음 변경")
        awaitText("+ $translated")
        verifyFiles(root)
        tap("백업 후 설치")
        awaitText("패치를 적용했습니다. 게임에서 표시를 확인하세요.")
        verifyFiles(root, LanguageTable.render(ferryTable(1).decodeToString(), expected).toByteArray())
        tap("패치 제거 · 원본 복원")
        awaitText("원본으로 복원했습니다.")
        verifyFiles(root)
        assertEquals(List(3) { choice }, calls)
    }

    @Test fun translationToolCardDistinguishesUnreadableReceiptFromInterruptedInstall() {
        val root = temp.newFolder("translation-install-record").canonicalFile
        val files = org.robolectric.RuntimeEnvironment.getApplication().filesDir
        val record = File(files,"xunity-564-" + UnityRelease.sha(root.canonicalPath.toByteArray()))
        val pending = File(record.path + ".pending")
        record.writeText("en0L")
        pending.writeText("ja1L")
        try {
            compose.setContent {
                DroidDeckTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        HanpaToolCard(root,"Fixture",UnityToolGuide(UnityToolGuide.Runtime.MONO,false),
                            loaderScope = "fixture")
                    }
                }
            }
            awaitText("설치 기록을 확인할 수 없어 설치와 실행 설정 변경을 보류했어요.")
            compose.onNodeWithText("이 게임에 번역 도구 설치").assertDoesNotExist()
            compose.onNodeWithText("설치 파일 제거 검토").assertDoesNotExist()
            compose.onNodeWithText("이 게임의 Proton 로더 활성화").assertDoesNotExist()
            assertEquals("en0L",record.readText())
            assertEquals("ja1L",pending.readText())
            assertTrue(record.delete())
            tap("설치 상태 다시 확인")
            awaitText("중단된 설치 복구 검토")
            compose.onNodeWithText("번역 도구 실행 기록 확인").assertDoesNotExist()
            compose.onNodeWithText("이 게임의 Proton 로더 활성화").assertDoesNotExist()
            compose.onNodeWithText("온라인 번역 설정 다시 확인").assertDoesNotExist()
            assertEquals("ja1L",pending.readText())
        } finally {
            record.delete()
            pending.delete()
        }
    }

    @Test fun reviewBatchShowsMeasuredNativeProgressWithoutLeakingOrChangingGameText() {
        val root = temp.newFolder("review-native-progress")
        val path = "dialogue.properties"
        val original = "a=Find {name}\nb=Wait %d"
        val source = root.resolve(path).apply { writeText(original) }
        val first = java.util.concurrent.CountDownLatch(1)
        val second = java.util.concurrent.CountDownLatch(1)
        val releaseFirst = java.util.concurrent.CountDownLatch(1)
        val releaseSecond = java.util.concurrent.CountDownLatch(1)
        var stale: ((WorkStage, Long?) -> Unit)? = null
        compose.setContent {
            DroidDeckTheme {
                KoreanPatchDialog(root,path,{ error("Unobserved translation should not run") },
                    observedLocal = { line, report ->
                        if (line == "Find {name}") {
                            stale = report
                            report(WorkStage.PROMPT,30)
                            report(WorkStage.GENERATE,8)
                            report(WorkStage.GENERATE,7)
                            first.countDown()
                            check(releaseFirst.await(15,java.util.concurrent.TimeUnit.SECONDS))
                            "{name} 찾기"
                        } else {
                            report(WorkStage.PROMPT,20)
                            stale?.invoke(WorkStage.GENERATE,99)
                            report(WorkStage.GENERATE,3)
                            report(WorkStage.GENERATE,999)
                            second.countDown()
                            check(releaseSecond.await(15,java.util.concurrent.TimeUnit.SECONDS))
                            "%d 대기"
                        }
                    },close = {})
            }
        }
        tap(batch)
        try {
            // Source revalidation completes on IO before the first row starts.
            // Drive Compose's main-thread continuation as we do for row two.
            compose.waitUntil(10_000) {
                val visible = compose.onAllNodesWithText("출력 생성 8토큰",substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
                first.count == 0L && visible
            }
            compose.onNodeWithTag("work_log").assertTextContains("출력 생성 8토큰",substring = true)
            releaseFirst.countDown()
            // The row is persisted on IO and then the main dialog coroutine starts
            // row two. Query Compose semantics (rather than only waiting on a
            // background latch) so Robolectric also drains that main-thread continuation.
            compose.waitUntil(10_000) {
                val visible = compose.onAllNodesWithText("출력 생성 3토큰",substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
                second.count == 0L && visible
            }
            compose.onNodeWithTag("work_log").assertTextContains("출력 생성 3토큰",substring = true)
        } finally {
            releaseFirst.countDown()
            releaseSecond.countDown()
        }
        awaitText("이번 작업 · AI 생성 2개 · 새로 저장 2개 · 실패 0개\n이 파일 · 유효한 저장본 2개 · 검토 필요 0개\n설치 전에 번역 품질을 확인하세요.")
        tap("작업 기록 보기")
        compose.onNodeWithTag("work_log").assertTextContains("출력 생성 8토큰",substring = true)
            .assertTextContains("출력 생성 3토큰",substring = true)
        compose.onAllNodesWithText("출력 생성 99토큰",substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("출력 생성 999토큰",substring = true).assertCountEquals(0)
        compose.onNodeWithTag("work_log").assert(hasText("Find {name}",substring = true).not())
        assertEquals(original, source.readText())
    }

    @Test fun reviewBatchStopsOnChangedSourceAndPreservesEarlierRows() {
        val root = temp.newFolder("review-batch-source-change")
        val path = "dialogue.properties"
        val source = root.resolve(path).apply { writeText("a=Find {name}\nb=Wait %d\nc=Return to camp") }
        val changed = "a=Find {name}\nb=Open %d\nc=Return to camp"
        val file = KoreanBuild.projectFile(org.robolectric.RuntimeEnvironment.getApplication().filesDir,root,path)
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                KoreanPatchDialog(root,path,{ line ->
                    calls.add(line)
                    when (line) {
                        "Find {name}" -> "{name} 찾기"
                        "Wait %d" -> {
                            source.writeText(changed)
                            "%d 대기"
                        }
                        else -> error("Batch should stop before later rows")
                    }
                }, close = {})
            }
        }
        tap(batch)
        awaitText("게임 언어 파일이 바뀌었습니다. 원문을 확인한 뒤 다시 미리보세요.")
        awaitText("현재 버전에 맞는 번역 1 / 3 · 현재 1번째")
        assertEquals(listOf("Find {name}","Wait %d"),calls)
        val saved = file.inputStream().use { KoreanProperties.decode(it,path) }
        assertEquals(setOf("a"),saved.rows.keys)
        assertEquals("{name} 찾기",saved.rows.getValue("a").value)
        assertEquals(changed,source.readText())
        compose.onNodeWithText(batch).assertIsEnabled()
    }

    @Test fun reviewSaveRejectsSourceChangedAfterDraftWasProduced() {
        val root = temp.newFolder("review-save-source-change")
        val path = "dialogue.properties"
        val source = root.resolve(path).apply { writeText("a=Find {name}") }
        val file = KoreanBuild.projectFile(org.robolectric.RuntimeEnvironment.getApplication().filesDir,root,path)
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                KoreanPatchDialog(root,path,{ line ->
                    calls.add(line)
                    "{name} 찾기"
                }, close = {})
            }
        }
        tap("이 항목 AI 번역")
        awaitText("내장 AI 초안 · 번역문을 확인한 뒤 저장하세요.")
        source.writeText("a=Open {name}")
        tap("번역 저장")
        awaitText("게임 언어 파일이 바뀌었습니다. 원문을 확인한 뒤 다시 미리보세요.")
        awaitText("Open {name}")
        assertEquals(listOf("Find {name}"),calls)
        assertFalse(file.exists())
        assertEquals("a=Open {name}",source.readText())
        compose.onNodeWithText("번역 저장").assertIsNotEnabled()
    }

    @Test fun reviewExportRejectsSourceChangedWhilePickerIsOpenThenExportsOnlyCurrentRows() {
        val root = temp.newFolder("review-export-source-change")
        val path = "dialogue.properties"
        val original = "a=Find {name}\nb=Wait %d"
        val changed = "a=Find {name}\nb=Open %d"
        val source = root.resolve(path).apply { writeText(original) }
        val file = KoreanBuild.projectFile(org.robolectric.RuntimeEnvironment.getApplication().filesDir,root,path)
        val originalProject = KoreanProperties.Project(path,mapOf(
            "a" to KoreanProperties.Translation(KoreanProperties.digest("Find {name}"),"{name} 찾기"),
            "b" to KoreanProperties.Translation(KoreanProperties.digest("Wait %d"),"%d 대기")
        ))
        file.parentFile!!.mkdirs()
        val saved = KoreanProperties.encode(originalProject)
        file.writeBytes(saved)
        val document = temp.newFile("translation.ddko")
        val sentinel = byteArrayOf(4,1,6,1)
        document.writeBytes(sentinel)
        val picker = pickerFor(document) {
            // Simulate a game update arriving after the user opened the document picker.
            source.writeText(changed)
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
                DroidDeckTheme {
                    KoreanPatchDialog(root,path,{ error("Export must not invoke AI") },close = {})
                }
            }
        }
        awaitText("현재 버전에 맞는 번역 2 / 2 · 현재 1번째")
        tap("패치 내보내기")
        awaitText("게임 언어 파일이 바뀌었습니다. 원문을 확인한 뒤 다시 미리보세요.")
        assertArrayEquals(sentinel,document.readBytes())
        assertArrayEquals(saved,file.readBytes())
        assertEquals(changed,source.readText())
        compose.onNodeWithText("패치를 내보냈습니다.").assertDoesNotExist()
        tap("패치 내보내기")
        awaitText("패치를 내보냈습니다.")
        val exported = document.inputStream().use { KoreanProperties.decode(it,path) }
        assertEquals(originalProject.rows.filterKeys { it == "a" },exported.rows)
        assertArrayEquals(saved,file.readBytes())
        assertEquals(changed,source.readText())
    }

    @Test fun reviewExportAndImportRejectNewerSavedCorrectionsFromAnotherScreen() {
        val root = temp.newFolder("review-project-picker")
        val path = "dialogue.properties"
        val original = "a=Find {name}\nb=Wait %d"
        val source = root.resolve(path).apply { writeText(original) }
        val file = KoreanBuild.projectFile(org.robolectric.RuntimeEnvironment.getApplication().filesDir,root,path)
        val first = KoreanProperties.Project(path,mapOf("a" to
            KoreanProperties.Translation(KoreanProperties.digest("Find {name}"),"{name} 찾기")))
        file.parentFile!!.mkdirs()
        KoreanProperties.save(file,first)
        val newer = first.copy(rows = first.rows + ("a" to first.rows.getValue("a").copy(value = "{name} 발견")))
        val document = temp.newFile("translation.ddko")
        val sentinel = byteArrayOf(4,1,6,1)
        document.writeBytes(sentinel)
        var selection = 0
        val picker = pickerFor(document) {
            if (selection++ == 0) KoreanProperties.save(file,newer)
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
                DroidDeckTheme {
                    KoreanPatchDialog(root,path,{ error("Picker must not invoke AI") },close = {})
                }
            }
        }
        awaitText("현재 버전에 맞는 번역 1 / 2 · 현재 2번째")
        tap("패치 내보내기")
        awaitText("다른 화면에서 초안이 변경됐어요. 최신 초안을 확인하고 다시 시도하세요.")
        assertArrayEquals(sentinel,document.readBytes())
        assertEquals(newer,file.inputStream().use { KoreanProperties.decode(it,path) })
        tap("패치 내보내기")
        awaitText("패치를 내보냈습니다.")
        assertEquals(newer,document.inputStream().use { KoreanProperties.decode(it,path) })
        val incoming = first.copy(rows = first.rows + ("b" to
            KoreanProperties.Translation(KoreanProperties.digest("Wait %d"),"%d 대기")))
        document.writeBytes(KoreanProperties.encode(incoming))
        val latest = newer.copy(rows = newer.rows + ("a" to newer.rows.getValue("a").copy(value = "{name} 발견하기")))
        KoreanProperties.save(file,latest)
        tap("패치 가져오기")
        awaitText("다른 화면에서 초안이 변경됐어요. 최신 초안을 확인하고 다시 시도하세요.")
        assertEquals(latest,file.inputStream().use { KoreanProperties.decode(it,path) })
        tap("패치 가져오기")
        awaitText("현재 버전에 맞는 번역 2 / 2 · 현재 2번째")
        val result = file.inputStream().use { KoreanProperties.decode(it,path) }
        assertEquals(latest.rows.getValue("a"),result.rows.getValue("a"))
        assertEquals(incoming.rows.getValue("b"),result.rows.getValue("b"))
        assertEquals(original,source.readText())
    }

    @Test fun reviewBatchForegroundSurvivesClosingAndReopensFromGamePanel() {
        val root = temp.newFolder("review-batch-detach")
        val path = "dialogue.properties"
        val original = "a=Find {name}\nb=Wait %d"
        val source = root.resolve(path).apply { writeText(original) }
        val visible = mutableStateOf(true)
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        val local: (String) -> String = { line ->
            calls.add(line)
            if (line == "Find {name}") {
                entered.countDown()
                check(release.await(15,java.util.concurrent.TimeUnit.SECONDS))
                "{name} 찾기"
            } else "%d 대기"
        }
        compose.setContent {
            DroidDeckTheme {
                if (visible.value) KoreanPatchDialog(root,path,local,close = { visible.value = false })
                else Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Detached review",root,false,localKorean = local)
                }
            }
        }
        val key = ReviewBatchTarget(root,path)
        tap(batch)
        try {
            compose.waitUntil(10_000) { entered.count == 0L }
            val id = requireNotNull(ReviewBatchJobs.jobs.states.value[key]?.id)
            compose.onNodeWithText("닫기").assertIsEnabled().performClick()
            awaitText("한패 초안 작업 다시 열기")
            assertEquals(id,ReviewBatchJobs.jobs.states.value[key]?.id)
            assertEquals(original,source.readText())
        } finally { release.countDown() }
        compose.waitUntil(10_000) {
            ReviewBatchJobs.jobs.states.value[key]?.let { it.id == null && it.result != null } == true
        }
        assertEquals(WorkStage.DONE,ReviewBatchJobs.jobs.states.value[key]?.log?.entries?.last()?.stage)
        tap("한패 초안 작업 다시 열기")
        awaitText("현재 버전에 맞는 번역 2 / 2 · 현재 1번째")
        awaitText("이번 작업 · AI 생성 2개 · 새로 저장 2개 · 실패 0개\n이 파일 · 유효한 저장본 2개 · 검토 필요 0개\n설치 전에 번역 품질을 확인하세요.")
        assertEquals(listOf("Find {name}","Wait %d"),calls)
        assertEquals(original,source.readText())
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val saved = ReviewBatchRunner.readProject(KoreanBuild.projectFile(app.filesDir,root,path),path)
        assertEquals(setOf("a","b"),saved.rows.keys)
        compose.onNodeWithText("백업 후 설치").assertDoesNotExist()
    }

    @Test fun reviewBatchCooperativeStopSavesCurrentRowAndReportsCancelled() {
        val root = temp.newFolder("review-batch-cooperative-stop")
        val path = "dialogue.properties"
        val original = "a=Find {name}\nb=Wait %d"
        val source = root.resolve(path).apply { writeText(original) }
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                KoreanPatchDialog(root,path,{ line ->
                    calls.add(line)
                    if (line == "Find {name}") {
                        entered.countDown()
                        check(release.await(15,java.util.concurrent.TimeUnit.SECONDS))
                        "{name} 찾기"
                    } else "%d 대기"
                },close = {})
            }
        }
        val key = ReviewBatchTarget(root,path)
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val file = KoreanBuild.projectFile(app.filesDir,root,path)
        tap(batch)
        try {
            compose.waitUntil(10_000) { entered.count == 0L }
            tap("현재 항목 저장 후 중단")
        } finally { release.countDown() }
        awaitText("이번 작업 · AI 생성 1개 · 새로 저장 1개 · 실패 0개\n이 파일 · 유효한 저장본 1개 · 검토 필요 1개\n중단했어요. 다음 작업에서 저장되지 않은 항목을 이어갈 수 있어요.")
        assertEquals(WorkStage.CANCELLED,ReviewBatchJobs.jobs.states.value[key]?.log?.entries?.last()?.stage)
        val saved = ReviewBatchRunner.readProject(file,path)
        assertEquals(setOf("a"),saved.rows.keys)
        assertEquals(listOf("Find {name}"),calls)
        tap(batch)
        awaitText("현재 버전에 맞는 번역 2 / 2 · 현재 2번째")
        assertEquals(WorkStage.DONE,ReviewBatchJobs.jobs.states.value[key]?.log?.entries?.last()?.stage)
        val done = ReviewBatchRunner.readProject(file,path)
        assertEquals(saved.rows.getValue("a"),done.rows.getValue("a"))
        assertEquals(setOf("a","b"),done.rows.keys)
        assertEquals(listOf("Find {name}","Wait %d"),calls)
        assertEquals(original,source.readText())
    }

    @Test fun reviewBatchNotificationCancellationKeepsCompletedRowsAndBlocksLateResult() {
        val root = temp.newFolder("review-batch-notification-cancel")
        val path = "dialogue.properties"
        val original = "a=Find {name}\nb=Wait %d"
        val source = root.resolve(path).apply { writeText(original) }
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                KoreanPatchDialog(root,path,{ line ->
                    calls.add(line)
                    if (line == "Find {name}") "{name} 찾기" else {
                        if (calls.size == 2) {
                            entered.countDown()
                            check(release.await(15,java.util.concurrent.TimeUnit.SECONDS))
                        }
                        "%d 대기"
                    }
                },close = {})
            }
        }
        val key = ReviewBatchTarget(root,path)
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val file = KoreanBuild.projectFile(app.filesDir,root,path)
        tap(batch)
        try {
            compose.waitUntil(10_000) { entered.count == 0L }
            assertEquals(setOf("a"),ReviewBatchRunner.readProject(file,path).rows.keys)
            val id = requireNotNull(ReviewBatchJobs.jobs.states.value[key]?.id)
            compose.runOnIdle { CancelGraphicsReceiver().onReceive(app,android.content.Intent().setAction(id)) }
        } finally { release.countDown() }
        awaitText(ReviewBatchJobs.CANCELLED)
        awaitText("현재 버전에 맞는 번역 1 / 2 · 현재 2번째")
        assertEquals(WorkStage.CANCELLED,ReviewBatchJobs.jobs.states.value[key]?.log?.entries?.last()?.stage)
        val saved = ReviewBatchRunner.readProject(file,path)
        assertEquals(setOf("a"),saved.rows.keys)
        assertEquals(original,source.readText())
        tap(batch)
        awaitText("현재 버전에 맞는 번역 2 / 2 · 현재 2번째")
        assertEquals(listOf("Find {name}","Wait %d","Wait %d"),calls)
        val done = ReviewBatchRunner.readProject(file,path)
        assertEquals(saved.rows.getValue("a"),done.rows.getValue("a"))
        assertEquals(setOf("a","b"),done.rows.keys)
        assertEquals(original,source.readText())
    }

    @Test fun reviewBatchRunnerKeepsNewerCorrectionAndPriorCheckpointWithoutDialog() {
        val root = temp.newFolder("review-runner-conflict")
        val path = "dialogue.properties"
        val original = "a=Find {name}\nb=Wait %d\nc=Return to camp"
        val source = root.resolve(path).apply { writeText(original) }
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val file = KoreanBuild.projectFile(app.filesDir,root,path)
        val calls = mutableListOf<String>()
        val progress = mutableListOf<String>()
        val initial = KoreanProperties.Project(path,emptyMap())
        val result = ReviewBatchRunner.run(app,root,path,original,initial,0,AiGameGate.epoch(),true,
            checkActive = {},stopAfterRow = { false },progress = { progress.add(it) }) { line ->
            calls.add(line)
            when (line) {
                "Find {name}" -> "{name} 찾기"
                "Wait %d" -> {
                    val checkpoint = ReviewBatchRunner.readProject(file,path)
                    assertEquals(setOf("a"),checkpoint.rows.keys)
                    KoreanProperties.saveCurrent(file,checkpoint,checkpoint.copy(rows = checkpoint.rows +
                        ("a" to checkpoint.rows.getValue("a").copy(value = "{name} 발견"))))
                    "%d 대기"
                }
                else -> error("Must not translate after a concurrent correction")
            }
        }
        assertEquals(ReviewBatchRunner.PROJECT_CHANGED,result.message)
        assertEquals(WorkStage.FAILED,result.outcome)
        assertTrue(result.refreshFromStart)
        assertEquals(listOf("Find {name}","Wait %d"),calls)
        assertEquals(2,progress.size)
        val saved = ReviewBatchRunner.readProject(file,path)
        assertEquals(setOf("a"),saved.rows.keys)
        assertEquals("{name} 발견",saved.rows.getValue("a").value)
        assertEquals(original,source.readText())
        val retried = ReviewBatchRunner.run(app,root,path,original,saved,result.next,AiGameGate.epoch(),true,
            checkActive = {},stopAfterRow = { false },progress = {}) { line ->
            calls.add(line)
            if (line == "Wait %d") "%d 대기" else "야영지로 돌아가기"
        }
        assertTrue(retried.message.contains("새로 저장 2개"))
        assertEquals(listOf("Find {name}","Wait %d","Wait %d","Return to camp"),calls)
        val done = ReviewBatchRunner.readProject(file,path)
        assertEquals(saved.rows.getValue("a"),done.rows.getValue("a"))
        assertEquals(setOf("a","b","c"),done.rows.keys)
        assertEquals(original,source.readText())
    }

    @Test fun reviewBatchReusesValidatedLearnedTermsAndRejectsDroppedNames() {
        val root = temp.newFolder("review-runner-terms")
        val path = "dialogue.properties"
        val original = "items.crown=Silver Crown\nquest.find=Find the Silver Crown.\n" +
            "dialogue.glow=The Silver Crown gleams.\ndialogue.loss=The Silver Crown vanished."
        val source = root.resolve(path).apply { writeText(original) }
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val file = KoreanBuild.projectFile(app.filesDir,root,path)
        val calls = mutableListOf<String>()
        val initial = KoreanProperties.Project(path,emptyMap())
        val result = ReviewBatchRunner.run(app,root,path,original,initial,0,AiGameGate.epoch(),true,
            checkActive = {},stopAfterRow = { false },progress = {}) { line ->
            calls += line
            when(line) {
                "Silver Crown" -> "은빛 왕관"
                "The 은빛 왕관 gleams." -> "은빛 왕관이 빛난다."
                "The 은빛 왕관 vanished." -> "보물이 사라졌다."
                else -> error("unexpected input")
            }
        }
        val rows = ReviewBatchRunner.readProject(file,path).rows
        assertEquals(setOf("items.crown","quest.find","dialogue.glow"),rows.keys)
        assertEquals("은빛 왕관을 찾으세요.",rows.getValue("quest.find").value)
        assertEquals("은빛 왕관이 빛난다.",rows.getValue("dialogue.glow").value)
        assertEquals(listOf("Silver Crown","The 은빛 왕관 gleams.","The 은빛 왕관 vanished."),calls)
        assertEquals(WorkStage.FAILED,result.outcome)
        assertEquals(original,source.readText())
        val project = ReviewBatchRunner.readProject(file,path)
        val retry = ReviewBatchRunner.run(app,root,path,original,project,0,AiGameGate.epoch(),true,
            checkActive = {},stopAfterRow = { false },progress = {}) { line ->
            assertEquals("The 은빛 왕관 vanished.",line)
            "은빛 왕관이 사라졌다."
        }
        assertEquals(WorkStage.DONE,retry.outcome)
        assertEquals("은빛 왕관이 사라졌다.",ReviewBatchRunner.readProject(file,path).rows.getValue("dialogue.loss").value)
        assertEquals(original,source.readText())
    }

    @Test fun reviewInstallRequiresFreshPreviewWhenSavedProjectChanges() {
        val root = temp.newFolder("review-project-preview")
        val path = "dialogue.properties"
        val original = "a=Find {name}"
        val source = root.resolve(path).apply { writeText(original) }
        val file = KoreanBuild.projectFile(org.robolectric.RuntimeEnvironment.getApplication().filesDir,root,path)
        file.parentFile!!.mkdirs()
        val first = KoreanProperties.Project(path,mapOf("a" to
            KoreanProperties.Translation(KoreanProperties.digest("Find {name}"),"{name} 찾기")))
        KoreanProperties.save(file,first)
        compose.setContent {
            DroidDeckTheme {
                KoreanPatchDialog(root,path,{ error("Preview must not invoke AI") },close = {})
            }
        }
        awaitText("현재 버전에 맞는 번역 1 / 1 · 현재 1번째")
        tap("설치 미리보기")
        awaitText("+ {name} 찾기")
        val newer = first.copy(rows = first.rows + ("a" to first.rows.getValue("a").copy(value = "{name} 발견")))
        KoreanProperties.save(file,newer)
        tap("백업 후 설치")
        awaitText("다른 화면에서 초안이 변경됐어요. 최신 초안을 확인하고 다시 시도하세요.")
        assertEquals(original,source.readText())
        assertEquals(newer,file.inputStream().use { KoreanProperties.decode(it,path) })
        compose.onNodeWithText("백업 후 설치").assertDoesNotExist()
        tap("설치 미리보기")
        awaitText("+ {name} 발견")
        tap("백업 후 설치")
        awaitText("패치를 적용했습니다. 게임에서 표시를 확인하세요.")
        assertEquals("a={name} 발견",source.readText())
        tap("패치 제거 · 원본 복원")
        awaitText("원본으로 복원했습니다.")
        assertEquals(original,source.readText())
    }

    @Test fun singleReviewMemoryFailureKeepsSavedProjectAndAllowsExplicitRetry() {
        val root = temp.newFolder("review-single-pressure")
        val path = "dialogue.properties"
        val original = "a=Find {name}\nb=Wait %d"
        val source = root.resolve(path).apply { writeText(original) }
        val file = KoreanBuild.projectFile(org.robolectric.RuntimeEnvironment.getApplication().filesDir,root,path)
        val partial = KoreanProperties.Project(path, mapOf("a" to
            KoreanProperties.Translation(KoreanProperties.digest("Find {name}"),"{name} 찾기")))
        file.parentFile!!.mkdirs()
        file.writeBytes(KoreanProperties.encode(partial))
        val originalProject = file.readBytes()
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        val hint = com.droiddeck.launcher.session.AppEventLog.Hint.MEMORY
        compose.setContent {
            DroidDeckTheme {
                KoreanPatchDialog(root,path,{ line ->
                    calls.add(line)
                    if (calls.size == 1) throw OutOfMemoryError("fixture allocation failure")
                    "%d 대기"
                }, close = {})
            }
        }
        awaitText("현재 버전에 맞는 번역 1 / 2 · 현재 2번째")
        tap("이 항목 AI 번역")
        awaitText("번역 실패 [DD-PATCH-TRANSLATE-MEMORY] · ${hint.title}")
        assertEquals(listOf("Wait %d"),calls)
        assertArrayEquals(originalProject,file.readBytes())
        assertArrayEquals(original.toByteArray(),source.readBytes())
        tap("이 항목 AI 번역")
        awaitText("내장 AI 초안 · 번역문을 확인한 뒤 저장하세요.")
        assertArrayEquals(originalProject,file.readBytes())
        tap("번역 저장")
        awaitText("현재 버전에 맞는 번역 2 / 2 · 현재 2번째")
        assertEquals(listOf("Wait %d","Wait %d"),calls)
        val done = file.inputStream().use { KoreanProperties.decode(it,path) }
        assertEquals(partial.rows.getValue("a"),done.rows.getValue("a"))
        assertEquals("%d 대기",done.rows.getValue("b").value)
        assertArrayEquals(original.toByteArray(),source.readBytes())
    }

    @Test fun singleReviewRejectsChangedSourceBeforeAndDuringInference() {
        val root = temp.newFolder("review-single-stale")
        val path = "dialogue.properties"
        val source = root.resolve(path).apply { writeText("a=Find {name}") }
        val file = KoreanBuild.projectFile(org.robolectric.RuntimeEnvironment.getApplication().filesDir,root,path)
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                KoreanPatchDialog(root,path,{ line ->
                    calls.add(line)
                    source.writeText("a=Return {name}")
                    "{name} 열기"
                }, close = {})
            }
        }
        awaitText("Find {name}")
        source.writeText("a=Open {name}")
        tap("이 항목 AI 번역")
        awaitText("게임 언어 파일이 바뀌었습니다. 원문을 확인한 뒤 다시 미리보세요.")
        awaitText("Open {name}")
        assertTrue(calls.isEmpty())
        assertFalse(file.exists())
        tap("이 항목 AI 번역")
        awaitText("Return {name}")
        awaitText("게임 언어 파일이 바뀌었습니다. 원문을 확인한 뒤 다시 미리보세요.")
        assertEquals(listOf("Open {name}"),calls)
        compose.onNodeWithText("번역 저장").assertIsNotEnabled()
        assertFalse(file.exists())
        assertEquals("a=Return {name}",source.readText())
    }

    @Test fun singleReviewUsesCurrentTermsAndRejectsConcurrentCorrection() {
        val root = temp.newFolder("review-single-terms")
        val path = "dialogue.properties"
        val original = "items.crown=Silver Crown\ndialogue.glow=The Silver Crown gleams."
        val source = root.resolve(path).apply { writeText(original) }
        val file = KoreanBuild.projectFile(org.robolectric.RuntimeEnvironment.getApplication().filesDir,root,path)
        fun withTerm(term: String) = KoreanProperties.Project(path,mapOf("items.crown" to
            KoreanProperties.Translation(KoreanProperties.digest("Silver Crown"),term)))
        val first = withTerm("은빛 왕관")
        val newer = withTerm("은색 왕관")
        val latest = withTerm("백은 왕관")
        file.parentFile!!.mkdirs()
        KoreanProperties.save(file,first)
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        compose.setContent {
            DroidDeckTheme {
                KoreanPatchDialog(root,path,{ line ->
                    calls.add(line)
                    when (calls.size) {
                        1 -> {
                            entered.countDown()
                            check(release.await(15,java.util.concurrent.TimeUnit.SECONDS))
                            "은색 왕관이 빛난다."
                        }
                        2 -> "보물이 빛난다."
                        else -> "백은 왕관이 빛난다."
                    }
                },close = {})
            }
        }
        // A conflict refresh can move the scrolling dialog while a pointer click is
        // delivered. Exercise the enabled control's semantics after the refresh,
        // as other Compose tests do, and independently assert every business result.
        fun retryReview() {
            compose.waitForIdle()
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText("이 항목 AI 번역") and isEnabled()).fetchSemanticsNodes().size == 1
            }
            val button = compose.onNodeWithText("이 항목 AI 번역")
            button.performScrollTo()
            button.assertIsDisplayed().assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        }
        awaitText("현재 버전에 맞는 번역 1 / 2 · 현재 2번째")
        KoreanProperties.save(file,newer)
        tap("이 항목 AI 번역")
        awaitText(ReviewBatchRunner.PROJECT_CHANGED)
        assertTrue(calls.isEmpty())
        awaitText("The Silver Crown gleams.")
        assertEquals(newer,ReviewBatchRunner.readProject(file,path))
        retryReview()
        try {
            compose.waitUntil(10_000) { entered.count == 0L }
            assertEquals(listOf("The 은색 왕관 gleams."),calls.toList())
            KoreanProperties.save(file,latest)
        } catch (e: Throwable) {
            println("Review fixture calls: " + calls.toList() + "; project: " + ReviewBatchRunner.readProject(file,path))
            runCatching { println(compose.onRoot().printToString()) }
            throw e
        } finally { release.countDown() }
        awaitText(ReviewBatchRunner.PROJECT_CHANGED)
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText("이 항목 AI 번역") and isEnabled()).fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithText("번역 저장").assertIsNotEnabled()
        assertEquals(latest,ReviewBatchRunner.readProject(file,path))
        retryReview()
        awaitText("번역 실패 [DD-PATCH-TRANSLATE-NO_DRAFT] · 사용할 수 있는 번역을 얻지 못했어요.")
        assertEquals(latest,ReviewBatchRunner.readProject(file,path))
        retryReview()
        awaitText("내장 AI 초안 · 번역문을 확인한 뒤 저장하세요.")
        assertEquals(latest,ReviewBatchRunner.readProject(file,path))
        tap("번역 저장")
        awaitText("현재 버전에 맞는 번역 2 / 2 · 현재 2번째")
        assertEquals(listOf("The 은색 왕관 gleams.","The 백은 왕관 gleams.","The 백은 왕관 gleams."),calls)
        val saved = ReviewBatchRunner.readProject(file,path)
        assertEquals(latest.rows.getValue("items.crown"),saved.rows.getValue("items.crown"))
        assertEquals("백은 왕관이 빛난다.",saved.rows.getValue("dialogue.glow").value)
        assertEquals(original,source.readText())
    }

    @Test fun reviewBatchStopsAfterWorkerMemoryExitAndRetriesOnlyUnsavedRows() {
        val root = temp.newFolder("review-worker-pressure")
        val path = "dialogue.properties"
        val original = "a=Find {name}\nb=Wait %d\nc=Return to camp"
        val source = root.resolve(path).apply { writeText(original) }
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        val hint = com.droiddeck.launcher.session.AppEventLog.Hint.WORKER_LOW_MEMORY
        compose.setContent {
            DroidDeckTheme {
                KoreanPatchDialog(root, path, { line ->
                    calls.add(line)
                    when (line) {
                        "Find {name}" -> "{name} 찾기"
                        "Wait %d" -> if (calls.size == 2)
                            throw com.droiddeck.launcher.session.AppEventLog.ModelFailure(hint)
                        else "%d 대기"
                        "Return to camp" -> "야영지로 돌아가기"
                        else -> error("Unexpected source")
                    }
                }, close = {})
            }
        }
        tap(batch)
        awaitText("이번 작업 · AI 생성 1개 · 새로 저장 1개 · 실패 1개\n이 파일 · 유효한 저장본 1개 · 검토 필요 2개\n번역 첫 실패 [DD-PATCH-TRANSLATE-WORKER_LOW_MEMORY] · ${hint.title}\nAI 작업 중단 [DD-PATCH-TRANSLATE-WORKER_LOW_MEMORY] · 저장된 초안은 유지돼요. 이후 남은 항목을 이어갈 수 있어요.")
        assertEquals(listOf("Find {name}", "Wait %d"), calls)
        val file = KoreanBuild.projectFile(org.robolectric.RuntimeEnvironment.getApplication().filesDir, root, path)
        val partial = file.inputStream().use { KoreanProperties.decode(it, path) }
        assertEquals(setOf("a"), partial.rows.keys)
        assertArrayEquals(original.toByteArray(), source.readBytes())
        tap(batch)
        awaitText("이번 작업 · AI 생성 2개 · 새로 저장 2개 · 실패 0개\n이 파일 · 유효한 저장본 3개 · 검토 필요 0개\n설치 전에 번역 품질을 확인하세요.")
        assertEquals(listOf("Find {name}", "Wait %d", "Wait %d", "Return to camp"), calls)
        val done = file.inputStream().use { KoreanProperties.decode(it, path) }
        assertEquals(partial.rows.getValue("a"), done.rows.getValue("a"))
        assertEquals(setOf("a", "b", "c"), done.rows.keys)
        assertArrayEquals(original.toByteArray(), source.readBytes())
    }

    @Test fun resumedBatchLeavesExistingKoreanAndNumbersForManualReview() {
        val root = temp.newFolder("mixed-dialogue")
        val path = "dialogue.properties"
        val original = "ko=기존 대사 {name}\nnum=123\na=Find {name}\nb=Wait %d"
        val source = root.resolve(path).apply { writeText(original) }
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                KoreanPatchDialog(root, path, { line ->
                    calls.add(line)
                    if (line == "Find {name}") "{name} 찾기" else if (calls.size == 2) "기다리기" else "%d 대기"
                }, close = {})
            }
        }
        tap(batch)
        awaitText("이번 작업 · AI 생성 1개 · 새로 저장 1개 · 실패 1개\n이 파일 · 유효한 저장본 1개 · 검토 필요 3개\n번역 첫 실패 [DD-PATCH-TRANSLATE-NO_DRAFT] · 사용할 수 있는 번역을 얻지 못했어요.\n실패한 항목은 다시 시도하거나 직접 편집하세요.")
        tap(batch)
        awaitText("남은 항목은 한국어가 포함됐거나 글자가 없어 자동 번역에서 제외했어요. 직접 검토할 수 있어요.")
        compose.onNodeWithText(batch).assertIsNotEnabled()
        assertEquals(listOf("Find {name}", "Wait %d", "Wait %d"), calls)
        val dir = org.robolectric.RuntimeEnvironment.getApplication().filesDir
        val saved = KoreanBuild.projectFile(dir,root,path).inputStream().use { KoreanProperties.decode(it,path) }
        assertEquals(mapOf("a" to "{name} 찾기", "b" to "%d 대기"), saved.rows.mapValues { it.value.value })
        assertArrayEquals(original.toByteArray(), source.readBytes())
    }

    @Test fun chatInterruptionOpensMissingLineAndOfflineBatchFillsOnlyThatLine() {
        // The legacy imported fixture contains AI-added bold markers. Imports keep the
        // original bytes; this test simulates a new valid AI draft under the stricter gate.
        val raw = interrupted().let { project ->
            project.copy(rows = project.rows.mapValues { (_, row) -> row.copy(value = row.value.replace("**", "")) })
        }
        val byHash = raw.rows.values.associateBy { it.fingerprint }
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        val translated = "등불 켜기 (Left Mouse Button)"
        val root = showFerry(temp.newFile("translation.ddko")) { source ->
            calls.add(source)
            if (source == choice && calls.size <= 12) throw java.util.concurrent.TimeoutException()
            if (source == choice) translated else byHash.getValue(KoreanProperties.digest(source)).value
        }
        compose.onNode(hasSetTextAction()).performTextReplacement("한글 패치 만들어줘")
        tap("AI에게 보내기")
        compose.runOnIdle { hanpaServices.dispatch(temp.root) }
        assertMissingChoice()
        val sources = LanguageTable.parse(raw.path, ferryTable(1).decodeToString()).map { it.source }
        assertEquals(sources, calls)
        val saved = projectFile(root)
        assertArrayEquals(KoreanProperties.encode(raw), saved.readBytes())
        verifyFiles(root)
        tap(batch)
        awaitText("이번 작업 · AI 생성 1개 · 새로 저장 1개 · 실패 0개\n이 파일 · 유효한 저장본 12개 · 검토 필요 0개\n설치 전에 번역 품질을 확인하세요.")
        awaitText("현재 버전에 맞는 번역 12 / 12 · 현재 7번째")
        compose.onNodeWithText(batch).assertIsNotEnabled()
        compose.onNodeWithText(recovery).assertDoesNotExist()
        assertEquals(sources + choice, calls)
        val expected = raw.copy(rows = raw.rows + ("Deck.choice" to
            KoreanProperties.Translation(KoreanProperties.digest(choice), translated)))
        assertArrayEquals(KoreanProperties.encode(expected), saved.readBytes())
        verifyFiles(root)
    }

    @Test fun changedSourceStaysPendingAndCannotBeSavedWithoutItsVariable() {
        val document = temp.newFile("translation.ddko").apply { writeBytes(ferryResource("interrupted.ddko")) }
        val root = openFerry(document, 11)
        assertMissingChoice()
        compose.onNodeWithText("닫기").assertIsEnabled().performClick()
        val updated = ferryTable(1).decodeToString().replace("You're late, {name}.", "Ready, {name}?").toByteArray()
        root.resolve("locales/en.ini").writeBytes(updated)
        tap(menu)
        awaitText("현재 버전에 맞는 번역 10 / 12 · 현재 1번째")
        compose.onNodeWithText(recovery).assertDoesNotExist()
        tap("다음 번역 대상")
        awaitText("Ready, {name}?")
        awaitText("이전 버전 번역 · 늦었구나, {name}.")
        compose.onNode(hasSetTextAction()).performScrollTo().performTextReplacement("준비됐어?")
        tap("번역 저장")
        awaitText("변수·태그의 값과 순서를 확인하세요.")
        assertArrayEquals(ferryResource("interrupted.ddko"), projectFile(root).readBytes())
        verifyFiles(root, updated)
    }

    @Test fun ferryDockHeadingCanBeSharedAndCorrectedWithoutChangingOtherRows() {
        val document = temp.newFile("translation.ddko").apply { writeBytes(ferryResource("dock.ddko")) }
        val root = openFerry(document, 3)
        val warning = "번역 안내 문구만 남았을 수 있습니다. 원문과 비교해 주세요."
        val preview = "번역 안내 문구만 남았을 수 있습니다."
        tap("번역문 누락 확인 · 1개")
        awaitText("Destination: Glass Harbor")
        awaitText(warning)
        document.writeBytes(byteArrayOf())
        tap("패치 내보내기")
        awaitText("패치를 내보냈습니다.")
        assertArrayEquals(ferryResource("dock.ddko"), document.readBytes())
        tap("설치 미리보기")
        awaitText("+ **번역 라인:**")
        awaitText(preview)
        compose.onNodeWithText("백업 후 설치").assertIsEnabled()
        compose.onNode(hasSetTextAction()).performScrollTo().performTextReplacement("목적지: 유리항")
        compose.onNodeWithText(warning).assertDoesNotExist()
        tap("번역 저장")
        awaitText("번역을 저장했습니다.")
        tap("이전 항목")
        awaitText("현재 버전에 맞는 번역 3 / 12 · 현재 1번째")
        compose.onNodeWithText("번역문 누락 확인 · 1개").assertDoesNotExist()
        tap("설치 미리보기")
        awaitText("+ 밤철선")
        awaitText("+ 목적지: 유리항")
        awaitText("+ **번호 짜고 (Enter)**")
        compose.onNodeWithText(preview).assertDoesNotExist()
        assertArrayEquals(ferryTable(1), root.resolve("locales/en.ini").readBytes())
    }

    private val partialSummary = "이 파일의 전체 12개 중 11개가 바뀌고 1개는 원문으로 남습니다."
    private val reviewRetained = "원문으로 남는 항목 검토"

    @Test fun nightFerryPartialPreviewReturnsToChoiceThenInstallsOnlyElevenRows() {
        val document = temp.newFile("translation.ddko").apply { writeBytes(ferryResource("interrupted.ddko")) }
        val root = openFerry(document, 11)
        assertMissingChoice()
        tap("이전 항목")
        tap("설치 미리보기")
        awaitText("+ **번역 라인:**")
        awaitText("번역 안내 문구만 남았을 수 있습니다.")
        awaitText(partialSummary)
        awaitText("미번역 1개")
        tap("다음 변경")
        tap("다음 변경")
        awaitText("실제 변경 11개 · 3쪽")
        compose.onNodeWithText(partialSummary).performScrollTo().assertIsDisplayed()
        tap(reviewRetained)
        assertMissingChoice()
        compose.onNodeWithText("백업 후 설치").assertDoesNotExist()
        compose.onNodeWithText(partialSummary).assertDoesNotExist()
        tap("설치 미리보기")
        awaitText(partialSummary)
        compose.onNode(hasSetTextAction()).performScrollTo().performTextReplacement("등불 켜기")
        compose.onNodeWithText(partialSummary).assertDoesNotExist()
        compose.onNodeWithText("백업 후 설치").assertDoesNotExist()
        compose.onNodeWithText("설치 미리보기").assertIsNotEnabled()
        tap("편집 취소")
        document.writeBytes(byteArrayOf())
        tap("패치 내보내기")
        awaitText("패치를 내보냈습니다.")
        assertArrayEquals(ferryResource("interrupted.ddko"), document.readBytes())
        tap("설치 미리보기")
        awaitText(partialSummary)
        verifyFiles(root)
        tap("백업 후 설치")
        awaitText("패치를 적용했습니다. 게임에서 표시를 확인하세요.")
        val applied = root.resolve("locales/en.ini").readBytes().decodeToString()
        assertEquals("f3f9e8a34900980bc461a3d31bbe7b7b2ed2de2f063f97d96aa79a451ecd3e7d", KoreanProperties.digest(applied))
        assertTrue(applied.contains("choice = $choice\r\n"))
        verifyFiles(root, LanguageTable.render(ferryTable(1).decodeToString(), interrupted()).toByteArray())
        tap("패치 제거 · 원본 복원")
        awaitText("원본으로 복원했습니다.")
        verifyFiles(root)
    }

    @Test fun changedFileInvalidatesPartialCountsBeforePreviewAndBeforeWrite() {
        val document = temp.newFile("translation.ddko").apply { writeBytes(ferryResource("interrupted.ddko")) }
        val root = openFerry(document, 11)
        val file = root.resolve("locales/en.ini")
        val updated = ferryTable(1).decodeToString().replace("Night Ferry", "Morning Ferry")
        val changed = "게임 언어 파일이 바뀌었습니다. 원문을 확인한 뒤 다시 미리보세요."
        file.writeText(updated)
        tap("설치 미리보기")
        awaitText(changed)
        compose.onNodeWithText("백업 후 설치").assertDoesNotExist()
        verifyFiles(root, updated.toByteArray())
        tap("설치 미리보기")
        val summary = "이 파일의 전체 12개 중 10개가 바뀌고 2개는 원문으로 남습니다."
        awaitText(summary)
        awaitText("미번역 1개 · 원문 변경 1개")
        file.writeBytes(ferryTable(1))
        tap("백업 후 설치")
        awaitText(changed)
        compose.onNodeWithText(summary).assertDoesNotExist()
        compose.onNodeWithText("백업 후 설치").assertDoesNotExist()
        assertMissingChoice()
        tap("설치 미리보기")
        awaitText(partialSummary)
        verifyFiles(root)
    }

    @Test fun previewSeparatesInvalidAndStaleRowsFromIdenticalSavedText() {
        val root = showFerry(temp.newFile("translation.ddko"))
        val project = interrupted()
        val rows = project.rows.toMutableMap()
        rows["Dock.title"] = rows.getValue("Dock.title").copy(value = "Night Ferry")
        rows["Deck.greet"] = rows.getValue("Deck.greet").copy(value = "이름 누락")
        rows["Port.retry"] = rows.getValue("Port.retry").copy(fingerprint = KoreanProperties.digest("Old"))
        KoreanProperties.save(projectFile(root), project.copy(rows = rows))
        tap(menu)
        awaitText("현재 버전에 맞는 번역 9 / 12 · 현재 1번째")
        tap("설치 미리보기")
        awaitText("이 파일의 전체 12개 중 8개가 바뀌고 4개는 원문으로 남습니다.")
        awaitText("미번역 1개 · 원문 변경 1개 · 형식 오류 1개 · 원문과 같은 번역 1개")
        compose.onNodeWithText("백업 후 설치").assertIsEnabled()
        tap(reviewRetained)
        awaitText(choice)
        verifyFiles(root)
    }

    @Test fun ferryReferencePreviewAcrossThreePagesThenApplyAndRestore() {
        val document = temp.newFile("translation.ddko").apply { writeBytes(ferryResource("reference.ddko")) }
        val root = openFerry(document, 12)
        fun verify(column: Int) {
            assertArrayEquals(ferryTable(column), root.resolve("locales/en.ini").readBytes())
            assertArrayEquals("Mina\n7\n".toByteArray(), root.resolve("saves/slot1").readBytes())
            assertArrayEquals("Tab\r\n".toByteArray(), root.resolve("controls.cfg").readBytes())
        }
        tap("설치 미리보기")
        awaitText("+ {name}, 늦었잖아.")
        awaitText("실제 변경 12개 · 1쪽")
        compose.onNodeWithText(reviewRetained).assertDoesNotExist()
        compose.onNodeWithText("원문으로 남습니다.", substring = true).assertDoesNotExist()
        tap("다음 변경")
        awaitText("+ 켜진 등불: {lit}/{total}")
        awaitText("+ 등불 켜기 (Left Mouse Button)")
        awaitText("+ %s 키로 색을 바꾸세요.")
        awaitText("+ 동전 %d개 획득")
        tap("다음 변경")
        awaitText("+ 다시 출항하기 (R)")
        verify(1)
        tap("백업 후 설치")
        awaitText("패치를 적용했습니다. 게임에서 표시를 확인하세요.")
        verify(2)
        tap("패치 제거 · 원본 복원")
        awaitText("원본으로 복원했습니다.")
        verify(1)
    }

    @Test fun importedNanbeigeNoteDisappearsAfterManualCorrection() {
        val original = "\uFEFF; Guess the number\r\n[Game]\r\ngreet = Welcome back, {name}!\r\nwin = You found the hidden number!\r\n"
        val root = temp.newFolder("guess")
        val table = root.resolve("locales/en.ini").apply { parentFile!!.mkdirs(); writeText(original) }
        val raw = "다음을 발견했습니다! (Hidden number found!)"
        val corrected = "숨겨진 숫자를 찾았습니다!"
        val warning = "괄호 안에 영문 설명이 남았을 수 있습니다. 원문과 비교해 주세요."
        val previewWarning = "괄호 안에 영문 설명이 있을 수 있습니다."
        val fixture = requireNotNull(javaClass.getResourceAsStream("/korean/guess.ddko")).use { it.readBytes() }
        val document = temp.newFile("translation.ddko").apply { writeBytes(fixture) }
        val picker = pickerFor(document)
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
                DroidDeckTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        GameAiPanel("Guess the number", root, sessionRunning = false)
                    }
                }
            }
        }
        tap("한패 만들기")
        awaitText("현재 버전에 맞는 번역 0 / 2 · 현재 1번째")
        tap("패치 가져오기")
        awaitText("현재 원문과 일치하는 번역 2개를 가져왔습니다.")
        compose.onNodeWithText(warning).assertDoesNotExist()
        tap("영문 설명 확인 · 1개")
        awaitText("You found the hidden number!")
        awaitText(warning)
        document.writeBytes(byteArrayOf())
        tap("패치 내보내기")
        awaitText("패치를 내보냈습니다.")
        assertArrayEquals(fixture, document.readBytes())
        tap("설치 미리보기")
        awaitText("+ $raw")
        awaitText(previewWarning)
        compose.onNodeWithText("백업 후 설치").assertIsEnabled()
        compose.onNode(hasSetTextAction()).performScrollTo().performTextReplacement(corrected)
        compose.onNodeWithText(warning).assertDoesNotExist()
        compose.onNodeWithText("백업 후 설치").assertDoesNotExist()
        tap("번역 저장")
        awaitText("번역을 저장했습니다.")
        tap("이전 항목")
        awaitText("현재 버전에 맞는 번역 2 / 2 · 현재 1번째")
        compose.onNodeWithText("영문 설명 확인 · 1개").assertDoesNotExist()
        tap("설치 미리보기")
        awaitText("+ $corrected")
        compose.onNodeWithText(previewWarning).assertDoesNotExist()
        assertArrayEquals(original.toByteArray(), table.readBytes())
        tap("백업 후 설치")
        awaitText("패치를 적용했습니다. 게임에서 표시를 확인하세요.")
        val localized = original.replace("Welcome back, {name}!", "환영합니다, {name}!").replace("You found the hidden number!", corrected)
        assertArrayEquals(localized.toByteArray(), table.readBytes())
        tap("패치 제거 · 원본 복원")
        awaitText("원본으로 복원했습니다.")
        assertArrayEquals(original.toByteArray(), table.readBytes())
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
        val picker = pickerFor(document)
        val root = mutableStateOf(author)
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
        compose.onNode(hasSetTextAction()).performTextReplacement("한글 패치 만들어줘")
        tap("AI에게 보내기")
        compose.runOnIdle { hanpaServices.dispatch(temp.root) }
        awaitText("현재 버전에 맞는 번역 2 / 2 · 현재 1번째")
        tap("설치 미리보기")
        awaitText("− Hello, {name}!")
        awaitText("+ 안녕하세요, {name}!")
        tap("패치 내보내기")
        awaitText("패치를 내보냈습니다.")
        assertTrue(document.length() > 0)
        assertArrayEquals(original.toByteArray(), author.resolve(path).readBytes())
        compose.onNodeWithText("닫기").assertIsEnabled().performClick()
        compose.runOnIdle { root.value = player }

        val entry = "한패 만들기"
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
        val backups = File(org.robolectric.RuntimeEnvironment.getApplication().filesDir, "game-patch-backups")
        assertNotNull("Applied file must match its own verified backup",
            GamePatchStore.findMatchingBackup(player, path, backups))
        val reopened = KoreanBuild.scan(player, "", backups) {}
        assertEquals("Restore discovery must identify the applied language table",
            listOf(path), reopened.tables.filter { it.applied }.map { it.path })
        compose.onNodeWithText("닫기").assertIsEnabled().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("한글 패치 제작").fetchSemanticsNodes().isEmpty()
        }
        compose.waitForIdle()
        tap(entry)
        try {
            awaitText("한글 패치 제작")
            awaitText(path.substringAfterLast('/'))
            tap("파일 세부 정보")
            awaitText(path)
            tap("패치 제거 · 원본 복원")
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("Reopened patch UI:\n" + compose.onAllNodes(isRoot()).fetchSemanticsNodes().indices.joinToString("\n") {
                compose.onAllNodes(isRoot())[it].printToString()
            }, e)
        }
        awaitText("원본으로 복원했습니다.")
        assertArrayEquals(original.toByteArray(), player.resolve(path).readBytes())
        assertArrayEquals(saveBytes, save.readBytes())
    }

    @Test fun existingKoreanCompanionOnlyFillsDraftUntilExplicitInstall() {
        val root = temp.newFolder("reference-game")
        val directory = root.resolve("Demo").apply { mkdir() }
        val path = "Demo/localizedText_en.json"
        val english = """{"items":[{"key":"open","value":"Open gate"},{"key":"leave","value":"Return home"}]}"""
        val korean = """{"items":[{"key":"open","value":"문 열기"}]}"""
        val en = directory.resolve("localizedText_en.json").apply { writeText(english) }
        val ko = directory.resolve("localizedText_ko.json").apply { writeText(korean) }
        compose.setContent {
            DroidDeckTheme {
                KoreanPatchDialog(root, path, { error("A reference import should not invoke AI") }, close = {})
            }
        }
        awaitText("현재 버전에 맞는 번역 0 / 2 · 현재 1번째")
        tap("기존 한국어로 빈 초안 채우기")
        awaitText("기존 한국어에서 빈 초안 1개를 채웠습니다. 게임에는 아직 적용하지 않았습니다.")
        assertEquals(english,en.readText())
        assertEquals(korean,ko.readText())
        tap("설치 미리보기")
        awaitText("이 파일의 전체 2개 중 1개가 바뀌고 1개는 원문으로 남습니다.")
        tap("백업 후 설치")
        awaitText("패치를 적용했습니다. 게임에서 표시를 확인하세요.")
        assertEquals(english.replace("Open gate","문 열기"),en.readText())
        assertEquals(korean,ko.readText())
        tap("패치 제거 · 원본 복원")
        awaitText("원본으로 복원했습니다.")
        assertEquals(english,en.readText())
        assertEquals(korean,ko.readText())
    }

    @Test fun witcherConflictingLaunchIdentityBlocksOptimization() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val root = temp.newFolder("mismatch")
        GameEnvironmentStore.setGameNoSteam(context,"292030",true)
        val before = GameEnvironmentStore.setGameResolution(context,"292030",GameResolution.Fixed(1920,1080))
        assertNotNull(GameRenderReview.preview(context,292030))
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Witcher",root,false,gameId="440",steamId=292030)
                }
            }
        }
        awaitText("위쳐 3의 Steam ID와 실행 프로필을 확인할 수 없어 최적화를 잠갔어요.")
        compose.onNodeWithText("게임 최적화").assertIsNotEnabled()
        compose.onNodeWithText("게임 해상도 검토").assertDoesNotExist()
        assertEquals(before,GameEnvironmentStore.inspect(context))
    }

    @Test fun witcherLaunchReviewAndRestoreLeaveGameSettingsAndOtherProfilesIntact() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val fixture = WitcherFixture(com.droiddeck.launcher.session.SessionPrefs.activeSteamRoot(context)).also {
            explicitGraphicsFixtureRoots.add(it.root.canonicalFile)
        }
        val settings = fixture.settings.readBytes()
        val full = GameResolution.Fixed(1920,1080)
        GameEnvironmentStore.setGameResolution(context,"440",full)
        GameEnvironmentStore.setGameNoSteam(context,"292030",true)
        val original = GameEnvironmentStore.setGameResolution(context,"292030",full)
        fun resolution() = NoSteamLaunch.resolution(GameEnvironmentStore.inspect(context),"292030",2560 to 1440)
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Witcher",fixture.root,false,gameId="292030",steamId=292030,
                        prefix=fixture.prefix,graphicsIo=Dispatchers.Unconfined)
                }
            }
        }
        tap("게임 최적화")
        awaitText("DroidDeck · 위쳐 3 실행 설정")
        awaitText("위쳐 3 · 게임 내부 설정 (읽기 전용)")
        tap("게임 해상도 검토")
        awaitText("1920×1080 → 1280×720")
        assertEquals(original,GameEnvironmentStore.inspect(context))
        compose.onNodeWithText("해상도 적용 승인").assertIsEnabled().performClick()
        compose.waitUntil(10000) { resolution() == (1280 to 720) }
        assertEquals(full,GameEnvironment.gameResolution(GameEnvironmentStore.inspect(context),"440"))
        assertArrayEquals(settings,fixture.settings.readBytes())
        tap("방금 변경한 해상도 되돌리기 검토")
        awaitText("1280×720 → 1920×1080")
        compose.onNodeWithText("해상도 복원 승인").assertIsEnabled().performClick()
        awaitText("해상도 복원 완료 · 1280×720 → 1920×1080")
        assertEquals(original,GameEnvironmentStore.inspect(context))
        assertArrayEquals(settings,fixture.settings.readBytes())
    }

    @Test fun witcherManualBaselineAndComparisonAreReadOnly() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val library = com.droiddeck.launcher.session.SessionPrefs.activeSteamRoot(context)
        val fixture = WitcherFixture(library).also {
            explicitGraphicsFixtureRoots.add(it.root.canonicalFile)
        }
        val original = fixture.settings.readBytes()
        val manifest = fixture.manifest.readBytes()
        val save = fixture.folder.resolve("gamesaves").apply { mkdir() }.resolve("slot.sav").apply { writeText("keep") }
        WitcherCalibration.clear()
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Witcher fixture",fixture.root,false,gameId="292030",steamId=292030,
                        prefix=fixture.prefix,graphicsIo=Dispatchers.Unconfined)
                }
            }
        }
        tap("게임 최적화")
        awaitText("해상도 변경 보류 · Proton 직접 실행, 고정 720p 또는 1080p, 복원 기록과 일치하는 설정이 필요해요.")
        compose.onNodeWithText("게임 해상도 검토").assertDoesNotExist()
        awaitText("FPS 설정")
        tap("비교 기준 읽기")
        awaitText("Steam 빌드 123456 · 기준 1개\nGrassDensity  2400")
        assertArrayEquals(original,fixture.settings.readBytes())
        compose.onNodeWithText("닫기").assertIsEnabled().performClick()
        val change = "[Rendering]\nGrassDensity=1200\nUnknown=unchanged"
        fixture.settings.writeText(change)
        tap("게임 최적화")
        tap("변경 후 설정 비교")
        awaitText("Steam 빌드 123456 · 변경 1개\nGrassDensity  2400 → 1200")
        awaitText("게임 버전 미확인 · Steam 빌드 번호만으로 4.04와 리마스터 5.x를 구분할 수 없어요.")
        awaitText("렌더러 미확인 · 파일 이름만으로 DX11·DX12를 판별할 수 없어 게임 내부 설정과 실행 설정을 함께 적용할 수 없어요.")
        val dx = fixture.folder.resolve("dx12user.settings").apply { writeText("private") }
        tap("변경 후 설정 비교")
        awaitText("dx12user.settings 후보가 있어요. DX11·DX12 중 실제로 사용한 설정을 확인할 수 없어 비교를 중단했어요. 수동 검증 자료가 필요해요. 비교 기준을 다시 읽으세요.")
        compose.onNodeWithText("그래픽 적용 승인").assertDoesNotExist()
        assertEquals("private",dx.readText())
        check(dx.delete())
        tap("변경 후 설정 비교")
        awaitText("기준과 설치·빌드·항목이 다르거나 기준이 없어요. 기준을 다시 읽으세요.")
        tap("비교 기준 지우기")
        awaitText("비교 기준을 지웠어요.")
        tap("변경 후 설정 비교")
        awaitText("기준과 설치·빌드·항목이 다르거나 기준이 없어요. 기준을 다시 읽으세요.")
        assertEquals(change,fixture.settings.readText())
        assertArrayEquals(manifest,fixture.manifest.readBytes())
        assertEquals("keep",save.readText())
    }

    @Test fun arenaBalancedReviewAlignsWindowAndGuestOnlyAfterApproval() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val root = temp.newFolder("balanced")
        root.resolve("Quake3.exe").writeText("fixture")
        val save = root.resolve("slot.sav").apply { writeText("untouched") }
        val file = root.resolve("baseq3").apply { mkdir() }.resolve("q3config.cfg")
        val original = """// generated by quake, do not modify
seta r_mode "-1"
seta r_customaspect "1.777778"
seta r_fullscreen "0"
seta r_customwidth "1920"
seta r_customheight "1080"
seta cg_shadows "1"
seta r_picmip "0"
seta r_dynamiclight "1"
"""
        file.writeText(original)
        val full = GameResolution.Fixed(1920,1080)
        GameEnvironmentStore.setGameNoSteam(context,"2200",true)
        GameEnvironmentStore.setGameResolution(context,"440",full)
        val before = GameEnvironmentStore.setGameResolution(context,"2200",full)
        val id = mutableStateOf("440")
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Quake III Arena",root,false,gameId=id.value,steamId=2200,graphicsIo=Dispatchers.Unconfined)
                }
            }
        }
        awaitText("Quake III Arena의 Steam ID와 실행 프로필이 일치해야 최적화할 수 있어요.")
        compose.onNodeWithText("게임 최적화").assertIsNotEnabled()
        compose.runOnIdle { id.value = "2200" }
        tap("게임 최적화")
        tap("균형 · 그래픽과 해상도 함께 검토")
        awaitText("균형 · 게임 창과 Proton을 720p로 맞춰요. 동적 조명은 켜고 그림자는 끄며 텍스처 축소는 1단계로 설정해요.")
        compose.onNodeWithText("Proton · 1920×1080 → 1280×720",substring=true).assertExists()
        assertEquals(original,file.readText())
        assertEquals(before,GameEnvironmentStore.inspect(context))
        compose.onNodeWithText("그래픽 적용 승인").assertIsEnabled().performClick()
        awaitText("게임 그래픽과 실행 해상도 저장 완료")
        assertEquals(GameResolution.Fixed(1280,720),GameEnvironmentStore.publishedResolution(context,"2200"))
        assertEquals(full,GameEnvironmentStore.publishedResolution(context,"440"))
        assertEquals(original.replace("1920","1280").replace("1080","720")
            .replace("picmip \"0\"","picmip \"1\"").replace("shadows \"1\"","shadows \"0\""),file.readText())
        tap("게임 최적화")
        tap("그래픽과 해상도 함께 복원 검토")
        compose.onNodeWithText("그래픽 복원 승인").assertIsEnabled().performClick()
        awaitText("게임 그래픽과 실행 해상도 복원 완료")
        assertEquals(original,file.readText())
        assertEquals(before,GameEnvironmentStore.inspect(context))
        assertEquals(full,GameEnvironmentStore.publishedResolution(context,"2200"))
        assertEquals("untouched",save.readText())
    }

    @Test fun arenaBundleNeedsOneApprovalForBothStoresAndRestoresBoth() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val root = temp.newFolder("combined")
        root.resolve("Quake3.exe").writeText("fixture")
        val file = root.resolve("baseq3").apply { mkdir() }.resolve("q3config.cfg")
        val original = """// generated by quake, do not modify
seta r_textureMode "GL_LINEAR_MIPMAP_LINEAR"
seta r_lodbias "0"
seta r_subdivisions "4"
seta cg_shadows "1"
seta r_picmip "0"
seta r_dynamiclight "1"
"""
        file.writeText(original)
        val full = GameResolution.Fixed(1920,1080)
        GameEnvironmentStore.setGameNoSteam(context,"2200",true)
        GameEnvironmentStore.setGameResolution(context,"440",full)
        val before = GameEnvironmentStore.setGameResolution(context,"2200",full)
        fun size() = NoSteamLaunch.resolution(GameEnvironmentStore.inspect(context),"2200",2560 to 1440)
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Quake III Arena",root,false,gameId="2200",steamId=2200,graphicsIo=Dispatchers.Unconfined)
                }
            }
        }
        tap("게임 최적화")
        tap("성능 우선 · 그래픽과 해상도 함께 검토")
        awaitText("그래픽 적용 승인")
        compose.onNodeWithText("게임 내 밉맵 필터  삼선형 → 이중선형",substring=true).assertExists()
        compose.onNodeWithText("r_lodbias  0 → 1 · r_subdivisions  4 → 20", substring=true).assertExists()
        assertEquals(original,file.readText())
        assertEquals(before, GameEnvironmentStore.inspect(context))
        compose.onNodeWithText("그래픽 적용 승인").assertIsEnabled().performClick()
        awaitText("게임 그래픽과 실행 해상도 저장 완료")
        assertEquals(1280 to 720,size())
        assertTrue(file.readText().contains("GL_LINEAR_MIPMAP_NEAREST"))
        assertTrue(file.readText().contains("r_lodbias \"1\"\nseta r_subdivisions \"20\""))
        assertTrue(file.readText().contains("cg_shadows \"0\""))
        assertEquals(full,GameEnvironment.gameResolution(GameEnvironmentStore.inspect(context),"440"))
        tap("게임 최적화")
        tap("그래픽과 해상도 함께 복원 검토")
        awaitText("그래픽 복원 승인")
        compose.onNodeWithText("게임 내 밉맵 필터  이중선형 → 삼선형",substring=true).assertExists()
        compose.onNodeWithText("모델·곡면 세부 묘사  낮음 → 높음",substring=true).assertExists()
        compose.onNodeWithText("그래픽 복원 승인").assertIsEnabled().performClick()
        awaitText("게임 그래픽과 실행 해상도 복원 완료")
        assertEquals(1920 to 1080,size())
        assertEquals(original,file.readText())
        assertEquals(before,GameEnvironmentStore.inspect(context))
    }

    @Test fun gameDetailArenaGraphicsReviewApplyAndRestore() {
        val root = temp.newFolder("arena")
        root.resolve("Quake3.exe").writeText("fixture")
        val base = root.resolve("baseq3").apply { mkdir() }
        val save = base.resolve("save.sav").apply { writeText("save") }
        val other = temp.newFolder("other").resolve("q3config.cfg").apply { writeText("other") }
        val file = base.resolve("q3config.cfg")
        val original = listOf("// generated by quake, do not modify","unbindall",
            "seta name \"test\"","seta cg_shadows \"1\"","seta r_dynamiclight \"1\"",
            "seta r_picmip \"0\"","seta r_mode \"-1\"","seta r_fullscreen \"0\"",
            "seta r_customaspect \"1.77778\"","seta r_customwidth \"1920\"",
            "seta r_customheight \"1080\"","").joinToString("\r\n")
        file.writeText(original)
        val work = temp.newFolder("scratch")
        fun preview(id: Int = 2200) = ArenaGraphics.preview(root,work,id,false)
        assertTrue(runCatching { preview(42) }.isFailure)
        file.appendText("seta r_picmip \"1\"\r\n")
        assertTrue(runCatching { preview() }.isFailure)
        file.writeText(original.replace("1.77778","1.33"))
        assertTrue(preview().after.contains("r_customwidth \"1920\""))
        file.writeText(original)
        val stale = preview()
        file.appendText("// changed\r\n")
        assertTrue(runCatching { ArenaGraphics.apply(root,work,2200,stale) }.isFailure)
        file.writeText(original)
        val session = com.droiddeck.launcher.session.SessionState
        val running = session.running
        try {
            session.running = true
            assertTrue(runCatching { ArenaGraphics.apply(root,work,2200,stale) }.isFailure)
        } finally { session.running = running }
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Quake III Arena",root,sessionRunning=false,gameId="2200",steamId=2200, graphicsIo = Dispatchers.Unconfined)
                }
            }
        }
        tap("게임 최적화")
        tap("균형 · 게임 그래픽 검토")
        awaitText("균형 · baseq3/q3config.cfg")
        assertEquals(original,file.readText())
        compose.onNodeWithText("취소").performClick()
        tap("게임 그래픽 검토")
        awaitText("그래픽 적용 승인")
        assertEquals(original,file.readText())
        compose.onNodeWithText("그래픽 적용 승인").assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitUntil(10000) { file.readText() != original }
        assertEquals(original.replace("cg_shadows \"1\"","cg_shadows \"0\"")
            .replace("r_picmip \"0\"","r_picmip \"1\"")
            .replace("r_dynamiclight \"1\"","r_dynamiclight \"0\"")
            .replace("1920","1280").replace("1080","720"), file.readText())
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithText("게임 최적화").assertIsEnabled() }.isSuccess
        }
        // The UI writes its backup to the app files directory, not the pure-preview scratch fixture.
        val savedIn = org.robolectric.RuntimeEnvironment.getApplication().applicationContext.filesDir
        val restore = ArenaGraphics.preview(root, savedIn, 2200, true)
        assertNotNull(restore.backup)
        assertEquals(original, restore.after)
        tap("게임 최적화")
        tap("게임 그래픽 복원 검토")
        awaitText("그래픽 복원 승인")
        compose.onNodeWithText("그래픽 복원 승인").assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitUntil(10000) { file.readText() == original }
        assertEquals("other",other.readText())
        assertEquals("save",save.readText())
    }

    @Test fun directGameProfileApprovesGuestSizeAndRestoresOnlyOneGame() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val root = temp.newFolder("direct")
        val save = root.resolve("slot.sav").apply { writeText("save") }
        val id = 663008
        val key = id.toString()
        val full = GameResolution.Fixed(1920,1080)
        GameEnvironmentStore.setGameResolution(context,"663009",full)
        GameEnvironmentStore.setGameResolution(context,key,full)
        assertNull(GameRenderReview.preview(context,id))
        GameEnvironmentStore.setGameNoSteam(context,key,true)
        GameEnvironmentStore.setGameResolution(context,key,GameResolution.Fixed(1280,800))
        assertNull(GameRenderReview.preview(context,id))
        val original = GameEnvironmentStore.setGameResolution(context,key,full)
        val plan = requireNotNull(GameRenderReview.preview(context,id))
        val session = com.droiddeck.launcher.session.SessionState
        val running = session.running
        try {
            session.running = true
            assertTrue(runCatching { GameRenderReview.apply(context,id,plan) }.isFailure)
        } finally { session.running = running }
        val scope = NoSteamLaunch.scopeOf(NoSteamLaunch.PROTON_RUN,listOf("--app",key))
        val guest = File(com.droiddeck.launcher.runtime.LinuxRuntime.rootDir(context),
            "root/.config/droiddeck/game-environment.json")
        fun size() = NoSteamLaunch.resolution(GameEnvironmentStore.read(context),scope,2560 to 1440)
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Direct",root,sessionRunning=false,gameId=key,steamId=id, graphicsIo = Dispatchers.Unconfined)
                }
            }
        }
        tap("게임 최적화")
        tap("게임 해상도 검토")
        awaitText("1920×1080 → 1280×720")
        awaitText("프레임당 픽셀 2073600 → 921600 (-56%)")
        assertEquals(1920 to 1080,size())
        compose.onNodeWithText("해상도 적용 승인").assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitUntil(10000) { size() == (1280 to 720) }
        val published = GameEnvironmentStore.decode(org.json.JSONObject(guest.readText()))
        assertEquals(1280 to 720, NoSteamLaunch.resolution(published,scope,2560 to 1440))
        assertEquals(full, GameEnvironment.gameResolution(published,"663009"))
        tap("방금 변경한 해상도 되돌리기 검토")
        awaitText("프레임당 픽셀 921600 → 2073600 (+125%)")
        assertEquals(1280 to 720, size())
        awaitText("1280×720 → 1920×1080")
        compose.onNodeWithText("해상도 복원 승인").assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitUntil(10000) { size() == (1920 to 1080) }
        awaitText("해상도 복원 완료 · 1280×720 → 1920×1080")
        assertEquals(original,GameEnvironmentStore.read(context))
        assertEquals("save",save.readText())

        // A title that was already on a fixed 720p profile can choose quality deliberately.
        val hd = GameResolution.Fixed(1280, 720)
        GameEnvironmentStore.setGameResolution(context, key, hd)
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithText("게임 최적화").assertIsEnabled() }.isSuccess
        }
        tap("게임 최적화")
        tap("게임 해상도 검토")
        awaitText("1280×720 → 1920×1080")
        compose.onNodeWithText("화질 우선", substring = true).assertExists()
        assertEquals(1280 to 720, size())
        compose.onNodeWithText("해상도 적용 승인").assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitUntil(10_000) { size() == (1920 to 1080) }
        val quality = GameEnvironmentStore.decode(org.json.JSONObject(guest.readText()))
        assertEquals(1920 to 1080, NoSteamLaunch.resolution(quality, scope, 2560 to 1440))
        assertEquals(full, GameEnvironment.gameResolution(quality, "663009"))
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithText("게임 최적화").assertIsEnabled() }.isSuccess
        }
        tap("게임 최적화")
        tap("게임 해상도 복원 검토")
        awaitText("1920×1080 → 1280×720")
        compose.onNodeWithText("해상도 복원 승인").assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitUntil(10_000) { size() == (1280 to 720) }
        assertEquals(hd, GameEnvironment.gameResolution(GameEnvironmentStore.read(context), key))
        assertEquals(full, GameEnvironment.gameResolution(GameEnvironmentStore.read(context), "663009"))
        assertEquals("save", save.readText())
    }
    @Test fun qualityAndPerformanceAreSeparateChoicesForDirectGame() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val root = temp.newFolder("quality")
        val id = 663024
        val scope = id.toString()
        val prefs = com.droiddeck.launcher.session.SessionPrefs
        prefs.setGameTextureAnisotropy(ctx, scope, 8)
        assertNull(GameTextureReview.preview(ctx, id, quality = true))
        GameEnvironmentStore.setGameNoSteam(ctx, scope, true)
        fun value() = prefs.gameTextureFiltering(ctx, scope).anisotropy
        assertEquals(8, value())
        val choices = GameTextureReview.choices(ctx, id)
        assertEquals("8× → 4×", choices.standard?.label)
        assertEquals("8× → 16×", choices.quality?.label)
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Quality", root, false, gameId = scope, steamId = id, graphicsIo = Dispatchers.Unconfined)
                }
            }
        }
        compose.onNodeWithText("게임 최적화").assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        awaitText("게임 그래픽 · Quality")
        tapTextureControl("game_texture_performance")
        awaitText("8× → 4×")
        compose.onNodeWithText("취소").assertIsEnabled().performClick()
        assertEquals(8, value())
        tapTextureControl("game_texture_quality")
        awaitText("8× → 16×")
        assertEquals(8, value())
        compose.onNodeWithText("텍스처 필터링 적용 승인").assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitUntil(10_000) { value() == 16 }
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithText("게임 최적화").assertIsEnabled() }.isSuccess
        }
        tap("게임 최적화")
        tapTextureControl("game_texture_restore")
        awaitText("16× → 8×")
        compose.onNodeWithText("텍스처 필터링 복원 승인").assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitUntil(10_000) { value() == 8 }
    }

    @Test fun directGameTextureReviewApprovesAndRestoresOnlyOneGame() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val root = temp.newFolder("filtering")
        val save = root.resolve("slot.sav").apply { writeText("keep") }
        val id = 663018
        val scope = id.toString()
        val other = "663019"
        val prefs = com.droiddeck.launcher.session.SessionPrefs
        prefs.setTextureAnisotropy(context, 2)
        prefs.setGameTextureAnisotropy(context, scope, 16)
        prefs.setGameTextureLodBias(context, scope, "-0.5")
        prefs.setGameTextureAnisotropy(context, other, 8)
        assertNull(GameTextureReview.preview(context, id))
        GameEnvironmentStore.setGameNoSteam(context, scope, true)
        val plan = requireNotNull(GameTextureReview.preview(context, id))
        assertNull(GameTextureReview.preview(context, other.toInt()))
        val session = com.droiddeck.launcher.session.SessionState
        val running = session.running
        try {
            session.running = true
            assertTrue(runCatching { GameTextureReview.apply(context, id, plan) }.isFailure)
        } finally { session.running = running }
        prefs.setGameTextureAnisotropy(context, scope, 8)
        assertTrue(runCatching { GameTextureReview.apply(context, id, plan) }.isFailure)
        prefs.setGameTextureAnisotropy(context, scope, 16)
        val guest = File(com.droiddeck.launcher.runtime.LinuxRuntime.rootDir(context),
            "root/.config/droiddeck/game-environment.json")
        fun published() = org.json.JSONObject(guest.readText())
        fun options(key: String) = published().getJSONObject(GameEnvironmentStore.DXVK_CONFIG_GAMES).getString(key)
        val original = options(scope)
        val stableOther = options(other)
        val stableDefault = published().getString(GameEnvironmentStore.DXVK_CONFIG)
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameAiPanel("Direct", root, sessionRunning = false, gameId = scope, steamId = id, graphicsIo = Dispatchers.Unconfined)
                }
            }
        }
        tap("게임 최적화")
        tapTextureControl("game_texture_performance")
        awaitText("16× → 4×")
        assertEquals(original, options(scope))
        compose.onNodeWithText("텍스처 필터링 적용 승인").assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitUntil(10_000) { options(scope).contains("d3d11.samplerAnisotropy = 4") }
        assertTrue(options(scope).contains("d3d9.samplerAnisotropy = 4"))
        assertTrue(options(scope).contains("d3d11.samplerLodBias = -0.50"))
        assertEquals(stableOther, options(other))
        assertEquals(stableDefault, published().getString(GameEnvironmentStore.DXVK_CONFIG))
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithText("게임 최적화").assertIsEnabled() }.isSuccess
        }
        tap("게임 최적화")
        assertEquals("4× → 16×", GameTextureReview.choices(context, id).standard?.label)
        tapTextureControl("game_texture_restore")
        awaitText("4× → 16×")
        compose.onNodeWithText("텍스처 필터링 복원 승인").assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitUntil(10_000) { options(scope) == original }
        assertEquals(stableOther, options(other))
        assertEquals(stableDefault, published().getString(GameEnvironmentStore.DXVK_CONFIG))
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithText("게임 최적화").assertIsEnabled() }.isSuccess
        }
        assertEquals("16× → 8×", requireNotNull(GameTextureReview.choices(context, id).balanced).label)
        compose.onNodeWithText("텍스처 필터링 복원 승인").assertDoesNotExist()
        tap("게임 최적화")
        awaitText("게임 그래픽 · Direct")
        tapTextureControl("game_texture_balanced")
        awaitText("16× → 8×")
        assertEquals(original, options(scope))
        compose.onNodeWithText("텍스처 필터링 적용 승인").assertIsEnabled().performClick()
        compose.waitUntil(10_000) { options(scope).contains("d3d11.samplerAnisotropy = 8") }
        assertTrue(options(scope).contains("d3d9.samplerAnisotropy = 8"))
        assertTrue(options(scope).contains("d3d11.samplerLodBias = -0.50"))
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithText("게임 최적화").assertIsEnabled() }.isSuccess
        }
        tap("게임 최적화")
        assertEquals("8× → 16×", GameTextureReview.choices(context, id).standard?.label)
        tapTextureControl("game_texture_restore")
        awaitText("8× → 16×")
        compose.onNodeWithText("텍스처 필터링 복원 승인").assertIsEnabled().performClick()
        compose.waitUntil(10_000) { options(scope) == original }
        assertEquals(stableOther, options(other))
        assertEquals(stableDefault, published().getString(GameEnvironmentStore.DXVK_CONFIG))
        assertEquals("keep", save.readText())
    }

}
