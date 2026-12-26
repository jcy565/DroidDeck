package com.droiddeck.launcher.files

import android.app.ActivityManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Robolectric records startForegroundService but does not dispatch it to the service. */
internal fun dispatchHanpaService() {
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
}
