package com.droiddeck.launcher.session

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Process
import com.droiddeck.launcher.core.DeviceReport
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.util.UUID

internal object SessionExitEvidence {
    private var owner: ActivityManager? = null

    // ApplicationExitInfo describes a process, which can outlive many guest sessions.
    @Synchronized fun begin(context: Context): Map<String, Any> {
        val fields = mutableMapOf<String, Any>("hostPid" to Process.myPid())
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            val manager = context.getSystemService(ActivityManager::class.java) ?: return@runCatching
            val tag = UUID.randomUUID().toString()
            manager.setProcessStateSummary(tag.toByteArray())
            owner = manager
            fields["exitTag"] = tag
        }
        return fields
    }

    @Synchronized fun end() {
        if (Build.VERSION.SDK_INT >= 30) runCatching { owner?.setProcessStateSummary(null) }
        owner = null
    }

    data class GuestReturn(val hostStatus: Int?, val programStatus: Int?)

    fun stopping(
        trigger: String, status: Int, failure: String?, relaunch: Boolean, guest: GuestReturn? = null,
    ): Map<String, Any?> = mapOf(
        "trigger" to if (relaunch) "relaunch" else trigger,
        "status" to status,
        "androidExit" to "UNKNOWN",
        "hostAlive" to true,
        "guestProcessStatus" to guest?.hostStatus,
        "programStatus" to guest?.programStatus,
        "observation" to when {
            failure == "DISPLAY_DEVICE_UNUSABLE" -> "compositor_unusable"
            failure == "GUEST_EXIT" -> "guest_failure"
            failure != null -> "session_failure"
            guest?.programStatus != null -> if (guest.programStatus == 0) "program_return" else "program_nonzero"
            trigger == "guest_callback" && status == -1 -> "unknown"
            trigger == "guest_callback" && status != 0 -> "guest_nonzero"
            trigger == "guest_callback" -> "guest_return"
            else -> "unknown"
        },
    )

    data class Exit(val pid: Int, val time: Long, val tag: String?, val reason: Int, val status: Int, val memory: Boolean)
    data class Result(val correlation: String, val exit: Exit? = null) {
        fun fields(): Map<String, Any> = buildMap {
            put("correlation", correlation)
            put("androidExit", exit?.let { DeviceReport.exitReasonName(it.reason) } ?: "UNKNOWN")
            exit?.let {
                put("process", "app_main")
                put("hostPid", it.pid)
                put("exitTimeMs", it.time)
                put("reason", it.reason)
                put("status", it.status)
                put("memoryKill", it.memory)
            }
        }
    }

    fun recover(context: Context, dir: File): Result {
        val result = inspect(dir, System.currentTimeMillis()) { pid ->
            if (Build.VERSION.SDK_INT < 30) return@inspect null
            val manager = context.getSystemService(ActivityManager::class.java) ?: return@inspect null
            manager.getHistoricalProcessExitReasons(context.packageName, pid, 16)
                .filter { it.processName == context.packageName && it.realUid == Process.myUid() }
                .map {
                    Exit(it.pid, it.timestamp, it.processStateSummary?.decodeToString(), it.reason, it.status,
                        SessionArtifacts.memoryKill(it.reason, it.description))
                }
        }
        SessionEvents.record("session.exit_evidence", result.fields(), dir)
        return result
    }

    fun inspect(dir: File, now: Long, history: (Int) -> List<Exit>?): Result {
        val created = runCatching {
            val path = File(dir, "events.jsonl").toPath()
            require(Files.isRegularFile(path, NOFOLLOW_LINKS))
            Files.newInputStream(path, NOFOLLOW_LINKS).bufferedReader().use { reader ->
                val buffer = CharArray(512 * 1024)
                var count = 0
                while (count < buffer.size) {
                    val n = reader.read(buffer, count, buffer.size - count)
                    if (n < 0) break
                    count += n
                }
                if (count == buffer.size) return Result("incomplete_history")
                val events = String(buffer, 0, count).lineSequence().iterator()
                val first = JSONObject(events.next())
                // Even if clearing the platform summary was throttled, never attribute a later death.
                for (line in events) {
                    if (line.isBlank()) continue
                    when (JSONObject(line).getString("event")) {
                        "session.stopping", "session.stopped", "session.detached" -> return Result("already_ended")
                        "session.created" -> return Result("uncertain")
                    }
                }
                first
            }
        }.getOrNull() ?: return Result("missing_start")
        val start = created.optLong("t")
        val pid = created.optInt("hostPid")
        val tag = created.optString("exitTag")
        if (created.optString("event") != "session.created" || created.optString("sessionId") != dir.name ||
            start !in 1..now || pid <= 0 || tag.length != 36) return Result("unverified_start")
        val entries = runCatching { history(pid) }.getOrNull() ?: return Result("unavailable")
        val same = entries.filter { it.pid == pid && it.time in start..now && it.tag == tag }
        return when {
            same.size == 1 -> Result("session_match", same.single())
            entries.isEmpty() -> Result("no_record")
            entries.all { it.time < start } -> Result("prior_only")
            else -> Result("uncertain")
        }
    }
}
