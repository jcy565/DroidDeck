package com.droiddeck.launcher.session

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.os.Process
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import com.droiddeck.launcher.session.SessionExitEvidence.Exit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class SessionExitEvidenceTest {
    @get:Rule val tmp = TemporaryFolder()
    private val tag = "a303c605-ac55-4238-82ba-a7a5482aad93"
    private val low = Exit(123, 1500, tag, ApplicationExitInfo.REASON_LOW_MEMORY, 0, true)

    private fun session(): File = tmp.newFolder("synthetic").apply {
        File(this, "events.jsonl").writeText(
            """{"event":"session.created","t":1000,"sessionId":"synthetic","hostPid":123,"exitTag":"$tag"}""" + "\n"
        )
    }

    @Test fun recoveryQueriesAndroidAndWritesOnlyTheMainProcessRecord() {
        val app = RuntimeEnvironment.getApplication()
        val manager = shadowOf(app.getSystemService(ActivityManager::class.java)!!)
        val dir = session()
        fun add(name: String, uid: Int, reason: Int) {
            // Exit info is read-only in the public SDK.
            val type = ApplicationExitInfo::class.java
            val info = type.getDeclaredConstructor().newInstance()
            fun set(key: String, value: Int) = type.getMethod(key, Integer.TYPE).invoke(info, value)
            set("setPid", 123)
            set("setRealUid", uid)
            set("setReason", reason)
            set("setStatus", 9)
            type.getMethod("setProcessName", String::class.java).invoke(info, name)
            type.getMethod("setDescription", String::class.java).invoke(info, "private text")
            type.getMethod("setTimestamp", java.lang.Long.TYPE).invoke(info, 1500L)
            type.getMethod("setProcessStateSummary", ByteArray::class.java).invoke(info, tag.toByteArray())
            manager.addApplicationExitInfo(info)
        }
        add(app.packageName, Process.myUid(), ApplicationExitInfo.REASON_SIGNALED)
        add(app.packageName + ":offline_ai", Process.myUid(), ApplicationExitInfo.REASON_LOW_MEMORY)
        add(app.packageName, Process.myUid() + 1, ApplicationExitInfo.REASON_LOW_MEMORY)
        val result = SessionExitEvidence.recover(app, dir)
        assertEquals("session_match", result.correlation)
        val log = File(dir, "events.jsonl").readText()
        assertTrue(log.contains("SIGNALED"))
        assertFalse(log.contains("private text"))
        assertFalse(log.contains("LOW_MEMORY"))
    }

    @Test fun currentRecordWinsOverPreviousExitAndSignalIsNotMemoryEvidence() {
        val dir = session()
        val signal = low.copy(reason = ApplicationExitInfo.REASON_SIGNALED, status = 9, memory = false)
        val result = SessionExitEvidence.inspect(dir, 2000) {
            require(it == 123)
            listOf(low.copy(time = 999), signal)
        }
        assertEquals("session_match", result.correlation)
        assertEquals("SIGNALED", result.fields()["androidExit"])
        assertEquals(9, result.fields()["status"])
        assertEquals(1500L, result.fields()["exitTimeMs"])
        assertEquals(false, result.fields()["memoryKill"])
        assertFalse(result.fields().toString().contains(tag))
        assertEquals(true, SessionExitEvidence.inspect(dir, 2000) { listOf(low) }.exit?.memory)
    }

    @Test fun priorMissingMismatchedAndAmbiguousEvidenceCannotTriggerMemoryNotice() {
        val dir = session()
        fun check(expected: String, vararg rows: Exit) {
            val result = SessionExitEvidence.inspect(dir, 2000) { rows.toList() }
            assertEquals(expected, result.correlation)
            assertNull(result.exit)
            assertEquals("UNKNOWN", result.fields()["androidExit"])
        }
        check("no_record")
        check("prior_only", low.copy(time = 999))
        check("uncertain", low.copy(tag = null))
        check("uncertain", low.copy(tag = tag.reversed()))
        check("uncertain", low.copy(pid = 456))
        check("uncertain", low.copy(time = 2001))
        check("uncertain", low, low)
        assertEquals("unavailable", SessionExitEvidence.inspect(dir, 2000) { error("denied") }.correlation)
    }

    @Test fun lateDeathAfterServiceStopIsNotTheSessionExit() {
        val dir = session()
        SessionEvents.record("session.stopping", SessionExitEvidence.stopping("stop_request", 0, null, false), dir)
        val evidence = SessionExitEvidence.inspect(dir, 2000) { listOf(low) }
        assertEquals("already_ended", evidence.correlation)
        assertNull(evidence.exit)
    }

    @Test fun serviceTriggerAndObservedFailureAreIndependent() {
        fun end(trigger: String, failure: String? = null) = SessionExitEvidence.stopping(trigger, 1, failure, false)
        assertEquals("unknown", end("service_destroyed")["observation"])
        assertEquals("guest_nonzero", end("guest_callback")["observation"])
        val program = SessionExitEvidence.stopping("guest_callback", 0, null, false,
            SessionExitEvidence.GuestReturn(9, 0))
        assertEquals("program_return", program["observation"])
        assertEquals(9, program["guestProcessStatus"])
        assertEquals(0, program["programStatus"])
        assertEquals("unknown", SessionExitEvidence.stopping("guest_callback", -1, null, false)["observation"])
        val display = end("stop_request", "DISPLAY_DEVICE_UNUSABLE")
        assertEquals("compositor_unusable", display["observation"])
        assertEquals("stop_request", display["trigger"])
        assertEquals("UNKNOWN", display["androidExit"])
    }
}
