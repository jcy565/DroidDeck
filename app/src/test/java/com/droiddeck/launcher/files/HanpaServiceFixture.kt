package com.droiddeck.launcher.files

import android.app.ActivityManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Robolectric records startForegroundService but does not dispatch it to the service. */
internal fun dispatchHanpaService(): GraphicsAnalysisService {
    val app = RuntimeEnvironment.getApplication()
    val intent = requireNotNull(shadowOf(app).nextStartedService)
    assertEquals(GraphicsAnalysisService::class.java.name, intent.component!!.className)
    assertNotNull(HanpaJobs.jobs.pending(intent.action))
    val service = Robolectric.buildService(GraphicsAnalysisService::class.java).create().get()
    shadowOf(requireNotNull(service.getSystemService(ActivityManager::class.java))).setMemoryInfo(
        ActivityManager.MemoryInfo().apply {
            totalMem = 8L shl 30
            availMem = 3L shl 30
            threshold = 512L shl 20
        })
    service.onStartCommand(intent,0,1)
    return service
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
