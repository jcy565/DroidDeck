package com.droiddeck.launcher.files

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.droiddeck.launcher.FrontEndActivity
import com.droiddeck.launcher.R
import com.droiddeck.launcher.session.SessionState

class CancelGraphicsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        GraphicsJobs.jobs.cancel(intent.action, GraphicsJobs.CANCELLED)
    }
}

/** Processes local settings only. Application and restoration stay in the review UI. */
class GraphicsAnalysisService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val manager get() = requireNotNull(getSystemService(NotificationManager::class.java))
    private var owner: GraphicsTask? = null
    private var started = 0L
    private var last = ""

    override fun onBind(intent: Intent?) = null

    private fun notification(id: String, message: String): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val stop = PendingIntent.getBroadcast(this, ID, Intent(this, CancelGraphicsReceiver::class.java)
            .setAction(id), flags)
        val open = PendingIntent.getActivity(this, ID, Intent(this, FrontEndActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),flags)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_session)
            .apply {
                if (android.os.Build.VERSION.SDK_INT >= 31)
                    setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            }
            .setContentTitle("게임 그래픽 분석").setContentText(message)
            .setOnlyAlertOnce(true).setOngoing(true).setContentIntent(open)
            .setProgress(0,0,true)
            .addAction(Notification.Action.Builder(R.drawable.ic_stat_session,"취소",stop).build()).build()
    }

    private val monitor = object : Runnable {
        override fun run() {
            val task = owner ?: return
            val state = GraphicsJobs.jobs.states.value[task.key]?.takeIf { it.id == task.id } ?: return
            if (!state.stopping) {
                val memory = ActivityManager.MemoryInfo()
                val reason = runCatching {
                    requireNotNull(getSystemService(ActivityManager::class.java)).getMemoryInfo(memory)
                    GraphicsJobs.stopReason(SessionState.running, memory.lowMemory, memory.availMem,
                        memory.threshold, SystemClock.elapsedRealtime() - started)
                }.getOrDefault(GraphicsJobs.MEMORY)
                if (reason != null) GraphicsJobs.jobs.cancel(task.id, reason)
            }
            if (last != state.message) {
                last = state.message
                runCatching { manager.notify(ID, notification(task.id, last)) }
            }
            main.postDelayed(this, 1000)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val task = GraphicsJobs.jobs.pending(intent?.action)
        if (task == null) {
            if (owner == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        owner = task
        main.removeCallbacks(monitor)
        try {
            manager.createNotificationChannel(NotificationChannel(CHANNEL,"게임 그래픽 분석",
                NotificationManager.IMPORTANCE_LOW))
            last = "게임 설정 파일 분석 중"
            startForeground(ID, notification(task.id,last))
            started = SystemClock.elapsedRealtime()
            monitor.run()
            GraphicsJobs.execute(applicationContext,task) { main.post { close(task) } }
        } catch (_: Exception) {
            GraphicsJobs.failStart(applicationContext,task)
            close(task)
        }
        return START_NOT_STICKY
    }

    private fun close(task: GraphicsTask) {
        if (owner !== task) return
        owner = null
        main.removeCallbacks(monitor)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        main.removeCallbacks(monitor)
        GraphicsJobs.jobs.cancel(owner?.id, GraphicsJobs.CANCELLED)
        owner = null
        super.onDestroy()
    }

    internal companion object {
        fun notificationsVisible(context: Context) = runCatching {
            val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
            manager.areNotificationsEnabled() &&
                manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }.getOrDefault(false)

        const val ID = 47239
        const val CHANNEL = "local-graphics-analysis"
    }
}
