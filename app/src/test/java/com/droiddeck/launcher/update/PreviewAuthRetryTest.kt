package com.droiddeck.launcher.update

import android.app.Activity
import android.app.Application
import android.os.Handler
import android.os.Looper
import com.droiddeck.launcher.BuildConfig
import com.droiddeck.launcher.UpdatesMenu
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class PreviewAuthRetryTest {
    @Test fun cancellationUnavailableAuthAndActivityExitKeepOneRetryableDownload() {
        val first = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = first.get()
        val offer = PreviewSource.Offer("a".repeat(40),1,2,3,BuildConfig.VERSION_CODE+1,123,"b".repeat(64))
        val dir = File(activity.cacheDir,"ai-local-update").apply { mkdirs() }
        val input = File(dir,"transfer-retry.apk").apply { writeText("verified fixture") }
        val item = UpdateTransfer.Ready(input,offer.sha,offer.code,"c".repeat(64),offer)
        val task = UpdateTransfer.Task { _, _ -> item }
        UpdateTransfer.enqueue(activity,task)
        UpdateTransfer.finish(activity,task,item,"")
        val prefs = activity.getSharedPreferences("update-transfer-v1",0)
        fun retained() {
            assertEquals("verified fixture",input.readText())
            assertSame(item,UpdateTransfer.state.ready)
            assertEquals(item,UpdateTransfer.Ready.decode(activity,requireNotNull(prefs.getString("pending",null))))
        }
        val prompts = mutableListOf<(Boolean)->Unit>()
        val count = AtomicInteger()
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val output = File(dir,"signed-temp.apk")
        lateinit var worker: Thread
        var unavailable = false
        fun menu(a: Activity) = UpdatesMenu(a, Handler(Looper.getMainLooper()), { true }, { _, _, callback ->
            if (unavailable) error("no credential")
            prompts.add(callback)
        }, { _, ready ->
            worker = Thread.currentThread()
            count.incrementAndGet()
            started.countDown()
            check(finish.await(5,TimeUnit.SECONDS))
            output.writeText("signed fixture")
            PreviewSource.Signed(output,ready.offer.code,"d".repeat(64))
        })
        val old = menu(activity)
        val next = menu(Robolectric.buildActivity(Activity::class.java).setup().get())
        fun tap(m: UpdatesMenu) = m.actions().onFinishTransfer(item.hash)
        tap(old)
        prompts.single()(false)
        retained()
        unavailable = true
        tap(old)
        retained()
        unavailable = false
        tap(old)
        tap(next)
        assertEquals(2,prompts.size)
        old.unregister()
        first.pause().stop().destroy()
        retained()
        tap(next)
        prompts[0](true)
        prompts[1](true)
        assertEquals(0,count.get())
        assertNull(next.state().readyAction)
        prompts[2](true)
        prompts[2](true)
        assertTrue(started.await(5,TimeUnit.SECONDS))
        next.unregister()
        val reopened = menu(Robolectric.buildActivity(Activity::class.java).setup().get())
        tap(reopened)
        reopened.actions().onDiscardTransfer(item.hash)
        assertEquals(3,prompts.size)
        retained()
        finish.countDown()
        worker.join(5000)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(output.exists())
        retained()
        assertEquals(1,count.get())
        assertEquals("기기 인증 후 서명",reopened.state().readyAction)
        tap(reopened)
        prompts[3](false)
        reopened.actions().onDiscardTransfer(item.hash)
        assertFalse(input.exists())
        assertFalse(prefs.contains("pending"))
    }
}
