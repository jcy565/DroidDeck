package com.droiddeck.launcher

import com.droiddeck.launcher.update.DeviceKey
import com.droiddeck.launcher.update.UpdateTransfer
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
import com.droiddeck.launcher.update.UpdateLink
import com.droiddeck.launcher.update.UpdateWatch
import java.io.File

internal class UpdatesMenu(private val activity: Activity, private val ui: Handler,
    private val canInstall: (Activity) -> Boolean = { SelfInstaller.canInstall(it) },
    private val authenticate: (Activity, android.os.CancellationSignal, (Boolean) -> Unit) -> Unit = DeviceKey::authenticate,
    private val sign: (Activity, PreviewSource.Ready) -> PreviewSource.Signed = { a, r -> PreviewSource.sign(a,r) },
    private val lookUpLink: (Runnable) -> Unit = { Thread(it, "app-update-link").start() },
    private val refresh: (Context) -> AppUpdates.Catalog = AppUpdates::refresh,
) {
    var catalog by mutableStateOf<AppUpdates.Catalog?>(null)
    var follow by mutableStateOf(AppUpdates.Follow(AppUpdates.Channel.STABLE))
    var checking by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    private val stageState = mutableStateOf<String?>(null)
    var stage: String?
        get() = stageState.value
        set(value) { stageState.value = value; if (value == null) ui.post(::openWaitingLink) }
    var percent by mutableIntStateOf(-1)
    var askPermission by mutableStateOf(false)
    private var pending: AppUpdates.Release? = null
    private data class SaveStateWarning(val file: File, val commit: String, val slots: Set<String>, val signed: PreviewSource.Signed?)
    private val saveStateWarningState = mutableStateOf<SaveStateWarning?>(null)
    private var saveStateWarning: SaveStateWarning?
        get() = saveStateWarningState.value
        set(value) { saveStateWarningState.value = value; if (value == null) ui.post(::openWaitingLink) }
    private var lastCheck = 0L
    private var started = false
    private var resumed = false
    private var pendingConfirm: Intent? = null
    private var linked: UpdateLink? = null
    private var request = 0
    @Volatile private var session = -1

    fun state(): UpdatesState {
        val transfer = UpdateTransfer.state
        val ready = transfer.ready
        val label = when {
            transfer.cancelling -> "다운로드 취소 중"
            UpdateTransfer.reserved -> "기기 인증 또는 서명 처리 중"
            ready != null -> "검증 완료 · 버전 ${ready.code} · ${ready.commit.take(10)}"
            transfer.id == null -> null
            transfer.percent == 100 -> "APK 무결성 검사 중"
            transfer.percent < 0 -> "업데이트 확인 중"
            else -> "백그라운드 다운로드 중"
        }
        return UpdatesState(catalog, follow, checking, error, stage ?: label,
            if (stage == null) transfer.percent else percent, askPermission,
            saveStatesAtRisk = saveStateWarning?.slots?.size ?: 0,
            transferId = transfer.id?.takeUnless { transfer.cancelling },
            transferMessage = transfer.message,
            reviewedHash = ready?.hash,
            readyAction = ready?.takeUnless { UpdateTransfer.reserved }?.let { if (it.offer != null) "기기 인증 후 서명" else "설치 검토" })
    }

    fun actions() = UpdatesActions(
        onCancelTransfer = UpdateTransfer::cancel,
        onFinishTransfer = ::finishTransfer,
        onDiscardTransfer = { hash ->
            UpdateTransfer.state.ready?.takeIf { it.hash == hash }?.let {
                if (UpdateTransfer.take(activity,it) && it.offer != null) it.file.delete()
            }
        },
        onLocalPreview = ::localPreview,
        onCheck = { check(force = true) },
        onFollow = ::pick,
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
        resumed = true
        pendingConfirm?.let { confirm ->
            pendingConfirm = null
            launchConfirm(confirm)
            return
        }
        pending?.let { r ->
            if (SelfInstaller.canInstall(activity)) { pending = null; install(r) }
        }
        if (!SessionState.running) check(force = false)
    }

    fun onPause() {
        resumed = false
    }

    private fun launchConfirm(safe: Intent) {
        if (runCatching { activity.startActivity(safe) }.isFailure) {
            stage = null
            error = activity.getString(R.string.upd_not_offered)
        }
    }

    fun check(force: Boolean) {
        if (checking || stage != null || (!force && !UpdateWatch.automatic(activity))) return
        val now = System.currentTimeMillis()
        if (!force && now - lastCheck < 60_000) return
        lastCheck = now
        val id = ++request
        checking = true
        Thread({
            val result = runCatching { refresh(activity) }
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

    /** Follows the linked build and installs it, after reading the newest catalog so a test link gets the PR's latest push. */
    fun open(link: UpdateLink) {
        // A link that arrives during an install waits for it, so an install the user started is never replaced.
        request++
        checking = false
        if (!started || stage != null || saveStateWarning != null) { linked = link; return }
        linked = null
        pending = null
        askPermission = false
        val id = request
        checking = true
        error = null
        lookUpLink {
            val result = runCatching { refresh(activity) }
            ui.post {
                if (id != request || activity.isFinishing || activity.isDestroyed) return@post
                checking = false
                val fresh = result.getOrElse {
                    error = activity.getString(R.string.upd_couldnt_check, it.message ?: it.javaClass.simpleName)
                    return@post
                }
                catalog = fresh
                lastCheck = System.currentTimeMillis()
                if (stage != null || saveStateWarning != null) { linked = link; return@post }
                val target = link.find(fresh)
                if (target == null) {
                    // An ended test keeps its own page in the Updates tab.
                    if (link is UpdateLink.Test) choose(link.follow())
                    else error = activity.getString(R.string.upd_link_missing, link.build)
                    return@post
                }
                choose(link.follow())
                when {
                    AppUpdates.isRunning(target) -> Unit
                    !AppUpdates.installed().updatable -> error = activity.getString(R.string.upd_signed_detail)
                    else -> install(target)
                }
            }
        }
    }

    private fun openWaitingLink() {
        if (!closed && started && stage == null && saveStateWarning == null) linked?.let { linked = null; open(it) }
    }

    /** A channel the user picks ends a link still being looked up, so the link cannot override it. */
    private fun pick(f: AppUpdates.Follow) {
        request++
        checking = false
        linked = null
        choose(f)
    }

    private fun choose(f: AppUpdates.Follow) {
        AppUpdates.setFollow(activity, f)
        UpdateWatch.sync(activity, f, catalog?.let { AppUpdates.release(it, f) })
        follow = f
        error = null
    }

    private fun install(r: AppUpdates.Release) {
        if (UpdateTransfer.state.busy || stage != null || saveStateWarning != null) return
        val apk = r.apk ?: run { error = activity.getString(R.string.upd_no_download); return }
        AppUpdates.installBlock(r)?.let { error = it.message(activity); return }
        if (sessionBlocksInstall()) return
        if (!SelfInstaller.canInstall(activity)) { pending = r; askPermission = true; return }
        error = null
        pendingConfirm = null
        session = -1
        UpdateTransfer.release(activity,r)
    }

    private var auth: android.os.CancellationSignal? = null
    @Volatile private var closed = false

    private fun localPreview(artifact: Long, uri: android.net.Uri?) {
        if (closed || UpdateTransfer.state.busy || stage != null || saveStateWarning != null || sessionBlocksInstall()) return
        if (!SelfInstaller.canInstall(activity)) { askPermission = true; return }
        error = null
        session = -1
        UpdateTransfer.preview(activity,artifact,uri)
    }

    private fun finishTransfer(hash: String) {
        val item = UpdateTransfer.state.ready?.takeIf { it.hash == hash } ?: return
        if (closed || stage != null || saveStateWarning != null || sessionBlocksInstall()) return
        if (!canInstall(activity)) { askPermission = true; return }
        if (activity.isFinishing || activity.isDestroyed || UpdateTransfer.reserved) return
        session = -1
        error = null
        val offer = item.offer
        if (offer == null) {
            if (UpdateTransfer.take(activity,item)) installDownloaded(item.file,item.commit)
            return
        }
        val ready = PreviewSource.Ready(item.file,offer,item.hash)
        val signal = android.os.CancellationSignal()
        if (!UpdateTransfer.reserve(item,signal)) return
        stage = "기기 인증 대기"
        percent = -1
        auth = signal
        fun inactive() = closed || activity.isFinishing || activity.isDestroyed || sessionBlocksInstall()
        try {
            authenticate(activity, signal) callback@{ approved ->
                if (auth !== signal) return@callback
                auth = null
                if (!approved || signal.isCanceled || inactive()) {
                    UpdateTransfer.releaseReservation(signal)
                    stage = null
                    error = "서명을 취소했습니다. 받은 파일로 다시 인증할 수 있어요."
                    return@callback
                }
                stage = "기기에서 서명 및 재검증 중"
                Thread({
                    val result = runCatching { sign(activity,ready) }
                    ui.post {
                        val signed = result.getOrNull()
                        if (!UpdateTransfer.releaseReservation(signal)) {
                            signed?.file?.delete()
                            return@post
                        }
                        stage = null
                        when {
                            signed == null -> error = "서명 또는 검증 실패 · 잠금 설정과 등록한 키를 확인하세요."
                            inactive() || !UpdateTransfer.take(activity,item) -> signed.file.delete()
                            else -> {
                                ready.input.delete()
                                installDownloaded(signed.file,offer.sha,signed = signed)
                            }
                        }
                    }
                }, "ai-local-sign").start()
            }
        } catch (_: Exception) {
            if (auth !== signal) return
            auth = null
            UpdateTransfer.releaseReservation(signal)
            stage = null
            error = "기기 인증을 시작할 수 없습니다. 받은 파일로 다시 시도하세요."
        }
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
        pendingConfirm = null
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
                    if (safe == null) { pendingConfirm = null; stage = null; error = activity.getString(R.string.upd_not_offered); return }
                    if (activity.isFinishing || activity.isDestroyed) { pendingConfirm = null; stage = null; return }
                    stage = activity.getString(R.string.upd_stage_confirm)
                    // Background activity launches are silently dropped on Android 10+; defer until resumed.
                    if (resumed) launchConfirm(safe) else pendingConfirm = safe
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    pendingConfirm = null
                    stage = null
                }
                else -> {
                    pendingConfirm = null
                    stage = null
                    error = SelfInstaller.describeFailure(activity, status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
                }
            }
        }
    }

    fun start() {
        closed = false
        UpdateTransfer.restore(activity)
        catalog = AppUpdates.cached(activity)
        follow = AppUpdates.follow(activity, catalog)
        UpdateWatch.sync(activity, follow)
        val filter = IntentFilter(SelfInstaller.ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= 33) activity.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else activity.registerReceiver(receiver, filter)
        started = true
        linked?.let { linked = null; open(it) }
    }

    fun unregister() {
        closed = true
        started = false
        linked = null
        request++
        resumed = false
        pendingConfirm = null
        auth?.let { signal ->
            auth = null
            UpdateTransfer.releaseReservation(signal)
            stage = null
            signal.cancel()
        }
        runCatching { activity.unregisterReceiver(receiver) }
    }
}
