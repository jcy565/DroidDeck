package com.droiddeck.launcher.files

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=android.app.Application::class)
class GraphicsBackupRecoveryTest {
    @get:Rule val temp = TemporaryFolder()
    private val app get() = RuntimeEnvironment.getApplication()
    private val root by lazy { temp.newFolder("game").canonicalFile }
    private val prefix by lazy { temp.newFolder("compatdata","501","pfx").canonicalFile }
    private val key by lazy { GraphicsTarget(root,prefix,"501") }
    private val history by lazy { File(app.noBackupFilesDir,"graphics-ai-"+KoreanProperties.digest(root.canonicalPath)) }

    private fun review(previous: GraphicsSnapshot? = null, goal: GraphicsGoal? = null): GraphicsReview {
        assertNull(GraphicsJobs.start(app,key,true,previous,goal,{ _,_ -> error("no inference") },fastProfile=true))
        val state = runBlocking { withTimeout(10000) {
            GraphicsJobs.jobs.states.first { key in it && it[key]?.id == null }.getValue(key)
        } }
        assertNotEquals(state.message,WorkStage.FAILED,state.log?.entries?.last()?.stage)
        return requireNotNull(state.result)
    }

    private fun apply(review: GraphicsReview) {
        val scan = review.snapshot
        GraphicsOptimizationCoordinator.apply(app,root,prefix,key.gameId,scan.report,scan.runtime,
            requireNotNull(review.changes),scan.evidence)
    }

    @Test fun disconnectedScopeKeepsEightFilesAndTwelveFieldsReviewableThroughRecovery() {
        val user = prefix.resolve("drive_c/users/steamuser")
        val docs = user.resolve("Documents/Example").apply { mkdirs() }
        val local = user.resolve("AppData/Local").apply { mkdirs() }
        val old = local.resolve("video.ini").apply { writeText("ShadowQuality=4\r\n") }
        val initial = review().snapshot
        val shadow = initial.report.fields.single()
        UniversalGraphicsChanges.apply(app.noBackupFilesDir,root,prefix,key.gameId,initial.report,
            listOf(GraphicsInventory.Recommendation(shadow,"2","그림자 부하 감소")))
        val folder = ContentTransactions.records(history,local).single()
        val bytes = folder.resolve("0.bak").readBytes()
        val disconnected = temp.root.resolve("detached")
        assertTrue(local.renameTo(disconnected))
        val sources = (1..8).associate { n ->
            val file = when (n) {
                1 -> docs.resolve("user.settings")
                2 -> docs.resolve("dx12user.settings")
                else -> root.resolve("graphics$n.ini")
            }
            val text = when {
                n <= 2 -> "[Rendering]\nBloom=true\n"
                n == 6 -> "ShadowQuality=0\nMotionBlur=true\n"
                n <= 5 -> "ShadowQuality=4\nMotionBlur=true\n"
                else -> "VSync=true\n"
            }
            file.writeText(text)
            file to text
        }
        val blocked = review().snapshot
        assertNull(blocked.backup)
        assertEquals(GraphicsBackupIssue.LOCATION,blocked.backupIssue)
        assertTrue(blocked.report.prefixVerified)
        assertEquals(8,blocked.report.examined)
        assertEquals(12,blocked.report.fields.size)
        for (goal in GraphicsGoal.entries) {
            val result = review(blocked,goal)
            assertEquals(blocked.report.fields,result.coverage!!.map { it.field }.filter { it in blocked.report.fields })
            assertFalse(result.changes.isNullOrEmpty())
            assertTrue(runCatching { apply(result) }.isFailure)
        }
        assertTrue(runCatching { GraphicsOptimizationCoordinator.restore(app,root,prefix,key.gameId) }.isFailure)
        sources.forEach { (file,text) -> assertEquals(text,file.readText()) }
        assertArrayEquals(bytes,folder.resolve("0.bak").readBytes())
        assertFalse(folder.resolve("restored").exists())
        assertTrue(disconnected.renameTo(local))
        val present = review().snapshot
        assertEquals(true,present.backup)
        val readOnly = review(present,GraphicsGoal.PERFORMANCE)
        assertTrue(runCatching { apply(readOnly) }.isFailure)
        GraphicsOptimizationCoordinator.restore(app,root,prefix,key.gameId)
        assertArrayEquals(bytes,old.readBytes())
        val clear = review().snapshot
        assertEquals(false,clear.backup)
        val approved = review(clear,GraphicsGoal.PERFORMANCE)
        apply(approved)
        assertTrue(sources.any { (file,text) -> file.readText() != text })
        GraphicsOptimizationCoordinator.restore(app,root,prefix,key.gameId)
        sources.forEach { (file,text) -> assertEquals(text,file.readText()) }
        assertArrayEquals(bytes,old.readBytes())
    }

    @Test fun foregroundFastRecommendationDoesNotNeedAModelOrWritableJournal() {
        val file = root.resolve("graphics.ini").apply { writeText("ShadowQuality=4\n") }
        val clear = review().snapshot
        val inaccessible = history.apply { writeText("private fixture") }
        val jobs = GraphicsJobs.jobs
        val controller = org.robolectric.Robolectric.buildService(GraphicsAnalysisService::class.java).create()
        try {
            assertNull(GraphicsJobs.start(app,key,true,clear,GraphicsGoal.PERFORMANCE,null,fastProfile=true))
            val id = requireNotNull(jobs.states.value[key]?.id)
            val queue = org.robolectric.Shadows.shadowOf(app)
            assertEquals(id,queue.peekNextStartedService()?.action)
            val intent = requireNotNull(queue.nextStartedService)
            assertEquals(GraphicsAnalysisService::class.java.name,intent.component?.className)
            val service = controller.get()
            val manager = requireNotNull(service.getSystemService(android.app.ActivityManager::class.java))
            org.robolectric.Shadows.shadowOf(manager).setMemoryInfo(android.app.ActivityManager.MemoryInfo().apply {
                totalMem = 8L shl 30
                availMem = 3L shl 30
                threshold = 512L shl 20
            })
            service.onStartCommand(intent,0,1)
            val state = runBlocking { withTimeout(10000) {
                jobs.states.first { key in it && it[key]?.id == null }.getValue(key)
            } }
            val result = requireNotNull(state.result)
            assertEquals(GraphicsBackupIssue.STORAGE,result.snapshot.backupIssue)
            assertTrue(result.changes.orEmpty().any { it.field.key == "ShadowQuality" })
            val stages = requireNotNull(state.log).entries.map { it.stage }
            assertFalse(WorkStage.LOAD in stages)
            assertEquals(WorkStage.DONE,stages.last())
            assertTrue(runCatching { apply(result) }.isFailure)
            assertEquals("private fixture",inaccessible.readText())
            assertEquals("ShadowQuality=4\n",file.readText())
        } finally {
            jobs.pending(jobs.states.value[key]?.id)?.let { GraphicsJobs.failStart(app,it) }
            controller.destroy()
            jobs.forget(key)
        }
    }

    @Test fun incompleteRecordOrInvalidMarkerIsNeverAbsence() {
        val target = root.resolve("graphics.ini").apply { writeText("ShadowQuality=4\n") }
        val clear = review().snapshot
        val folder = ContentTransactions.history(history,root).resolve("change-interrupted").apply { mkdirs() }
        val copy = folder.resolve("0.bak").apply { writeText("private") }
        val blocked = review(clear,GraphicsGoal.PERFORMANCE)
        assertEquals(GraphicsBackupIssue.JOURNAL,blocked.snapshot.backupIssue)
        assertTrue(runCatching { apply(blocked) }.isFailure)
        folder.resolve("record").writeText("{}")
        folder.resolve("restored").writeBytes(byteArrayOf(0))
        assertNull(review().snapshot.backup)
        assertEquals("private",copy.readText())
        assertEquals("ShadowQuality=4\n",target.readText())
    }

    @Test fun trustedParentAliasIsResolvedButLinkedHistoryAndAmbiguousPrefixAreRejected() {
        val base = temp.newFolder("anchor")
        val alias = temp.root.resolve("alias")
        Files.createSymbolicLink(alias.toPath(),base.toPath())
        val privateBase = base.resolve("no_backup").apply { mkdir() }
        val viaAlias = alias.resolve("no_backup")
        val storage = privateBase.resolve(history.name).apply { mkdir() }
        assertFalse(UniversalGraphicsChanges.hasBackup(viaAlias,root,prefix,key.gameId))
        val foreign = temp.newFolder("outside")
        Files.createSymbolicLink(ContentTransactions.history(storage,root).toPath(),foreign.toPath())
        assertTrue(runCatching { UniversalGraphicsChanges.hasBackup(viaAlias,root,prefix,key.gameId) }.isFailure)
        val ambiguous = GraphicsInventory.PrefixResolution(null,GraphicsInventory.PrefixStatus.AMBIGUOUS)
        assertEquals(GraphicsBackupIssue.PREFIX,
            GraphicsOptimizationCoordinator.inspectBackup(app,root,ambiguous,key.gameId,null).issue)
        assertTrue(foreign.listFiles()!!.isEmpty())
    }

    @Test fun runtimeReceiptAndPostApplyEditsRequireSeparateValidation() {
        val file = root.resolve("graphics.ini").apply { writeText("ShadowQuality=4\n") }
        val plan = review(review().snapshot,GraphicsGoal.PERFORMANCE)
        apply(plan)
        val after = file.readBytes()
        file.appendText("; external\n")
        assertEquals(GraphicsBackupIssue.TARGET,review().snapshot.backupIssue)
        assertTrue(runCatching { GraphicsOptimizationCoordinator.restore(app,root,prefix,key.gameId) }.isFailure)
        file.writeBytes(after)
        val receipt = File(app.noBackupFilesDir,"graphics-runtime-"+KoreanProperties.digest(root.canonicalPath+"|501"))
        receipt.writeText("{}")
        assertEquals(GraphicsBackupIssue.RUNTIME,review().snapshot.backupIssue)
        assertTrue(runCatching { GraphicsOptimizationCoordinator.restore(app,root,prefix,key.gameId) }.isFailure)
        assertArrayEquals(after,file.readBytes())
        assertEquals("{}",receipt.readText())
    }
}
