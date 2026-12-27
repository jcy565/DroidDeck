package com.droiddeck.launcher.files

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.robolectric.RuntimeEnvironment
import android.app.ActivityManager
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class GraphicsJobTest {
    @get:Rule val temp = TemporaryFolder()
    private val app get() = RuntimeEnvironment.getApplication()
    private val proposal = """{"changes":[{"id":1,"value":"2","reason":"그림자 부하 절감"}]}"""

    private fun finished(key: GraphicsTarget) = runBlocking {
        withTimeout(10_000) { GraphicsJobs.jobs.states.first { it[key]?.id == null && key in it }.getValue(key) }
    }

    @Test fun measurementPreparationRescansAndRejectsChangedOriginalBeforeArming() {
        val key = GraphicsTarget(temp.newFolder().canonicalFile,null,"123")
        val file = key.root.resolve("graphics.ini").apply { writeText("ShadowQuality=4\n") }
        val noInference: (String,String) -> String = { _,_ -> error("measurement must not call a model") }
        assertNull(GraphicsJobs.start(app,key,true,null,null,noInference))
        val before = requireNotNull(finished(key).result).snapshot
        file.writeText("ShadowQuality=2\n")
        assertNull(GraphicsJobs.start(app,key,true,before,null,noInference,fastProfile=true,measure=true))
        assertTrue(finished(key).message.contains("GRAPHICS_STALE"))
        assertFalse(GraphicsFeedback.local.view(key,before).pending)
        assertEquals("ShadowQuality=2\n",file.readText())
    }

    @Test fun onlyMeasuredProgressKeepsRecommendationAliveBeyondScanLimit() {
        fun seconds(s: Long) = s * 1_000_000_000L
        var log = WorkLog("job").record(WorkStage.PREPARE,now = 0)
        fun stop(elapsed: Long, now: Long = elapsed) = GraphicsJobs.stopReason(
            false,false,10,1,elapsed * 1000,log,seconds(now))
        assertNotNull(stop(300))
        log = log.record(WorkStage.LOAD,now = seconds(100))
            .record(WorkStage.LOAD,35,now = seconds(190))
            .record(WorkStage.PROMPT,32,now = seconds(300))
        assertNull(stop(310))
        log = log.record(WorkStage.PROMPT,32,now = seconds(400))
            .record(WorkStage.PROMPT,16,now = seconds(450))
        assertNull(stop(509))
        assertTrue(requireNotNull(stop(510)).contains(WorkStage.PROMPT.label))
        log = log.record(WorkStage.GENERATE,1,now = seconds(450))
            .record(WorkStage.GENERATE,5,now = seconds(600))
        assertNull(stop(729))
        assertNotNull(stop(730))
        assertNotNull(stop(930,601))
        assertEquals(GraphicsJobs.CANCELLED,GraphicsJobs.stopReason(true,false,10,1,600000,log,seconds(601)))
        assertEquals(GraphicsJobs.MEMORY,GraphicsJobs.stopReason(false,true,10,1,600000,log,seconds(601)))
    }

    @Test fun foregroundMonitorRejectsPressureAndGameLaunchButAllowsHealthyBackgroundWork() {
        assertNull(GraphicsJobs.stopReason(false,false,2_000_000_000,500_000_000,299_999))
        assertEquals(GraphicsJobs.MEMORY,GraphicsJobs.stopReason(false,true,2_000_000_000,500_000_000,0))
        assertEquals(GraphicsJobs.MEMORY,GraphicsJobs.stopReason(false,false,500_000_000,500_000_000,0))
        assertEquals(GraphicsJobs.CANCELLED,GraphicsJobs.stopReason(true,false,2_000_000_000,500_000_000,0))
        assertNotNull(GraphicsJobs.stopReason(false,false,2_000_000_000,500_000_000,300_000))
    }

    @Test fun serviceStopsBeforeInferenceUnderMemoryPressureAndLeavesSettingsIntact() {
        val key = GraphicsTarget(temp.newFolder().canonicalFile,null,null)
        val file = key.root.resolve("graphics.ini").apply { writeText("ShadowQuality=4\r\n") }
        val original = file.readBytes()
        assertNull(GraphicsJobs.start(app,key,true,null,null) { _,_ -> error("scan only") })
        val before = requireNotNull(finished(key).result).snapshot
        assertNull(GraphicsJobs.start(app,key,true,before,GraphicsGoal.PERFORMANCE,null))
        val intent = requireNotNull(shadowOf(app).nextStartedService)
        assertEquals(GraphicsAnalysisService::class.java.name,intent.component!!.className)
        assertEquals(GraphicsJobs.jobs.states.value.getValue(key).id,intent.action)
        val controller = Robolectric.buildService(GraphicsAnalysisService::class.java).create()
        val service = controller.get()
        try {
            shadowOf(requireNotNull(service.getSystemService(ActivityManager::class.java))).setMemoryInfo(
                ActivityManager.MemoryInfo().apply { lowMemory = true })
            service.onStartCommand(intent,0,1)
            val stopped = finished(key)
            assertEquals(GraphicsJobs.MEMORY,stopped.message)
            assertEquals(WorkStage.CANCELLED,stopped.log!!.entries.last().stage)
            assertFalse(stopped.log.entries.any { it.stage == WorkStage.LOAD })
            assertArrayEquals(original,file.readBytes())
        } finally {
            controller.destroy()
            GraphicsJobs.jobs.forget(key)
        }
    }

    @Test fun detachedAnalysisReturnsAReviewOnlyAndApplyStillChecksDigest() {
        val key = GraphicsTarget(temp.newFolder().canonicalFile,null,null)
        val file = key.root.resolve("graphics.ini").apply { writeText("ShadowQuality=4 ; shadow\r\n") }
        val original = file.readBytes()
        val calls = AtomicInteger()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val model = { _: String, prompt: String ->
            require("ShadowQuality=4" in prompt)
            calls.incrementAndGet()
            entered.countDown()
            check(release.await(5,TimeUnit.SECONDS))
            proposal
        }
        assertNotNull(GraphicsJobs.start(app,key,false,null,null,model))
        assertNull(GraphicsJobs.start(app,key,true,null,null,model))
        val before = requireNotNull(finished(key).result).snapshot
        assertEquals(0,calls.get())
        fun recommend() = GraphicsJobs.start(app,key,true,before,GraphicsGoal.PERFORMANCE,model)
        assertNull(recommend())
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            assertNotNull(recommend())
            assertArrayEquals(original,file.readBytes())
        } finally { release.countDown() }
        val review = requireNotNull(finished(key).result)
        val history = requireNotNull(finished(key).log)
        assertEquals(listOf(WorkStage.QUEUED,WorkStage.READ,WorkStage.FILES,WorkStage.RUNTIME,
            WorkStage.PREPARE,WorkStage.VALIDATE,WorkStage.REVIEW),history.entries.map { it.stage })
        assertEquals(before.report.examined.toLong(),history.entries.single { it.stage == WorkStage.FILES }.count)
        val changes = requireNotNull(review.changes)
        assertEquals("2",changes.single().proposed)
        assertEquals(1,calls.get())
        assertArrayEquals(original,file.readBytes())
        fun applyReview() = GraphicsOptimizationCoordinator.apply(app,key.root,null,null,before.report,
            before.runtime,changes,before.evidence)
        file.appendText("; unrelated edit")
        val stale = assertThrows(com.droiddeck.launcher.session.AppEventLog.ModelFailure::class.java) { applyReview() }
        assertEquals(com.droiddeck.launcher.session.AppEventLog.Hint.GRAPHICS_STALE,com.droiddeck.launcher.session.AppEventLog.hint(stale))
        assertTrue(stale.cause is IllegalArgumentException)
        assertArrayEquals(original + "; unrelated edit".toByteArray(),file.readBytes())
        file.writeBytes(original)
        applyReview()
        assertEquals("ShadowQuality=2 ; shadow\r\n",file.readText())
        GraphicsOptimizationCoordinator.restore(app,key.root,null,null)
        assertArrayEquals(original,file.readBytes())
        GraphicsJobs.jobs.forget(key)
    }

    @Test fun verifiedPrefixAndInstallationKeepTwelveObservedValuesAcrossEightFiles() {
        val root = temp.newFolder().canonicalFile
        val prefix = temp.newFolder("compatdata","6543","pfx").canonicalFile
        val docs = prefix.resolve("drive_c/users/steamuser/Documents/Example").apply { mkdirs() }
        val files = (1..8).associate { index ->
            val dir = if (index <= 4) docs else root
            val text = if (index <= 4) "Bloom=true\nMotionBlur=on\n" else "VSync=true\n"
            dir.resolve("graphics$index.ini").apply { writeText(text) } to text
        }
        val key = GraphicsTarget(root,prefix,"6543")
        assertNull(GraphicsJobs.start(app,key,true,null,null) { _,_ -> error("unexpected model call") })
        val before = requireNotNull(finished(key).result).snapshot
        assertTrue(before.report.prefixVerified)
        assertEquals(8,before.report.examined)
        assertEquals(12,before.report.fields.size)
        val bloom = before.report.fields.first { it.key == "Bloom" }
        assertNull(GraphicsJobs.start(app,key,true,before,GraphicsGoal.PERFORMANCE) { _,prompt ->
            require("${bloom.id}: Bloom=true " in prompt)
            """{"changes":[{"id":${bloom.id},"value":"false","reason":"블룸 효과 부하 감소 예상"}]}"""
        })
        val review = requireNotNull(finished(key).result)
        val history = requireNotNull(finished(key).log)
        assertEquals(listOf(WorkStage.QUEUED,WorkStage.READ,WorkStage.FILES,WorkStage.RUNTIME,
            WorkStage.PREPARE,WorkStage.VALIDATE,WorkStage.REVIEW),history.entries.map { it.stage })
        assertEquals(before.report.examined.toLong(),history.entries.single { it.stage == WorkStage.FILES }.count)
        assertEquals(bloom,requireNotNull(review.changes).single().field)
        files.forEach { (file,text) -> assertEquals(text,file.readText()) }
        GraphicsJobs.jobs.forget(key)
    }

    @Test fun cancelledRecommendationDropsLateOutputAndLeavesFilesAlone() {
        val key = GraphicsTarget(temp.newFolder().canonicalFile,null,null)
        val file = key.root.resolve("video.ini").apply { writeText("ShadowQuality=4") }
        assertNull(GraphicsJobs.start(app,key,true,null,null) { _,_ -> error("unexpected inference") })
        val before = requireNotNull(finished(key).result).snapshot
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        assertNull(GraphicsJobs.start(app,key,true,before,GraphicsGoal.PERFORMANCE) { _,_ ->
            entered.countDown()
            check(release.await(5,TimeUnit.SECONDS))
            proposal
        })
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            val id = requireNotNull(GraphicsJobs.jobs.states.value[key]?.id)
            CancelGraphicsReceiver().onReceive(app,android.content.Intent("old-notification"))
            assertFalse(GraphicsJobs.jobs.states.value.getValue(key).stopping)
            CancelGraphicsReceiver().onReceive(app,android.content.Intent(id))
        } finally { release.countDown() }
        val state = finished(key)
        assertEquals(GraphicsJobs.CANCELLED,state.message)
        assertEquals(WorkStage.CANCELLED,state.log?.entries?.last()?.stage)
        assertNull(state.result?.changes)
        assertEquals("ShadowQuality=4",file.readText())
        GraphicsJobs.jobs.forget(key)
    }
    @Test fun hybridLocalAllocationFailurePreservesRankedBaselineAndTypedDiagnostic() {
        val key = GraphicsTarget(temp.newFolder("hybrid-local-memory").canonicalFile,null,null)
        val file = key.root.resolve("graphics.ini").apply {
            writeText(listOf("ShadowQuality","TextureQuality","EffectsQuality","PostProcessQuality",
                "FoliageQuality","ViewDistanceQuality","AntiAliasingQuality","ReflectionQuality","GraphicsQuality")
                .joinToString("\n") { "$it=4" })
        }
        val original = file.readBytes()
        val calls = AtomicInteger()
        val code = "DD-GRAPHICS-GRAPHICS_RECOMMEND-MEMORY"
        try {
            val oom: (String,String) -> String = { _,_ ->
                calls.incrementAndGet()
                throw OutOfMemoryError("PRIVATE_GAME_PATH")
            }
            assertNull(GraphicsJobs.start(app,key,true,null,null,oom))
            val before = requireNotNull(finished(key).result).snapshot
            assertNull(GraphicsJobs.start(app,key,true,before,GraphicsGoal.PERFORMANCE,oom,
                fastProfile=false,hybrid=true))
            val state = finished(key)
            val review = requireNotNull(state.result)
            assertTrue(review.aiFallback)
            assertEquals(0,review.aiReviewed)
            assertEquals(1,calls.get())
            assertTrue(state.message.contains(code))
            assertFalse(state.message.contains("PRIVATE_GAME_PATH"))
            assertFalse(state.message.contains("WORKER_LOW_MEMORY"))
            assertEquals(before.report.fields.size,requireNotNull(review.coverage).size)
            assertTrue(requireNotNull(review.changes).size > 6)
            val log = requireNotNull(com.droiddeck.launcher.session.AppEventLog.read(app))
            assertTrue(log.contains(code))
            assertFalse(log.contains("PRIVATE_GAME_PATH"))
            assertArrayEquals(original,file.readBytes())
        } finally { GraphicsJobs.jobs.forget(key) }
    }

    @Test fun hybridDetailedReviewKeepsFullBaselineWhenModelReturnsInvalidPlan() {
        val key=GraphicsTarget(temp.newFolder("hybrid-fallback").canonicalFile,null,null)
        val file=key.root.resolve("graphics.ini").apply {
            writeText(listOf("ShadowQuality","TextureQuality","EffectsQuality","PostProcessQuality",
                "FoliageQuality","ViewDistanceQuality","AntiAliasingQuality","ReflectionQuality","GraphicsQuality")
                .joinToString("\n") { "$it=4" })
        }
        val original=file.readText()
        try {
            assertNull(GraphicsJobs.start(app,key,true,null,null) { _,_ -> error("unexpected model call") })
            val before=requireNotNull(finished(key).result).snapshot
            val calls=AtomicInteger()
            val invalid: (String,String)->String={ _,prompt ->
                assertTrue(prompt.contains("Quality=4"))
                calls.incrementAndGet()
                """{"changes":[{"id":999,"value":"999","reason":"invalid"}]}"""
            }
            assertNull(GraphicsJobs.start(app,key,true,before,GraphicsGoal.PERFORMANCE,invalid,
                fastProfile=false,hybrid=true))
            val state=finished(key)
            val review=requireNotNull(state.result)
            assertEquals(1,calls.get())
            assertTrue(review.aiFallback)
            assertEquals(0,review.aiReviewed)
            assertTrue(state.message.contains("AI 보완 실패"))
            assertEquals(before.report.fields.size,requireNotNull(review.coverage).size)
            assertTrue(requireNotNull(review.changes).size>6)
            assertEquals(original,file.readText())
        } finally { GraphicsJobs.jobs.forget(key) }
    }

}
