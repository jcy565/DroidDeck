package com.droiddeck.launcher.files

import com.droiddeck.launcher.hud.FrameStats
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GraphicsFeedbackTest {
    @get:Rule val temp = TemporaryFolder()
    private val key by lazy { GraphicsTarget(temp.newFolder("private-game").canonicalFile,null,"123") }
    private val evidence = GraphicsRunEvidence(true,"1280x720",60,"GPU","Driver","auto","미지정","미지정","1920x1080")
    private val scan by lazy {
        key.root.resolve("video.ini").writeText("[Graphics]\nShadowQuality=4\n")
        GraphicsSnapshot(GraphicsInventory.PrefixResolution(null,GraphicsInventory.PrefixStatus.NO_MATCH),
            GraphicsInventory.inspect(key.root,null,key.gameId),emptyList(),evidence,false)
    }
    private var time = 1_000_000_000L
    private val book = GraphicsFeedback { time }
    private val output = GraphicsFeedback.Output("DXVK",1280,720,60000,1280 to 720,0f,true)
    private val end = GraphicsFeedback.Resources(2300,1)
    private fun play(id: String, fps: Int = 25, display: GraphicsFeedback.Output = output,
                     resources: GraphicsFeedback.Resources = end, seconds: Int = 41,
                     startResources: GraphicsFeedback.Resources = resources,
                     middleResources: GraphicsFeedback.Resources? = null) {
        book.arm(key,scan)
        val stats = FrameStats()
        val delta = 1_000_000_000L / fps
        var resourceReads = 0
        repeat(seconds * fps) {
            time += delta
            stats.add(delta,time)
            book.observe(GraphicsFeedback.Frame(id,"123",42,60,display,stats.count,time)) { when (resourceReads++) { 0 -> startResources; 2 -> middleResources ?: resources; else -> resources } }
        }
    }
    private fun accept() {
        book.recheck(key,scan)
        assertTrue(book.view(key,scan).confirm)
        book.confirm(key,scan)
    }
    @Test fun twoConfirmedWindowsUsePresentedFramesNotTheCapAndNeverChangeFiles() {
        play("a")
        book.confirm(key,scan)
        assertFalse(book.view(key,scan).text.contains("25.0"))
        accept()
        assertFalse(book.view(key,scan).text.contains("이전"))
        play("b",40)
        accept()
        val text = book.view(key,scan).text
        assertTrue(text,text.contains("이전 25.0 FPS") && text.contains("최근 40.0 FPS"))
        assertTrue(text.contains("+15.0 FPS"))
        assertFalse(text.contains("60.0 FPS") || text.contains("private"))
        assertFalse(book.view(key.copy(gameId="124"),scan).text.contains("25.0"))
        assertFalse(book.view(key.copy(root=temp.newFolder()),scan).text.contains("40.0"))
        assertEquals("[Graphics]\nShadowQuality=4\n",key.root.resolve("video.ini").readText())
    }
    @Test fun staleFileOrSettingsNeverReleaseAnObservation() {
        play("a")
        key.root.resolve("video.ini").appendText("; comment\n")
        val changed = scan.copy(report=GraphicsInventory.inspect(key.root,null,"123"))
        book.recheck(key,changed)
        book.recheck(key,scan)
        assertFalse(book.view(key,scan).confirm)
        play("b")
        book.recheck(key,scan.copy(evidence=evidence.copy(driver="Other")))
        assertFalse(book.view(key,scan).confirm)
        assertFalse(book.view(key,scan.copy(report=scan.report.copy(partial=true))).canArm)
        assertFalse(book.view(key,scan.copy(evidence=evidence.copy(cap=null))).canArm)
        assertFalse(book.view(key.copy(gameId=null),scan).canArm)
    }
    @Test fun gapsDuplicateSessionsAndIncompleteOrAbandonedRunsDoNotCompare() {
        play("a")
        accept()
        play("a",50)
        assertFalse(book.view(key,scan).confirm)
        play("b",seconds=38)
        book.recheck(key,scan)
        assertFalse(book.view(key,scan).confirm)
        play("c",seconds=20)
        book.observe(null) { error("lost focus") }
        assertFalse(book.collecting)
        play("d")
        book.discard(key)
        book.recheck(key,scan)
        assertFalse(book.view(key,scan).text.contains("이전"))
    }
    @Test fun differentOutputsHeatMemoryAndUnknownReadingsDoNotCompare() {
        play("a"); accept()
        play("b",display=output.copy(width=1600)); accept()
        assertFalse(book.view(key,scan).text.contains("이전"))
        play("c",resources=end.copy(thermal=3)); accept()
        play("d",resources=end.copy(thermal=3,freeMiB=3200)); accept()
        assertFalse(book.view(key,scan).text.contains("이전"))
        play("e",resources=end.copy(thermal=null)); accept()
        assertFalse(book.view(key,scan).text.contains("이전"))
    }
    @Test fun heatOrMemoryChangingDuringTheWindowCannotBeComparedEvenWhenEndMatches() {
        play("stable",resources=end.copy(thermal=2)); accept()
        play("warming",resources=end.copy(thermal=2),startResources=end.copy(thermal=0)); accept()
        val warm = book.view(key,scan).text
        assertTrue(warm,warm.contains("발열 단계 0→2") && warm.contains("비교하지 않아요"))
        assertFalse(warm.contains("이전"))
        play("stable-again",resources=end.copy(thermal=2)); accept()
        assertFalse(book.view(key,scan).text.contains("이전"))
        play("memory-drop",resources=end.copy(thermal=2),startResources=end.copy(thermal=2,freeMiB=3300)); accept()
        val memory = book.view(key,scan).text
        assertTrue(memory,memory.contains("3300→2300") && memory.contains("비교하지 않아요"))
        assertFalse(memory.contains("이전"))
        play("unknown-start",resources=end.copy(thermal=2),startResources=end.copy(thermal=null)); accept()
        assertFalse(book.view(key,scan).text.contains("이전"))
    }
    @Test fun intermediateThermalOrMemorySpikesAreNotHiddenByMatchingEndpoints() {
        play("first"); accept()
        play("heat-spike",middleResources=end.copy(thermal=3)); accept()
        val heat = book.view(key,scan).text
        assertTrue(heat,heat.contains("발열 단계 1→1") && heat.contains("발열 1–3") && heat.contains("비교하지 않아요"))
        assertFalse(heat.contains("이전"))
        play("memory-spike",middleResources=end.copy(freeMiB=1600)); accept()
        val memory = book.view(key,scan).text
        assertTrue(memory,memory.contains("2300→2300") && memory.contains("1600–2300") && memory.contains("비교하지 않아요"))
        play("unknown-mid",middleResources=end.copy(thermal=null)); accept()
        assertFalse(book.view(key,scan).text.contains("이전"))
        assertTrue(book.view(key,scan).text.contains("발열 미확인"))
    }

    @Test fun noGameFramesAndNoPostRunRescanNeverBecomeVerifiedHistory() {
        book.arm(key,scan)
        book.recheck(key,scan)
        assertTrue(book.view(key,scan).text.contains("측정 불완전"))
        play("a")
        book.recheck(key.copy(gameId="456"),scan)
        assertFalse(book.view(key,scan).confirm)
        assertFalse(book.view(key.copy(gameId="456"),scan).text.contains("25.0"))
        book.recheck(key,scan)
        time += 1801_000_000_000L
        book.confirm(key,scan)
        assertFalse(book.view(key,scan).text.contains("25.0"))
    }

    @Test fun identityChangesAndCounterDiscontinuitiesInvalidateWindow() {
        val base = GraphicsFeedback.Frame("a","123",42,60,output,1,time)
        for (bad in listOf(base.copy(game="456"),base.copy(session="b"),base.copy(pid=43),
            base.copy(cap=30),base.copy(count=0),base.copy(output=output.copy(engine="VKD3D")),base)) {
            book.arm(key,scan)
            book.observe(base.copy(time=time)) { error("early") }
            time += 100_000_000L
            book.observe(bad.copy(time=time,count=if (bad == base) 1 else if (bad.count == 0L) 0 else 2)) { error("early") }
            assertFalse(book.collecting)
        }
        book.arm(key,scan)
        time += 1801_000_000_000L
        assertTrue(book.view(key,scan).canArm)
    }
}
