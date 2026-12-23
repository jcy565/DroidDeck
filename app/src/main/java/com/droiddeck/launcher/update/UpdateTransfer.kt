package com.droiddeck.launcher.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.droiddeck.launcher.BuildConfig
import com.droiddeck.launcher.files.AiGameGate
import java.io.File
import java.util.UUID
import org.json.JSONObject

/** One main-thread reservation across every update screen. Never persist a URI, URL or credential. */
internal object UpdateTransfer {
    data class Ready(val file: File, val commit: String, val code: Int, val hash: String,
                     val offer: PreviewSource.Offer? = null) {
        fun encode(): String = JSONObject().apply {
            put("name",file.name)
            put("commit",commit)
            put("code",code)
            put("hash",hash)
            offer?.let {
                put("run",it.run)
                put("suite",it.suite)
                put("artifact",it.artifact)
                put("size",it.size)
                put("digest",it.digest)
            }
        }.toString()

        companion object {
            fun decode(context: Context, raw: String): Ready = with(JSONObject(raw)) {
                val commit = getString("commit")
                val code = getInt("code")
                val hash = getString("hash")
                require(code > BuildConfig.VERSION_CODE && hash.matches(Regex("[a-fA-F0-9]{64}")))
                val offer = if (has("artifact")) PreviewSource.Offer(commit,getLong("run"),getLong("suite"),
                    getLong("artifact"),code,getLong("size"),getString("digest")) else null
                val dir = File(context.cacheDir,if (offer == null) "updates" else "ai-local-update")
                val file = File(dir,getString("name"))
                require(file.isFile && file.canonicalFile.parentFile == dir.canonicalFile &&
                    file.name == getString("name") && file.name.endsWith(".apk"))
                if (offer != null) require(file.name.startsWith("transfer-") && !file.name.endsWith(".part.apk"))
                else require(file.name == "DroidDeck-AI-$commit.apk")
                Ready(file,commit,code,hash,offer)
            }
        }
    }

    data class State(val id: String? = null, val percent: Int = -1, val ready: Ready? = null,
                     val message: String = "", val cancelling: Boolean = false) {
        val busy get() = id != null || ready != null
    }

    class Task(val work: (Context, (Int) -> Unit) -> Ready) {
        val id = UUID.randomUUID().toString()
        @Volatile var cancelled = false
        var worker: Thread? = null
    }

    private val main = Handler(Looper.getMainLooper())
    private var task: Task? = null
    var state by mutableStateOf(State())
        private set

    private fun prefs(c: Context) = c.getSharedPreferences("update-transfer-v1", Context.MODE_PRIVATE)

    fun restore(c: Context) {
        if (state != State()) return
        val raw = prefs(c).getString("pending",null) ?: return
        val ready = runCatching { Ready.decode(c,raw) }.getOrNull()
        state = if (ready != null) State(ready = ready)
            else State(message = "다운로드가 중단됐거나 파일이 없어요. 업데이트를 다시 선택하세요.")
    }

    fun preview(c: Context, artifact: Long, uri: Uri?) = enqueue(c, Task { app, progress ->
        val offer = requireNotNull(PreviewSource.latest(app, fresh = true))
        require(offer.artifact == artifact)
        val ready = PreviewSource.prepare(app,offer,uri,progress)
        Ready(ready.input,offer.sha,offer.code,ready.hash,offer)
    })

    fun release(c: Context, release: AppUpdates.Release) = enqueue(c, Task { app, progress ->
        fun fetch(r: AppUpdates.Release): Ready {
            require(AppUpdates.installBlock(r) == null)
            val apk = requireNotNull(r.apk)
            return Ready(SelfInstaller.download(app,apk,progress),r.commit,apk.versionCode,apk.sha256)
        }
        try { fetch(release) } catch (failure: java.io.IOException) {
            AiGameGate.check()
            if (release.pr <= 0) throw failure
            val newer = AppUpdates.refresh(app).tests.singleOrNull {
                it.tag == release.tag && it.pr == release.pr && it.apk?.url != release.apk?.url
            } ?: throw failure
            fetch(newer)
        }
    })

    fun enqueue(c: Context, next: Task) {
        restore(c)
        if (state.busy) return
        val app = c.applicationContext
        task = next
        state = State(id = next.id)
        prefs(app).edit().putString("pending","running").apply()
        try {
            app.startForegroundService(Intent(app,UpdateDownloadService::class.java).setAction(next.id))
            main.postDelayed({
                if (task === next && next.worker == null) finish(app,next,null,"다운로드를 시작하지 못했어요. 다시 시도하세요.")
            }, 15000)
        } catch (_: Exception) {
            finish(app,next,null,"화면을 연 상태에서 다운로드를 다시 시작하세요.")
        }
    }

    fun current(id: String?) = task?.takeIf { it.id == id }

    fun cancel(id: String?) {
        val active = current(id) ?: return
        if (active.cancelled) return
        active.cancelled = true
        state = state.copy(cancelling = true)
        active.worker?.let { AiGameGate.cancelWorker(it) }
    }

    fun progress(active: Task, percent: Int) {
        if (task === active && !active.cancelled) state = state.copy(percent = percent)
    }

    fun finish(c: Context, active: Task, result: Ready?, failure: String) {
        if (task !== active) return
        task = null
        val ready = result?.takeUnless { active.cancelled }
        if (ready == null && result?.offer != null) result.file.delete()
        prefs(c).edit().putString("pending",ready?.encode()).apply()
        state = when {
            ready != null -> State(ready = ready)
            active.cancelled -> State(message = "다운로드 중단 · 다시 선택하면 처음부터 받아요.")
            else -> State(message = failure)
        }
    }

    private var reservation by mutableStateOf<Any?>(null)
    val reserved get() = reservation != null

    fun reserve(expected: Ready, token: Any): Boolean {
        if (reserved || state.ready !== expected) return false
        reservation = token
        return true
    }

    fun releaseReservation(token: Any): Boolean {
        if (reservation !== token) return false
        reservation = null
        return true
    }

    fun take(c: Context, expected: Ready): Boolean {
        if (reserved || state.ready !== expected) return false
        prefs(c).edit().remove("pending").apply()
        state = State()
        return true
    }
}
