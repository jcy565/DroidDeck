package com.droiddeck.launcher.files

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.droiddeck.launcher.ui.DroidDeckTheme
import com.droiddeck.launcher.ui.createRobolectricComposeRule
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w420dp-h860dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UniversalGraphicsFlowTest {
    @get:Rule val compose = createRobolectricComposeRule()
    @get:Rule val temp = TemporaryFolder()

    @Test fun measurementRequiresExplicitArmingAndAllowsDiscardWithoutChangingSettings() {
        val key = GraphicsTarget(temp.newFolder("measurement"),null,"123")
        val file = key.root.resolve("graphics.ini").apply { writeText("ShadowQuality=4\n") }
        val scan = GraphicsSnapshot(GraphicsInventory.PrefixResolution(null,GraphicsInventory.PrefixStatus.NO_MATCH),
            GraphicsInventory.inspect(key.root,null,key.gameId),emptyList(),
            GraphicsRunEvidence(true,"1280x720",60,"GPU","Driver","auto","미지정","미지정","1920x1080"),false)
        val book = GraphicsFeedback()
        val pass = androidx.compose.runtime.mutableIntStateOf(0)
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    androidx.compose.runtime.key(pass.intValue) {
                        GraphicsFeedbackPanel(key,scan,book) {
                            book.arm(key,scan)
                            pass.intValue++
                        }
                    }
                }
            }
        }
        awaitText("실측 필요")
        assertFalse(book.collecting)
        compose.onNodeWithTag("graphics_measure_arm").performScrollTo().performClick()
        awaitText("측정 대기")
        assertTrue(book.collecting)
        compose.onNodeWithTag("graphics_measure_confirm").assertDoesNotExist()
        compose.onNodeWithTag("graphics_measure_discard").performScrollTo().performClick()
        awaitText("실측 필요")
        assertFalse(book.collecting)
        assertEquals("ShadowQuality=4\n",file.readText())
    }

    @Test fun fastButtonsStayReadableUntilOriginalBackupScopeReturnsAndRestoreIsApproved() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val root = temp.newFolder("backup-ui").canonicalFile
        val prefix = temp.newFolder("compatdata","345","pfx").canonicalFile
        val key = GraphicsTarget(root,prefix,"345")
        val docs = prefix.resolve("drive_c/users/steamuser/Documents").apply { mkdirs() }
        val prior = docs.resolve("video.ini").apply { writeText("ShadowQuality=4\n") }
        val original = prior.readBytes()
        val report = GraphicsInventory.inspect(root,prefix,key.gameId)
        UniversalGraphicsChanges.apply(app.noBackupFilesDir,root,prefix,key.gameId,report,
            listOf(GraphicsInventory.Recommendation(report.fields.single(),"2","그림자 부하 감소")))
        val detached = temp.root.resolve("unavailable")
        assertTrue(docs.renameTo(detached))
        val file = root.resolve("graphics.ini").apply { writeBytes(original) }
        val jobs = GraphicsJobs.jobs
        val controller = org.robolectric.Robolectric.buildService(GraphicsAnalysisService::class.java).create()
        val service = controller.get()
        val manager = requireNotNull(service.getSystemService(android.app.ActivityManager::class.java))
        org.robolectric.Shadows.shadowOf(manager).setMemoryInfo(android.app.ActivityManager.MemoryInfo().apply {
            totalMem = 8L shl 30
            availMem = 3L shl 30
            threshold = 512L shl 20
        })
        var startId = 0
        fun dispatch() {
            compose.waitUntil(10_000) { jobs.pending(jobs.states.value[key]?.id) != null }
            compose.runOnIdle {
                val id = requireNotNull(jobs.states.value[key]?.id)
                val queue = org.robolectric.Shadows.shadowOf(app)
                assertEquals(id,queue.peekNextStartedService()?.action)
                val intent = requireNotNull(queue.nextStartedService)
                assertEquals(GraphicsAnalysisService::class.java.name,intent.component?.className)
                service.onStartCommand(intent,0,++startId)
            }
            compose.waitUntil(10_000) { jobs.states.value[key]?.id == null }
            compose.waitForIdle()
        }
        fun click(tag: String) = compose.onNodeWithTag(tag).performScrollTo().assertIsEnabled().performClick()
        try {
            compose.setContent {
                DroidDeckTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        UniversalGraphicsAnalysis(app,root,prefix,key.gameId,false,false,Dispatchers.Unconfined)
                    }
                }
            }
            dispatch()
            awaitText(GraphicsBackupIssue.LOCATION.guidance)
            for (goal in GraphicsGoal.entries)
                compose.onNodeWithTag("generic_graphics_${goal.name.lowercase()}").assertIsEnabled()
            click("generic_graphics_performance")
            dispatch()
            awaitText("확인된 모든 설정 추천 완료")
            compose.onNodeWithTag("generic_graphics_apply").assertIsNotEnabled()
            compose.onNodeWithTag("generic_graphics_restore").assertDoesNotExist()
            assertArrayEquals(original,file.readBytes())
            assertTrue(detached.renameTo(docs))
            click("generic_graphics_rescan")
            dispatch()
            awaitText("이전 AI 설정을 먼저 원복")
            click("generic_graphics_balanced")
            dispatch()
            compose.onNodeWithTag("generic_graphics_apply").assertIsNotEnabled()
            assertEquals("ShadowQuality=2\n",prior.readText())
            click("generic_graphics_restore")
            dispatch()
            assertArrayEquals(original,prior.readBytes())
            click("generic_graphics_performance")
            dispatch()
            assertArrayEquals(original,file.readBytes())
            click("generic_graphics_apply")
            dispatch()
            assertFalse(file.readBytes().contentEquals(original))
            click("generic_graphics_restore")
            dispatch()
            assertArrayEquals(original,file.readBytes())
            assertArrayEquals(original,prior.readBytes())
        } finally {
            jobs.pending(jobs.states.value[key]?.id)?.let { GraphicsJobs.failStart(app,it) }
            controller.destroy()
            jobs.forget(key)
        }
    }

    @Test fun commentedIniHasOneReviewBeforeWritingAndRestoresBytes() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val root = temp.newFolder("commented-ini").canonicalFile
        val original = "\uFEFF[Graphics] ; PRIVATE_HEADER\r\nRayTracing = True ; PRIVATE_NOTE\r\n" +
            "[Account] ; hidden\r\nBloom=true\r\n"
        val target = root.resolve("video.ini").apply { writeText(original) }
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    UniversalGraphicsAnalysis(context,root,null,"12456",true,false,Dispatchers.Unconfined,
                        localAnalysis = { _, observation ->
                            require("PRIVATE" !in observation && "Bloom" !in observation)
                            val id = requireNotNull(Regex("(?m)^(\\d+): Graphics/RayTracing=True ").find(observation)).groupValues[1]
                            """{"changes":[{"id":$id,"value":"False","reason":"광선 추적 부하 감소 예상"}]}"""
                        })
                }
            }
        }
        awaitText("그래픽 항목 1개")
        compose.onNodeWithTag("generic_graphics_feedback").assertTextContains("실측 필요", substring = true)
        compose.onNodeWithTag("generic_graphics_performance").performScrollTo().assertIsEnabled().performClick()
        awaitText("video.ini · Graphics/RayTracing")
        awaitText("True → False · 광선 추적 부하 감소 예상")
        compose.onNodeWithTag("work_log_toggle").performScrollTo().performClick()
        compose.onNodeWithTag("work_log").assertTextContains("게임 설정 읽기",substring=true)
            .assertTextContains("추천값 검증",substring=true).assertTextContains("적용 승인 대기",substring=true)
        compose.onNodeWithTag("work_log_copy").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle {
            val clipboard = requireNotNull(context.getSystemService(android.content.ClipboardManager::class.java))
            val copied = requireNotNull(clipboard.primaryClip).getItemAt(0).text.toString()
            assertTrue(copied.contains("게임 설정 읽기"))
            assertTrue(copied.contains("적용 승인 대기"))
            assertFalse(copied.contains("PRIVATE"))
            assertFalse(copied.contains(root.path))
            assertFalse(copied.contains("RayTracing"))
            assertFalse(copied.contains("Bloom"))
            clipboard.clearPrimaryClip()
        }
        assertArrayEquals(original.toByteArray(),target.readBytes())
        compose.onNodeWithTag("generic_graphics_apply").performScrollTo().assertIsEnabled().performClick()
        awaitText("게임/실행 설정 저장 검증 완료")
        assertArrayEquals(original.replace("= True","= False").toByteArray(),target.readBytes())
        // Save confirmation precedes the automatic re-scan; wait for the verified backup state.
        awaitText("이전 AI 설정을 먼저 원복")
        compose.onNodeWithTag("generic_graphics_restore").performScrollTo().assertIsEnabled().performClick()
        awaitText("게임 설정 및 실행 설정 원복 완료")
        assertArrayEquals(original.toByteArray(),target.readBytes())
    }

    private fun awaitText(text: String) {
        try {
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(text,substring = true).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("Missing UI text: $text\n" + compose.onRoot().printToString() +
                "\nJob statuses: " + GraphicsJobs.jobs.states.value.entries.map { it.key.root.name to it.value.message }, e)
        }
    }

    @Test fun reviewApplyRestoreRefreshActualGameFilesAndRuntimeWithoutASecondManualScan() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        fun availableMemory(bytes: Long) {
            val manager = requireNotNull(context.getSystemService(android.app.ActivityManager::class.java))
            org.robolectric.Shadows.shadowOf(manager).setMemoryInfo(android.app.ActivityManager.MemoryInfo().apply {
                totalMem = 8L shl 30
                availMem = bytes
                threshold = 512L shl 20
            })
            assertEquals(bytes,OfflineAi.availableRam(context))
        }
        availableMemory(4L shl 30)
        val root = temp.newFolder("graphics-flow")
        val original = "ShadowQuality=4\r\n"
        val target = root.resolve("graphics.ini").apply { writeText(original) }
        val gameId = "654321"
        val key = requireNotNull(com.droiddeck.launcher.session.SessionPrefs.fpsLimitKey(
            com.droiddeck.launcher.session.SessionService.MODE_RUN,gameId))
        val previous = com.droiddeck.launcher.session.SessionPrefs.savedFpsLimit(context,key)
        val prompts = CopyOnWriteArrayList<String>()
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    UniversalGraphicsAnalysis(context,root,null,gameId,true,false,Dispatchers.Unconfined,
                        localAnalysis = { _, observation ->
                            prompts.add(observation)
                            val graphic = requireNotNull(Regex("(?m)^(\\d+): ShadowQuality=4 ").find(observation)).groupValues[1]
                            val cap = requireNotNull(Regex("(?m)^(\\d+): FPS 상한=0 ").find(observation)).groupValues[1]
                            """{"changes":[{"id":$graphic,"value":"2","reason":"그림자 부하 절감"},{"id":$cap,"value":"30","reason":"프레임 상한"}]}"""
                        })
                }
            }
        }
        assertEquals(0,previous)
        awaitText("게임별 저장값")
        compose.onNodeWithTag("generic_graphics_profile")
            .assertTextContains("실제 게임 렌더러·드라이버·출력 해상도·FPS 미확인", substring = true)
        awaitText("그래픽 항목 1개")
        val recommend = compose.onNodeWithTag("generic_graphics_performance")
        recommend.performScrollTo().assertIsEnabled().performClick()
        awaitText("추천안 생성 완료")
        assertEquals(original,target.readText())
        assertEquals(previous,com.droiddeck.launcher.session.SessionPrefs.savedFpsLimit(context,key))
        awaitText("4 → 2")
        compose.onNodeWithTag("generic_graphics_apply").performScrollTo().assertIsEnabled().performClick()
        awaitText("게임/실행 설정 저장 검증 완료")
        awaitText("이전 AI 설정을 먼저 원복")
        assertEquals("ShadowQuality=2\r\n",target.readText())
        assertEquals(30,com.droiddeck.launcher.session.SessionPrefs.savedFpsLimit(context,key))
        // The existing receipt locks writes, but a read-only recommendation is now allowed.
        recommend.assertIsEnabled()
        compose.onNodeWithTag("generic_graphics_apply").assertDoesNotExist()
        compose.onNodeWithTag("generic_graphics_restore").performScrollTo().assertIsEnabled().performClick()
        awaitText("게임 설정 및 실행 설정 원복 완료")
        awaitText("그래픽 항목 1개")
        compose.onNodeWithTag("generic_graphics_restore").assertDoesNotExist()
        assertEquals(original,target.readText())
        assertEquals(previous,com.droiddeck.launcher.session.SessionPrefs.savedFpsLimit(context,key))
        availableMemory(2L shl 30)
        recommend.performScrollTo().assertIsEnabled().performClick()
        awaitText("추천안 생성 완료")
        assertEquals(2,prompts.size)
        val full = prompts[0]
        assertTrue("Saved game direct=" in full && "Android Vulkan GPU=" in full &&
            "Global RUN only:" in full && "game FPS limit=0" in full)
        assertTrue("RAM free 4096/total 8192 MiB" in full)
        val compact = prompts[1]
        assertTrue("RAM free 2048/total 8192 MiB" in compact && "Android Vulkan GPU=" in compact &&
            "saved res=" in compact && "global res=" in compact && "FPS cap=0 (not measured)" in compact)
        assertFalse("Global RUN only:" in compact)
        assertTrue(prompts.all { "ShadowQuality=4" in it && "FPS 상한=0" in it })
        assertEquals(original,target.readText())
    }

    @Test fun emptyGraphicsAnalysisShowsFixedDiagnosticAndDoesNotOfferChanges() {
        val context=org.robolectric.RuntimeEnvironment.getApplication()
        val root=temp.newFolder("diagnostic-ui").canonicalFile
        root.resolve("graphics.ini").writeBytes(byteArrayOf(0xff.toByte()))
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    UniversalGraphicsAnalysis(context,root,null,"invalid",true,false,Dispatchers.Unconfined,
                        localAnalysis={ _,_ -> error("No graphics values must not invoke model") })
                }
            }
        }
        awaitText("그래픽 항목 0개")
        compose.onNodeWithTag("generic_graphics_prefix_status").assertTextContains("게임 식별 정보를 확인하지 못했어요.",substring=true)
        compose.onNodeWithTag("generic_graphics_unreadable").assertTextContains("설정 파일 1개",substring=true)
        compose.onNodeWithTag("generic_graphics_performance").assertIsNotEnabled()
    }

    @Test fun verifiedUserSettingsCanBeReviewedAppliedAndRestoredWithoutRuntimeChanges() =
        reviewUserSettings("user.settings")

    @Test fun dx12SettingsAreReviewedAsAnUnconfirmedCandidate() =
        reviewUserSettings("dx12user.settings")

    private fun reviewUserSettings(filename: String) {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val root = temp.newFolder("installation").canonicalFile
        val prefix = temp.newFolder("compatdata","456","pfx").canonicalFile
        val original = "[Rendering]\r\nBloom=true\r\n[Audio]\r\nVolume=4\r\n"
        val target = prefix.resolve("drive_c/users/steamuser/Documents/Example/$filename").apply {
            parentFile!!.mkdirs()
            writeText(original)
        }
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    UniversalGraphicsAnalysis(context,root,prefix,"456",true,false,Dispatchers.Unconfined,
                        localAnalysis = { _, observation ->
                            require("file=$filename (active unknown)" in observation)
                            val id = requireNotNull(Regex("(?m)^(\\d+): Rendering/Bloom=true ").find(observation)).groupValues[1]
                            """{"changes":[{"id":$id,"value":"false","reason":"블룸 효과 부하 감소 예상"}]}"""
                        })
                }
            }
        }
        awaitText("그래픽 항목 1개")
        awaitText("게임이 실제로 사용하는 파일은 미확인")
        compose.onNodeWithTag("generic_graphics_performance").performScrollTo().assertIsEnabled().performClick()
        awaitText("true → false")
        awaitText("Example/$filename · Rendering/Bloom")
        assertEquals(original,target.readText())
        compose.onNodeWithTag("generic_graphics_apply").performScrollTo().assertIsEnabled().performClick()
        awaitText("게임/실행 설정 저장 검증 완료")
        assertEquals(original.replace("Bloom=true","Bloom=false"),target.readText())
        awaitText("이전 AI 설정을 먼저 원복")
        compose.onNodeWithTag("generic_graphics_restore").performScrollTo().assertIsEnabled().performClick()
        awaitText("게임 설정 및 실행 설정 원복 완료")
        assertArrayEquals(original.toByteArray(),target.readBytes())
    }

    @Test fun dismissAndReopenDuringRecommendationKeepsTheSameUnappliedReview() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val root = temp.newFolder("reopen-review").canonicalFile
        val target = root.resolve("graphics.ini").apply { writeText("ShadowQuality=4") }
        val open = androidx.compose.runtime.mutableStateOf(true)
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val calls = java.util.concurrent.atomic.AtomicInteger()
        compose.setContent {
            DroidDeckTheme {
                if (open.value) Column(Modifier.verticalScroll(rememberScrollState())) {
                    UniversalGraphicsAnalysis(context,root,null,null,true,false,Dispatchers.Unconfined) { _, _ ->
                        calls.incrementAndGet()
                        entered.countDown()
                        check(release.await(10,java.util.concurrent.TimeUnit.SECONDS))
                        """{"changes":[{"id":1,"value":"2","reason":"그림자 부하 절감"}]}"""
                    }
                }
            }
        }
        awaitText("그래픽 항목 1개")
        compose.onNodeWithTag("generic_graphics_performance").performScrollTo().performClick()
        try {
            compose.waitUntil(10_000) { entered.count == 0L }
            compose.runOnIdle { open.value = false }
            compose.onNodeWithTag("generic_graphics_cancel").assertDoesNotExist()
            compose.runOnIdle { open.value = true }
            compose.onNodeWithTag("generic_graphics_cancel").assertIsEnabled()
            compose.onNodeWithTag("work_log").assertTextContains("AI 모델 준비",substring=true)
            compose.onNodeWithTag("generic_graphics_performance").assertIsNotEnabled()
        } finally { release.countDown() }
        awaitText("4 → 2")
        compose.runOnIdle { open.value = false }
        compose.waitForIdle()
        compose.runOnIdle { open.value = true }
        awaitText("4 → 2")
        compose.onNodeWithTag("generic_graphics_apply").assertIsEnabled()
        compose.onNodeWithTag("work_log").assertTextContains("적용 승인 대기",substring=true)
        assertEquals(1,calls.get())
        assertEquals("ShadowQuality=4",target.readText())
    }
    @Test fun staleRecommendationRechecksBackupWithoutClaimingPathFailureOrWriting() {
        val context=org.robolectric.RuntimeEnvironment.getApplication()
        val root=temp.newFolder("stale-apply-review").canonicalFile
        val target=root.resolve("graphics.ini").apply { writeText("ShadowQuality=4\n") }
        compose.setContent {
            DroidDeckTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    UniversalGraphicsAnalysis(context,root,null,"8872",true,false,Dispatchers.Unconfined) { _, observation ->
                        val id=requireNotNull(Regex("(?m)^(\\d+): ShadowQuality=4 ").find(observation)).groupValues[1]
                        """{"changes":[{"id":$id,"value":"2","reason":"그림자 부하 절감"}]}"""
                    }
                }
            }
        }
        awaitText("그래픽 항목 1개")
        compose.onNodeWithTag("generic_graphics_performance").performScrollTo().assertIsEnabled().performClick()
        awaitText("4 → 2")
        target.appendText("# external edit\n")
        compose.onNodeWithTag("generic_graphics_apply").performScrollTo().assertIsEnabled().performClick()
        awaitText("활성 백업 기록이 없어요")
        awaitText("GRAPHICS_STALE")
        compose.onNodeWithText("이전 설정 백업 경로를 확인할 수 없어 적용과 복원을 보류했어요.").assertDoesNotExist()
        compose.onNodeWithTag("generic_graphics_apply").assertIsNotEnabled()
        compose.onNodeWithText("설정 다시 분석").assertIsEnabled()
        assertEquals("ShadowQuality=4\n# external edit\n",target.readText())
        assertFalse(GraphicsOptimizationCoordinator.hasBackup(context,root,null,"8872"))
    }

}
