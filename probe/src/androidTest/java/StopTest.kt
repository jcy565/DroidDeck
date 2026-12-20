package com.droiddeck.launcher.files

import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.droiddeck.launcher.session.AppEventLog
import android.util.Log
import java.io.File
import java.util.concurrent.CancellationException
import org.junit.Test
import org.junit.Rule
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class StopTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test fun homeAndReturnInSameProcess() {
        val instr = InstrumentationRegistry.getInstrumentation()
        val ctx = instr.targetContext
        val dir = File(ctx.noBackupFilesDir, "offline-ai").apply { mkdirs() }
        val file = File(dir, "c".repeat(64) + ".gguf").apply { writeText("fixture") }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val owner = ModelTransfer(scope)
        val pids = java.util.concurrent.CopyOnWriteArrayList<String>()
        val second = CountDownLatch(1)
        compose.setContent {
            val state = owner.state.collectAsState().value
            state.verification?.let { VerificationStatus(it) }
        }
        val job = requireNotNull(owner.start(false) {
            AiWorkerClient.verify(ctx, {}) { worker ->
                for (step in listOf(VerificationStep.NAME, VerificationStep.COUNT, VerificationStep.EDIT)) {
                    verifying(step)
                    if (step == VerificationStep.COUNT) second.countDown()
                    val r = worker.generate(file,"sample".toByteArray(),4096,true)
                    pids.add(String(requireNotNull(r.output)))
                }
                1024L
            }
        })
        fun shell(command: String) {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(instr.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        }
        try {
            compose.waitUntil(10000) { owner.state.value.verification?.step == VerificationStep.NAME }
            shell("input keyevent KEYCODE_HOME")
            Thread.sleep(1000)
            check(!compose.activity.hasWindowFocus())
            check(second.await(12, TimeUnit.SECONDS))
            val progress = requireNotNull(owner.state.value.verification)
            check(progress.step == VerificationStep.COUNT && progress.since > progress.started)
            check(owner.start(true) { error("duplicate") } == null)
            shell("am start -W --activity-reorder-to-front -n com.droiddeck.modelprobe/androidx.activity.ComponentActivity")
            compose.waitUntil(6000) { compose.onAllNodesWithText("이번 단계", substring = true).fetchSemanticsNodes().isNotEmpty() }
            runBlocking { job.join() }
            check(pids.size == 3 && pids.distinct().size == 1)
            check(AiWorkerClient.awaitStopped(5000))
            Log.i("DDProbe", "Home crossed active sample, reattached with elapsed status, one worker for three calls")
        } finally { scope.cancel() }
    }

    @Test fun pause() = stop(true)
    @Test fun stall() = stop(false)

    private fun stop(pause: Boolean) {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.noBackupFilesDir, "offline-ai").apply { mkdirs() }
        val file = File(dir, (if (pause) "a" else "b").repeat(64) + ".gguf")
        file.writeText("fixture")
        val marker = File(file.path + ".started")
        val start = SystemClock.elapsedRealtime()
        val failure = runCatching {
            AiWorkerClient.verify(ctx, {
                if (pause && marker.length() > 0) throw CancellationException()
            }) { worker -> worker.generate(file,"fixture".toByteArray(),4096,true).peakRss }
        }.exceptionOrNull()
        val elapsed = SystemClock.elapsedRealtime() - start
        check(marker.readText().toInt() != android.os.Process.myPid())
        check(AiWorkerClient.awaitStopped(5000))
        check(file.readText()=="fixture")
        if (pause) check(failure is CancellationException && elapsed < 20000L)
        else check(failure is AppEventLog.ModelFailure && failure.reason == AppEventLog.Hint.VERIFY_TIMEOUT &&
            elapsed in 210000L..235000L)
        Log.i("DDProbe", "worker stopped and joined pause=$pause elapsedMs=$elapsed")
    }
}
