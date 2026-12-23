package com.droiddeck.launcher.update

import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.droiddeck.launcher.BuildConfig
import com.droiddeck.launcher.UpdatesMenu
import com.droiddeck.launcher.ui.PreviewDownloadButton
import com.droiddeck.launcher.ui.UpdateTransferControls
import com.droiddeck.launcher.ui.UpdatesActions
import com.droiddeck.launcher.ui.createRobolectricComposeRule
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class UpdateDownloadServiceTest {
    @get:Rule val compose = createRobolectricComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()

    private fun launch(task: UpdateTransfer.Task) {
        val intent = requireNotNull(shadowOf(app).nextStartedService)
        assertEquals(task.id, intent.action)
        assertEquals(UpdateDownloadService::class.java.name, intent.component!!.className)
        val service = Robolectric.buildService(UpdateDownloadService::class.java).create().get()
        service.onStartCommand(intent,0,1)
    }

    private fun drain(task: UpdateTransfer.Task) {
        val thread = requireNotNull(task.worker)
        thread.join(5000)
        assertFalse(thread.isAlive)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun leaveAndReopenWhileDownloadingThenReviewOnlyAfterVerification() {
        val first = Robolectric.buildActivity(Activity::class.java).setup()
        val menu = UpdatesMenu(first.get(), Handler(Looper.getMainLooper()))
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val offer = PreviewSource.Offer("a".repeat(40),1,2,3,BuildConfig.VERSION_CODE+1,123,"b".repeat(64))
        val dir = File(app.cacheDir,"ai-local-update").apply { mkdirs() }
        val file = File(dir,"transfer-test.apk")
        val task = UpdateTransfer.Task { _, progress ->
            progress(50)
            started.countDown()
            check(finish.await(20,TimeUnit.SECONDS))
            file.writeText("fixture")
            UpdateTransfer.Ready(file,offer.sha,offer.code,"c".repeat(64),offer)
        }
        compose.setContent {
            Column {
                PreviewDownloadButton(!UpdateTransfer.state.busy,offer.artifact,UpdatesActions(onLocalPreview = { id, uri ->
                    assertEquals(offer.artifact,id)
                    assertNull(uri)
                    UpdateTransfer.enqueue(app,task)
                }))
                UpdateTransferControls(menu.state(),menu.actions(),false)
            }
        }
        compose.onNodeWithText("백그라운드 다운로드").performClick()
        launch(task)
        try {
            assertTrue(started.await(5,TimeUnit.SECONDS))
            compose.waitForIdle()
            compose.onNodeWithText("기기 인증 후 서명").assertDoesNotExist()
            menu.unregister()
            first.pause().stop().destroy()
            val reopened = UpdatesMenu(Robolectric.buildActivity(Activity::class.java).setup().get(), Handler(Looper.getMainLooper()))
            assertEquals(50,reopened.state().percent)
            assertNull(reopened.state().readyAction)
            UpdateTransfer.enqueue(app,UpdateTransfer.Task { _, _ -> error("duplicate") })
            CancelUpdateReceiver().onReceive(app,Intent("stale"))
            assertSame(task,UpdateTransfer.current(task.id))
            assertFalse(task.cancelled)
            val manager = requireNotNull(app.getSystemService(NotificationManager::class.java))
            assertTrue(manager.activeNotifications.any { it.notification.channelId == "apk-transfer" })
        } finally { finish.countDown() }
        drain(task)
        compose.onNodeWithText("기기 인증 후 서명").assertExists()
        val raw = app.getSharedPreferences("update-transfer-v1",0).getString("pending",null)!!
        assertEquals(UpdateTransfer.state.ready,UpdateTransfer.Ready.decode(app,raw))
        assertTrue(runCatching { UpdateTransfer.Ready.decode(app,raw.replace(file.name,"../signed.apk")) }.isFailure)
        menu.actions().onDiscardTransfer("stale")
        assertTrue(file.exists())
        compose.onNodeWithText("다운로드 대기 해제").performClick()
        assertFalse(file.exists())
        assertFalse(UpdateTransfer.state.busy)
    }

    @Test fun notificationCancellationAndFailedRetryNeverBecomeSignable() {
        val started = CountDownLatch(1)
        val gate = CountDownLatch(1)
        val task = UpdateTransfer.Task { _, progress ->
            started.countDown()
            gate.await(5,TimeUnit.SECONDS)
            progress(100)
            error("cancel must abort")
        }
        UpdateTransfer.enqueue(app,task)
        launch(task)
        assertTrue(started.await(5,TimeUnit.SECONDS))
        CancelUpdateReceiver().onReceive(app,Intent(task.id))
        gate.countDown()
        drain(task)
        assertFalse(UpdateTransfer.state.busy)
        assertTrue(UpdateTransfer.state.message.contains("중단"))
        val retry = UpdateTransfer.Task { _, _ -> throw java.io.IOException("private URL") }
        UpdateTransfer.enqueue(app,retry)
        launch(retry)
        drain(retry)
        assertFalse(UpdateTransfer.state.busy)
        assertFalse(UpdateTransfer.state.message.contains("private"))
    }
}
