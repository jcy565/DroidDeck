package com.droiddeck.launcher

import com.droiddeck.launcher.update.DeviceKey
import com.droiddeck.launcher.update.PreviewDownload
import com.droiddeck.launcher.update.PreviewSource
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.droiddeck.launcher.session.SessionSnapshots
import com.droiddeck.launcher.session.SessionState
import com.droiddeck.launcher.ui.UpdatesActions
import com.droiddeck.launcher.ui.UpdatesState
import com.droiddeck.launcher.update.AppUpdates
import com.droiddeck.launcher.update.SelfInstaller
import com.droiddeck.launcher.update.UpdateWatch
import java.io.File

internal class UpdatesMenu(private val activity: Activity, private val ui: Handler) {
    var catalog by mutableStateOf<AppUpdates.Catalog?>(null)
    var follow by mutableStateOf(AppUpdates.Follow(AppUpdates.Channel.STABLE))
    var checking by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var stage by mutableStateOf<String?>(null)
    var percent by mutableIntStateOf(-1)
    var askPermission by mutableStateOf(false)
    private var pending: AppUpdates.Release? = null
    private data class SaveStateWarning(val file: File, val commit: String, val slots: Set<String>, val signed: PreviewSource.Signed?)
    private var saveStateWarning by mutableStateOf<SaveStateWarning?>(null)
    private var lastCheck = 0L
    private var request = 0
    @Volatile private var session = -1

    fun state() = UpdatesState(catalog, follow, checking, error, stage, percent, askPermission,
        saveStatesAtRisk = saveStateWarning?.slots?.size ?: 0)

    fun actions() = UpdatesActions(
        onLocalPreview = ::localPreview,
        onCheck = { check(force = true) },
        onFollow = ::choose,
        onInstall = ::install,
        onAllowInstalls = {
            askPermission = false
            runCatching { activity.startActivity(SelfInstaller.permissionIntent(activity)) }
                .onFailure { error = activity.getString(R.string.upd_unknown_apps_failed); pending = null }
        },
        onDismissPermission = { askPermission = false; pending = null },
        onConfirmSaveStateLoss = {
            saveStateWarning?.let { warning ->
                saveStateWarning = null
                installDownloaded(warning.file, warning.commit, warning.slots, warning.signed)
            }
        },
        onDismissSaveStateWarning = { saveStateWarning?.signed?.file?.delete(); saveStateWarning = null },
        onSeen = { r -> UpdateWatch.seen(activity, r) },
    )

    val hasUpdate: Boolean get() = AppUpdates.hasUpdate(catalog, follow)

    fun onResume() {
        pending?.let { r ->
            if (SelfInstaller.canInstall(activity)) { pending = null; install(r) }
        }
        if (!SessionState.running) check(force = false)
    }

    fun check(force: Boolean) {
        if (checking || stage != null || (!force && !UpdateWatch.automatic(activity))) return
        val now = System.currentTimeMillis()
        if (!force && now - lastCheck < 60_000) return
        lastCheck = now
        val id = ++request
        checking = true
        Thread({
            val result = runCatching { AppUpdates.refresh(activity) }
            ui.post {
                if (id != request) return@post
                checking = false
                result.onSuccess {
                    catalog = it
                    follow = AppUpdates.follow(activity, it)
                    error = null
                }.onFailure { if (force) error = activity.getString(R.string.upd_couldnt_check, it.message ?: it.javaClass.simpleName) }
            }
        }, "app-updates").start()
    }

    private fun choose(f: AppUpdates.Follow) {
        AppUpdates.setFollow(activity, f)
        UpdateWatch.sync(activity, f, catalog?.let { AppUpdates.release(it, f) })
        follow = f
        error = null
    }

    private fun install(r: AppUpdates.Release) {
        if (stage != null || saveStateWarning != null) return
        val apk = r.apk ?: run { error = activity.getString(R.string.upd_no_download); return }
        AppUpdates.installBlock(r)?.let { error = it.message(activity); return }
        if (sessionBlocksInstall()) return
        if (!SelfInstaller.canInstall(activity)) { pending = r; askPermission = true; return }
        error = null
        session = -1
        stage = activity.getString(R.string.upd_stage_downloading)
        percent = 0
        Thread({
            val result = runCatching {
                val (file, commit) = try {
                    SelfInstaller.download(activity, apk) { pct -> ui.post { percent = pct } } to r.commit
                } catch (e: java.io.IOException) {
                    // Each push replaces a test build's APK, so a list read before the push names a file that is gone.
                    if (r.pr <= 0) throw e
                    val fresh = runCatching { AppUpdates.refresh(activity) }.getOrNull() ?: throw e
                    ui.post { catalog = fresh }
                    val newer = fresh.tests.firstOrNull { it.tag == r.tag && it.apk?.url != apk.url } ?: throw e
                    val newerApk = newer.apk ?: throw e
                    ui.post { percent = 0 }
                    SelfInstaller.download(activity, newerApk) { pct -> ui.post { percent = pct } } to newer.commit
                }
                ui.post { installDownloaded(file, commit) }
            }
            result.onFailure { e -> ui.post { stage = null; error = e.message ?: activity.getString(R.string.upd_failed) } }
        }, "app-update-download").start()
    }

    private var auth: android.os.CancellationSignal? = null
    @Volatile private var closed = false

    private fun localPreview(artifact: Long, uri: android.net.Uri?) {
        if (closed || stage != null || saveStateWarning != null || sessionBlocksInstall()) return
        if (!SelfInstaller.canInstall(activity)) { askPermission = true; return }
        error = null
        session = -1
        stage = "GitHub 빌드 검증 중"
        percent = -1
        Thread({
            runCatching {
                val offer = requireNotNull(PreviewSource.latest(activity, fresh = true))
                require(offer.artifact == artifact)
                PreviewSource.prepare(activity, offer, uri) { pct ->
                    check(!closed)
                    ui.post { percent = pct; stage = if (pct == 100) "APK 무결성 검사 중" else "Preview 가져오는 중" }
                }
            }.onSuccess { ready ->
                ui.post {
                    if (closed || activity.isFinishing || activity.isDestroyed || sessionBlocksInstall()) {
                        ready.input.delete()
                        return@post
                    }
                    stage = "기기 인증 대기"
                    percent = -1
                    val signal = android.os.CancellationSignal()
                    auth = signal
                    runCatching {
                        DeviceKey.authenticate(activity, signal) { approved ->
                            auth = null
                            if (!approved || closed || sessionBlocksInstall()) {
                                ready.input.delete()
                                stage = null
                                error = "서명을 취소했습니다."
                            } else {
                                stage = "기기에서 서명 및 재검증 중"
                                Thread({
                                    runCatching { PreviewSource.sign(activity,ready) }
                                        .onSuccess { signed -> ui.post {
                                            if (closed) signed.file.delete()
                                            else installDownloaded(signed.file,ready.offer.sha,signed = signed)
                                        } }
                                        .onFailure { ui.post {
                                            stage = null
                                            error = "서명 또는 검증 실패 · 잠금 설정과 등록한 키를 확인하세요."
                                        } }
                                }, "ai-local-sign").start()
                            }
                        }
                    }.onFailure {
                        ready.input.delete()
                        auth = null
                        stage = null
                        error = "기기 인증을 시작할 수 없습니다."
                    }
                }
            }.onFailure { e -> ui.post {
                stage = null
                error = if (e is PreviewDownload.Unavailable) {
                    "Preview 다운로드 서버에 연결하지 못했어요. 같은 빌드의 ZIP을 직접 선택하세요. [${e.message}]"
                } else {
                    "Preview 확인 실패 (${e.javaClass.simpleName}) · 저장 공간과 네트워크를 확인하거나 같은 빌드의 ZIP을 선택하세요."
                }
            } }
        }, "ai-preview-fetch").start()
    }

    private fun sessionBlocksInstall(): Boolean {
        if (!SessionState.running && !SessionState.savingSnapshot) return false
        stage = null
        error = activity.getString(R.string.upd_stop_first)
        return true
    }

    private fun installDownloaded(file: File, commit: String, confirmedSlots: Set<String> = emptySet(), signed: PreviewSource.Signed? = null) {
        if (activity.isFinishing || activity.isDestroyed || sessionBlocksInstall()) return
        val slots = AppUpdates.saveStatesNeedingConfirmation(commit, confirmedSlots) {
            SessionSnapshots.all(activity).map { it.id }.toSet()
        }
        if (slots.isNotEmpty()) {
            stage = null
            saveStateWarning = SaveStateWarning(file, commit, slots, signed)
            return
        }
        stage = activity.getString(R.string.upd_stage_installing)
        percent = -1
        Thread({
            runCatching {
                if (signed == null) SelfInstaller.install(activity, file) { id -> session = id }
                else try {
                    SelfInstaller.installSigned(activity,signed) { id -> session = id }
                } finally { signed.file.delete() }
            }
                .onFailure { e -> ui.post { stage = null; error = e.message ?: activity.getString(R.string.upd_failed) } }
        }, "app-update-install").start()
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1).let { it < 0 || it != session }) return
            when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                    val safe = confirm?.let { SelfInstaller.safeConfirmIntent(activity, it) }
                    if (safe == null) { stage = null; error = activity.getString(R.string.upd_not_offered); return }
                    stage = activity.getString(R.string.upd_stage_confirm)
                    if (runCatching { activity.startActivity(safe) }.isFailure) { stage = null; error = activity.getString(R.string.upd_not_offered) }
                }
                PackageInstaller.STATUS_SUCCESS -> stage = null
                else -> {
                    stage = null
                    error = SelfInstaller.describeFailure(activity, status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
                }
            }
        }
    }

    fun start() {
        closed = false
        catalog = AppUpdates.cached(activity)
        follow = AppUpdates.follow(activity, catalog)
        UpdateWatch.sync(activity, follow)
        val filter = IntentFilter(SelfInstaller.ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= 33) activity.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else activity.registerReceiver(receiver, filter)
    }

    fun unregister() {
        closed = true
        auth?.cancel()
        runCatching { activity.unregisterReceiver(receiver) }
    }
}
