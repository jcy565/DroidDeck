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
        HanpaJobs.jobs.cancel(intent.action, HanpaJobs.CANCELLED)
        ModelDownloads.foreground.cancel(intent.action,null)
        UnityJobs.cancel(intent.action)
        ModDraftJobs.jobs.cancel(intent.action,ModDraftJobs.CANCELLED)
        ChatJobs.jobs.cancel(intent.action,ChatJobs.CANCELLED)
    }
}

/** Foreground host for local jobs. XUnity writes require an approved, target-bound request. */
class GraphicsAnalysisService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val manager get() = requireNotNull(getSystemService(NotificationManager::class.java))
    private enum class Kind { GRAPHICS, HANPA, MODEL, UNITY, CHAT, MOD }
    private class Run(val id: String, val title: String, val kind: Kind,
                      val state: () -> LocalJobCoordinator.State<*>?,
                      val cancel: (String?) -> Unit,
                      val execute: (() -> Unit) -> Unit, val fail: () -> Unit)

    private fun pending(id: String?): Run? {
        val app = applicationContext
        ModDraftJobs.jobs.pending(id)?.let { task ->
            return Run(task.id, "내장 AI 모드 초안", Kind.MOD, { ModDraftJobs.jobs.states.value[task.key] },
                { ModDraftJobs.jobs.cancel(task.id,it ?: ModDraftJobs.CANCELLED) },
                { ModDraftJobs.execute(task,it) }, { ModDraftJobs.fail(task) })
        }
        ChatJobs.jobs.pending(id)?.let { task ->
            return Run(task.id, "내장 AI 대화", Kind.CHAT, { ChatJobs.jobs.states.value[task.key] },
                { ChatJobs.jobs.cancel(task.id,it ?: ChatJobs.CANCELLED) },
                { ChatJobs.execute(app,task,it) }, { ChatJobs.fail(task) })
        }
        UnityJobs.pending(id)?.let { task ->
            return Run(task.id, "Unity 번역 도구", Kind.UNITY, { UnityJobs.states.value[task.key] },
                { UnityJobs.cancel(task.id,it ?: UnityJobs.CANCELLED) },
                { UnityJobs.execute(app,task,it) }, { UnityJobs.failStart(app,task) })
        }
        val models = ModelDownloads.foreground
        models.pending(id)?.let { task ->
            return Run(task.id, "내장 AI 모델", Kind.MODEL,
                { models.notification(task,SystemClock.elapsedRealtime()) },
                { models.cancel(task.id,it) }, { models.execute(task,it) }, { models.fail(task) })
        }
        HanpaJobs.jobs.pending(id)?.let { task ->
            return Run(task.id, "오프라인 한패 제작", Kind.HANPA, { HanpaJobs.jobs.states.value[task.key] },
                { HanpaJobs.jobs.cancel(task.id,it ?: HanpaJobs.CANCELLED) },
                { HanpaJobs.execute(app,task,it) }, { HanpaJobs.failStart(app,task) })
        }
        GraphicsJobs.jobs.pending(id)?.let { task ->
            return Run(task.id, "게임 그래픽 분석", Kind.GRAPHICS, { GraphicsJobs.jobs.states.value[task.key] },
                { GraphicsJobs.jobs.cancel(task.id,it ?: GraphicsJobs.CANCELLED) },
                { GraphicsJobs.execute(app,task,it) }, { GraphicsJobs.failStart(app,task) })
        }
        return null
    }
    private var owner: Run? = null
    private var wake: android.os.PowerManager.WakeLock? = null
    private fun releaseWake() {
        wake?.let { runCatching { if (it.isHeld) it.release() } }
        wake = null
    }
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
            .setContentTitle(owner?.title).setContentText(message)
            .setOnlyAlertOnce(true).setOngoing(true).setContentIntent(open)
            .apply {
                val pct = if (owner?.kind == Kind.MODEL) ModelDownloads.state.value.percent else null
                setProgress(100,pct ?: 0,pct == null)
            }
            .apply {
                if (owner?.kind != Kind.UNITY || message != UnityJobs.COMMIT)
                    addAction(Notification.Action.Builder(R.drawable.ic_stat_session,"취소",stop).build())
            }.build()
    }

    private val monitor = object : Runnable {
        override fun run() {
            val task = owner ?: return
            val state = task.state()?.takeIf { it.id == task.id } ?: return
            if (!state.stopping) {
                val memory = ActivityManager.MemoryInfo()
                val reason = runCatching {
                    requireNotNull(getSystemService(ActivityManager::class.java)).getMemoryInfo(memory)
                    val elapsed = SystemClock.elapsedRealtime() - started
                    when (task.kind) {
                        Kind.MOD -> when {
                            SessionState.running -> ModDraftJobs.GAME
                            memory.lowMemory || memory.availMem <= memory.threshold -> ModDraftJobs.MEMORY
                            elapsed >= ChatJobs.LIMIT -> "모드 초안 제작 시간이 초과됐어요."
                            else -> null
                        }
                        Kind.CHAT -> ChatJobs.stopReason(SessionState.running,memory.lowMemory,memory.availMem,memory.threshold,elapsed)
                        Kind.UNITY -> when {
                            SessionState.running -> UnityJobs.CANCELLED
                            memory.lowMemory || memory.availMem <= memory.threshold -> UnityJobs.MEMORY
                            elapsed >= UnityJobs.LIMIT -> "시간 초과 · 설치 상태를 다시 확인하세요."
                            else -> null
                        }
                        Kind.HANPA -> HanpaJobs.stopReason(SessionState.running,memory.lowMemory,memory.availMem,memory.threshold,elapsed)
                        Kind.GRAPHICS -> GraphicsJobs.stopReason(SessionState.running,memory.lowMemory,memory.availMem,memory.threshold,elapsed,state.log)
                        Kind.MODEL -> ModelForeground.stopReason(SessionState.running,memory.lowMemory,memory.availMem,memory.threshold,elapsed)
                    }
                }.getOrDefault(when (task.kind) {
                    Kind.MOD -> ModDraftJobs.MEMORY
                    Kind.CHAT -> ChatJobs.MEMORY
                    Kind.UNITY -> UnityJobs.MEMORY
                    Kind.HANPA -> HanpaJobs.MEMORY
                    Kind.GRAPHICS -> GraphicsJobs.MEMORY
                    Kind.MODEL -> ModelForeground.MEMORY
                })
                if (reason != null) task.cancel(reason)
            }
            if (last != state.message) {
                last = state.message
                runCatching { manager.notify(ID, notification(task.id, last)) }
            }
            main.postDelayed(this, 1000)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val task = pending(intent?.action)
        if (task == null) {
            if (owner == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        releaseWake()
        owner = task
        main.removeCallbacks(monitor)
        try {
            manager.createNotificationChannel(NotificationChannel(CHANNEL,"게임 분석 · 한패 · 모델 작업",
                NotificationManager.IMPORTANCE_LOW))
            last = requireNotNull(task.state()).message
            startForeground(ID, notification(task.id,last))
            val power = requireNotNull(getSystemService(android.os.PowerManager::class.java))
            wake = power.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK,"DroidDeck:LocalTransfer")
            // Match the existing service guard for every job, including a Hanpa batch.
            // Release on completion, cancellation/termination, and service destruction.
            wake?.acquire(when (task.kind) {
                Kind.GRAPHICS -> GraphicsJobs.SERVICE_LIMIT
                Kind.HANPA -> HanpaJobs.LIMIT
                Kind.CHAT, Kind.MOD -> ChatJobs.LIMIT
                Kind.UNITY -> UnityJobs.LIMIT
                Kind.MODEL -> ModelForeground.LIMIT
            })
            started = SystemClock.elapsedRealtime()
            monitor.run()
            task.execute { main.post { close(task) } }
        } catch (_: Exception) {
            task.fail()
            close(task)
        }
        return START_NOT_STICKY
    }

    private fun close(task: Run) {
        if (owner !== task) return
        releaseWake()
        owner = null
        main.removeCallbacks(monitor)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        main.removeCallbacks(monitor)
        owner?.cancel?.invoke(null)
        releaseWake()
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
