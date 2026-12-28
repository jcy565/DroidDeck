package com.droiddeck.launcher.files

import android.app.ActivityManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Robolectric records startForegroundService but does not dispatch it to the service. */
internal fun dispatchHanpaService(key: HanpaTarget): GraphicsAnalysisService {
    val app = RuntimeEnvironment.getApplication()
    val jobs = HanpaJobs.jobs
    val id = requireNotNull(jobs.states.value[key]?.id) { "No Hanpa request for this fixture" }
    val task = requireNotNull(jobs.pending(id)) { "Hanpa request already dispatched" }
    val queue = shadowOf(app)
    try {
        assertEquals(key,task.key)
        val next = requireNotNull(queue.peekNextStartedService()) { "Missing foreground service intent" }
        assertEquals(GraphicsAnalysisService::class.java.name,next.component!!.className)
        assertEquals("Unexpected foreground service owner",id,next.action)
        val intent = requireNotNull(queue.nextStartedService)
        assertEquals(GraphicsAnalysisService::class.java.name,intent.component!!.className)
        assertEquals(id,intent.action)
        assertNotNull(jobs.pending(intent.action))
        org.junit.Assert.assertNull(intent.extras)
        val service = Robolectric.buildService(GraphicsAnalysisService::class.java).create().get()
        shadowOf(requireNotNull(service.getSystemService(ActivityManager::class.java))).setMemoryInfo(
            ActivityManager.MemoryInfo().apply {
                totalMem = 8L shl 30
                availMem = 3L shl 30
                threshold = 512L shl 20
            })
        service.onStartCommand(intent,0,1)
        assertNotNull("Service did not attach the requested worker",task.worker)
        return service
    } finally {
        // A failed assertion before dispatch must not strand this ticket when the looper is reset.
        if (jobs.pending(id) === task) HanpaJobs.failStart(app,task)
    }
}

/** Own only the service instances and tasks started by this UI test. */
internal class HanpaServiceFixture {
    private val started = mutableListOf<Pair<HanpaTask,GraphicsAnalysisService>>()

    fun dispatch(directory: java.io.File, expected: HanpaTarget? = null) {
        val jobs = HanpaJobs.jobs
        val task = jobs.states.value.values.mapNotNull { jobs.pending(it.id) }
            .singleOrNull { it.key.root.canonicalFile.startsWith(directory.canonicalFile) }
        if (task == null) {
            val next = shadowOf(RuntimeEnvironment.getApplication()).peekNextStartedService()
            val model = ModelDownloads.foreground.pending(next?.action)
            error("No pending Hanpa in this fixture. Queued model action=${model?.action}, intent=${next != null}")
        }
        try {
            if (expected != null) assertEquals(expected,task.key)
            started += task to dispatchHanpaService(task.key)
        } finally {
            if (jobs.pending(task.id) === task) HanpaJobs.failStart(RuntimeEnvironment.getApplication(),task)
        }
    }

    fun close(directory: java.io.File) {
        // A UI assertion can also abort between the click and runOnIdle.
        val jobs = HanpaJobs.jobs
        val missed = jobs.states.value.values.mapNotNull { jobs.pending(it.id) }
            .filter { it.key.root.canonicalFile.startsWith(directory.canonicalFile) }
        missed.forEach { HanpaJobs.failStart(RuntimeEnvironment.getApplication(),it) }
        started.forEach { (_,service) -> service.onDestroy() }
        for ((task,_) in started) {
            val worker = requireNotNull(task.worker)
            worker.join(10_000)
            org.junit.Assert.assertFalse("Hanpa worker did not exit",worker.isAlive)
            org.junit.Assert.assertNotEquals(task.id,jobs.states.value[task.key]?.id)
        }
        assertEquals("Undispatched Hanpa request at teardown",0,missed.size)
    }
}

// A graphics dialog can request a scan even when the test only exercises manual
// settings. Robolectric clears the intent queue and looper between tests, but
// the shared AI reservation survives. Run the real watchdog before that reset.
internal fun finishUndeliveredGraphicsScan(directory: java.io.File) {
    val jobs = GraphicsJobs.jobs
    for ((key, state) in jobs.states.value) {
        if (!key.root.canonicalFile.startsWith(directory.canonicalFile)) continue
        if (state.id != null) {
            assertNotNull(jobs.pending(state.id))
            val intent = requireNotNull(shadowOf(RuntimeEnvironment.getApplication()).nextStartedService)
            assertEquals(GraphicsAnalysisService::class.java.name, intent.component!!.className)
            assertEquals(state.id, intent.action)
            shadowOf(android.os.Looper.getMainLooper()).idleFor(16, java.util.concurrent.TimeUnit.SECONDS)
            val finished = jobs.states.value.getValue(key)
            org.junit.Assert.assertNull(finished.id)
            assertEquals(GraphicsJobs.START_FAILED, finished.message)
        }
        jobs.forget(key)
    }
}

/** Dispatch the real service for reviewed-file batches, without a test-only execution path. */
internal class ReviewBatchServiceFixture {
    private val started = mutableListOf<Pair<ReviewBatchTask,GraphicsAnalysisService>>()

    fun dispatch(directory: java.io.File) {
        val app = RuntimeEnvironment.getApplication()
        val jobs = ReviewBatchJobs.jobs
        val task = jobs.states.value.values.mapNotNull { jobs.pending(it.id) }
            .single { it.key.root.canonicalFile.startsWith(directory.canonicalFile) }
        try {
            val intent = requireNotNull(shadowOf(app).nextStartedService)
            assertEquals(GraphicsAnalysisService::class.java.name,intent.component!!.className)
            assertEquals(task.id,intent.action)
            org.junit.Assert.assertNull(intent.extras)
            val service = Robolectric.buildService(GraphicsAnalysisService::class.java).create().get()
            shadowOf(requireNotNull(service.getSystemService(ActivityManager::class.java))).setMemoryInfo(
                ActivityManager.MemoryInfo().apply {
                    totalMem = 8L shl 30
                    availMem = 3L shl 30
                    threshold = 512L shl 20
                })
            service.onStartCommand(intent,0,1)
            assertNotNull("Service did not attach the review batch worker",task.worker)
            started += task to service
        } finally {
            if (jobs.pending(task.id) === task) ReviewBatchJobs.failStart(app,task)
        }
    }

    fun close(directory: java.io.File) {
        val app = RuntimeEnvironment.getApplication()
        val jobs = ReviewBatchJobs.jobs
        val missed = jobs.states.value.values.mapNotNull { jobs.pending(it.id) }
            .filter { it.key.root.canonicalFile.startsWith(directory.canonicalFile) }
        missed.forEach { ReviewBatchJobs.failStart(app,it) }
        started.forEach { (_,service) -> service.onDestroy() }
        started.forEach { (task,_) ->
            val thread = requireNotNull(task.worker)
            thread.join(10_000)
            org.junit.Assert.assertFalse("Review batch worker did not exit",thread.isAlive)
            org.junit.Assert.assertNotEquals(task.id,jobs.states.value[task.key]?.id)
        }
        jobs.states.value.keys.filter { it.root.canonicalFile.startsWith(directory.canonicalFile) }
            .forEach { ReviewBatchJobs.dismiss(app,it) }
        assertEquals("Undispatched review batch request at teardown",0,missed.size)
    }
}
