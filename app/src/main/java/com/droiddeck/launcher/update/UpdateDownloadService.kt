package com.droiddeck.launcher.update

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import com.droiddeck.launcher.FrontEndActivity
import com.droiddeck.launcher.R
import com.droiddeck.launcher.files.AiGameGate
import com.droiddeck.launcher.stores.download.StoreDownloadService

class CancelUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = UpdateTransfer.cancel(intent.action)
}

/** Started only by an explicit UI action. Authentication and installation stay in UpdatesMenu. */
class UpdateDownloadService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var owner: UpdateTransfer.Task? = null
    private val manager get() = requireNotNull(getSystemService(NotificationManager::class.java))
    private val deadline = Runnable { UpdateTransfer.cancel(owner?.id) }

    override fun onBind(intent: Intent?) = null

    private fun notification(id: String, pct: Int): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, ID, Intent(this, FrontEndActivity::class.java)
            .putExtra(StoreDownloadService.EXTRA_NAV,"updates")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT), flags)
        val cancel = PendingIntent.getBroadcast(this, ID,
            Intent(this,CancelUpdateReceiver::class.java).setAction(id), flags)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_session)
            .setContentTitle("DroidDeck 업데이트")
            .setContentText(when (pct) {
                -1 -> "빌드 확인 중"
                100 -> "파일 검증 중"
                else -> "다운로드 중 · $pct%"
            })
            .setOnlyAlertOnce(true).setOngoing(true).setContentIntent(open)
            .setProgress(100,pct.coerceIn(0,100),pct !in 0..99)
            .addAction(Notification.Action.Builder(R.drawable.ic_stat_session,"취소",cancel).build()).build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val active = UpdateTransfer.current(intent?.action)
        if (active == null || active.worker != null) {
            if (owner == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        owner = active
        try {
            manager.createNotificationChannel(NotificationChannel(CHANNEL,"앱 업데이트 다운로드",
                NotificationManager.IMPORTANCE_LOW))
            startForeground(ID,notification(active.id,-1))
            main.postDelayed(deadline, LIMIT)
            active.worker = Thread({ runTransfer(active) },"apk-transfer").also { it.start() }
        } catch (_: Exception) {
            complete(active,null,"백그라운드 다운로드를 시작하지 못했어요. 다시 시도하세요.")
        }
        return START_NOT_STICKY
    }

    private fun runTransfer(active: UpdateTransfer.Task) {
        var output: UpdateTransfer.Ready? = null
        var last = -1
        val result = runCatching {
            val wake = requireNotNull(getSystemService(PowerManager::class.java))
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"DroidDeck:Update")
            wake.acquire(LIMIT)
            try {
                AiGameGate.work {
                    check(!active.cancelled)
                    output = active.work(applicationContext) { pct ->
                        check(!active.cancelled)
                        if (last != pct) {
                            last = pct
                            main.post {
                                if (owner === active && !active.cancelled) {
                                    UpdateTransfer.progress(active,pct)
                                    if (pct % 5 == 0) runCatching { manager.notify(ID,notification(active.id,pct)) }
                                }
                            }
                        }
                    }
                }
            } finally { runCatching { if (wake.isHeld) wake.release() } }
        }
        if (result.isFailure && output?.offer != null) output?.file?.delete()
        val failure = result.exceptionOrNull()
        val message = if (failure is PreviewDownload.Unavailable)
            "Preview 다운로드 실패 · 같은 빌드의 ZIP을 직접 선택하세요. [${failure.message}]"
        else if (failure is PreviewSource.RateLimited)
            "GitHub 조회 한도 초과 · 약 ${(failure.waitSeconds + 59L) / 60L}분 뒤 확인하거나 GitHub를 연결하세요."
        else "업데이트 다운로드 또는 검증 실패 · 네트워크와 저장 공간을 확인한 뒤 다시 선택하세요."
        main.post { complete(active,if (result.isSuccess) output else null,message) }
    }

    private fun complete(active: UpdateTransfer.Task, ready: UpdateTransfer.Ready?, error: String) {
        UpdateTransfer.finish(applicationContext,active,ready,error)
        if (owner !== active) return
        owner = null
        main.removeCallbacks(deadline)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        main.removeCallbacks(deadline)
        UpdateTransfer.cancel(owner?.id)
        owner = null
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "apk-transfer"
        const val ID = 47218
        const val LIMIT = 30 * 60 * 1000L
    }
}
