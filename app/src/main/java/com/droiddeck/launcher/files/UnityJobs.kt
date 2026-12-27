package com.droiddeck.launcher.files

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.droiddeck.launcher.session.AppEventLog
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import java.io.File
import java.util.concurrent.CancellationException

internal data class UnityTarget(val root: File, val guide: UnityToolGuide, val epic: UnitySetup.Epic?, val scope: String?)

internal enum class UnityAction(val label: String, val step: AppEventLog.Step? = null) {
    SAVE("공식 ZIP 확인 중"), REVIEW("설치 호환성 확인 중이에요."), INSTALL("설치 계획 다시 확인 중"),
    CHECK("온라인 설정 확인 중", AppEventLog.Step.ONLINE_REVIEW),
    ONLINE("온라인 설정 검토 중", AppEventLog.Step.ONLINE_REVIEW),
    CHANGE("온라인 설정 다시 확인 중", AppEventLog.Step.ONLINE_CHANGE),
    RECOVERY("복구 기록 검토 중", AppEventLog.Step.ONLINE_REVIEW),
    RESTORE("복구 계획 다시 확인 중", AppEventLog.Step.ONLINE_RECOVERY),
    PROFILE("Proton 로더 설정 확인 중", AppEventLog.Step.UNITY_PROFILE), LAUNCH("로더 실행 기록 확인 중")
}

// Only a review returned by this exact target can authorize a write. Consent
// lives in the one request, never in the retained review or interruption marker.
internal class UnityResult(val message: String = "", val plan: UnitySetup.Plan? = null, val online: UnitySetup.OnlineReview? = null,
                          val recovery: UnitySetup.RecoveryReview? = null, val loaderOwned: Boolean = false,
                          val launch: UnityLaunchStatus.Result? = null) {
    val review get() = plan != null || online != null || recovery != null
}

internal data class UnityRequest(val action: UnityAction, val reviewed: UnityResult? = null,
    val source: UnitySetup.Source = UnitySetup.Source.en, val google: Boolean = false,
    val offline: Boolean = false, val transfer: Boolean = false, val loader: Boolean = false,
    val restoring: Boolean = false)

internal typealias UnityTask = LocalJobCoordinator<UnityTarget,UnityResult>.Task
internal typealias UnityFetch = (UnityRelease, () -> Unit, (Int) -> Unit) -> ByteArray

internal object UnityJobs {
    const val LIMIT = 10 * 60_000L
    const val CANCELLED = "번역 도구 작업을 중단했어요. 설치 상태를 다시 확인하세요."
    const val MEMORY = "메모리가 부족해 번역 도구 작업을 중단했어요."
    const val START_FAILED = "백그라운드 작업을 시작하지 못했어요. 화면을 열고 다시 시도하세요."
    const val COMMIT = "승인한 변경 저장 및 검증 중 · 완료까지 기다려 주세요."
    private const val STALE = "검토한 대상이 바뀌었어요. 다시 검토하세요."
    private val jobs = LocalJobCoordinator<UnityTarget,UnityResult>(sharedAi = true, retainPrevious = false) {
        AiGameGate.cancelWorker(it)
    }
    val states = jobs.states
    private var committing: String? = null
    private var cached: Pair<UnityTarget,ByteArray>? = null

    private fun prefs(app: Context) = app.getSharedPreferences("unity-work-v1",Context.MODE_PRIVATE)
    // A process restart may lose the discovered guide. Identify the same
    // registration without persisting paths, store IDs, plans or consent.
    private fun marker(key: UnityTarget) = UnityRelease.sha(listOf(
        key.root.absolutePath,key.scope,key.epic?.id,key.epic?.exe
    ).joinToString("") { if (it == null) "-" else "${it.length}:$it" }.toByteArray())
    fun interrupted(app: Context, key: UnityTarget) = prefs(app).getBoolean(marker(key),false)
    fun pending(id: String?) = jobs.pending(id)
    fun dismiss(key: UnityTarget, result: UnityResult) = synchronized(jobs) {
        if (states.value[key]?.result === result) jobs.forget(key)
    }
    fun cancel(id: String?, reason: String = CANCELLED) = synchronized(jobs) {
        if (id != null && committing != id) jobs.cancel(id,reason)
    }

    private fun idle() = !SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE,SessionPhase.FAILED)

    fun start(context: Context, key: UnityTarget, request: UnityRequest, visible: Boolean,
              fetch: UnityFetch = { asset,check,progress -> asset.fetch(check,progress) }): String? {
        val app = context.applicationContext
        val epoch = AiGameGate.epoch()
        if (!visible || !idle()) return START_FAILED
        val task = synchronized(jobs) {
            val previous = states.value[key]?.result
            val approval = request.action in setOf(UnityAction.INSTALL,UnityAction.CHANGE,UnityAction.RESTORE)
            if (approval && (request.reviewed == null || request.reviewed !== previous)) return STALE
            if (!approval && previous?.review == true) return STALE
            jobs.reserve(key,visible,idle(),request.action.label) {
                fun record(result: AppEventLog.Result, error: Throwable? = null) {
                    request.action.step?.let { step -> runCatching { UnityOnlineEvents.record(app,step,result,error) } }
                }
                try {
                    perform(app,it,request,epoch,fetch).also { record(AppEventLog.Result.DONE) }
                } catch (e: Exception) {
                    record(if (e is CancellationException) AppEventLog.Result.STOPPED else AppEventLog.Result.FAILED,e)
                    throw e
                }
            }
        } ?: return "다른 작업이 진행 중이에요. 완료 후 다시 시도하세요."
        try {
            prefs(app).edit().putBoolean(marker(key),true).apply()
            app.startForegroundService(Intent(app,GraphicsAnalysisService::class.java).setAction(task.id))
            Handler(Looper.getMainLooper()).postDelayed({
                if (pending(task.id) === task) failStart(app,task)
            },15_000)
        } catch (_: Exception) { failStart(app,task) }
        return null
    }

    fun failStart(app: Context, task: UnityTask) = synchronized(jobs) {
        if (pending(task.id) === task) {
            prefs(app).edit().remove(marker(task.key)).apply()
            jobs.finish(task,null,START_FAILED)
        }
    }

    private fun perform(app: Context, task: UnityTask, request: UnityRequest, epoch: Long, fetch: UnityFetch): UnityResult {
        val key = task.key
        val root = key.root
        val files = app.filesDir
        val scope = key.scope
        fun checkActive() {
            task.checkActive()
            AiGameGate.check(epoch)
            if (!idle()) throw CancellationException()
        }
        // The last cancellable checkpoint and cancellation use the same lock.
        // Never interrupt a journal commit, verification or rollback.
        fun commit() = synchronized(jobs) {
            checkActive()
            committing = task.id
            task.event(WorkStage.UNITY_WRITE)
            task.progress(COMMIT)
        }
        fun download(asset: UnityRelease): ByteArray {
            checkActive()
            val stage = if (asset == UnityRelease.LOADER) WorkStage.UNITY_LOADER else WorkStage.UNITY_ZIP
            task.event(stage)
            task.progress(stage.label)
            val data = AiGameGate.work {
                checkActive()
                fetch(asset,::checkActive) { percent ->
                    checkActive()
                    task.event(stage,percent.toLong())
                    task.progress("${stage.label} $percent%")
                }
            }
            checkActive()
            asset.verify(data)
            return data
        }
        fun ownsLoader() = scope != null && UnityLoaderProfile.owned(app,root,scope)
        fun done(message: String): UnityResult {
            return UnityResult(message)
        }
        checkActive()
        check(prefs(app).edit().putBoolean(marker(key),true).commit())
        task.event(WorkStage.UNITY_CHECK)
        val review = request.reviewed
        val result = when (request.action) {
            UnityAction.REVIEW -> {
                val plan = UnitySetup.review(root,files,request.source,request.google,key.epic,::checkActive)
                UnityResult(plan = plan,loaderOwned = plan.removing && ownsLoader())
            }
            UnityAction.INSTALL -> {
                requireNotNull(review)
                val plan = requireNotNull(review.plan)
                require(plan.removing || request.offline && (!plan.google || request.transfer))
                val enable = request.loader && plan.clean && !plan.removing && scope != null
                require(UnitySetup.review(root,files,plan.source,plan.google,plan.epic,::checkActive) == plan)
                val plugin = if (plan.removing) null else cached?.takeIf { it.first == key }?.second ?: download(UnityRelease.MONO)
                val loader = if (plan.clean && !plan.removing) download(UnityRelease.LOADER) else null
                checkActive()
                synchronized(SessionState.startLock) {
                    checkActive()
                    val restore = plan.removing && ownsLoader()
                    require(restore == review.loaderOwned)
                    UnitySetup.approve(root,files,plan,plugin,request.offline,request.transfer,loader) {
                        commit()
                        if (restore) UnityLoaderProfile.apply(app,root,requireNotNull(scope),true)
                    }
                    if (enable) {
                        try {
                            UnityLoaderProfile.apply(app,root,requireNotNull(scope),false)
                            runCatching { UnityOnlineEvents.record(app,AppEventLog.Step.UNITY_PROFILE,AppEventLog.Result.DONE) }
                        } catch (e: Exception) {
                            // Files were installed, but the loader is not verified. Preserve this partial outcome.
                            runCatching { UnityOnlineEvents.record(app,AppEventLog.Step.UNITY_PROFILE,AppEventLog.Result.PARTIAL,e) }
                            val reason = (e as? UnityLoaderProfile.Blocked)?.userText ?: "실행 프로필을 확인하세요. [DD-XUNITY-PROFILE]"
                            return done("설치 파일 검증 완료 · $reason")
                        }
                    }
                }
                done(when {
                    plan.removing -> "설치한 파일을 제거했어요."
                    enable -> "설치 파일과 이 게임의 Proton 로더 설정 완료 · 실제 게임 실행 확인 필요."
                    else -> "설치 파일 검증 완료 · 게임 실행과 번역 작동은 아직 확인하지 않았어요."
                })
            }
            UnityAction.SAVE -> {
                require(UnityToolGuide.detect(root) == key.guide)
                val asset = requireNotNull(key.guide.runtime.release)
                val data = download(asset)
                commit()
                UnityDownloads.save(app,asset,data)
                cached = key to data
                done("다운로드 폴더에 검증한 ZIP을 저장했어요. 게임은 변경하지 않았어요.")
            }
            UnityAction.LAUNCH -> UnityResult(launch = UnitySetup.inspectLaunch(root,files))
            UnityAction.CHECK -> { UnitySetup.inspectOnline(root,files); UnityResult() }
            UnityAction.ONLINE -> UnityResult(online = UnitySetup.reviewOnline(root,files,request.google))
            UnityAction.CHANGE -> {
                val online = requireNotNull(review?.online)
                UnitySetup.changeOnline(root,files,online,request.transfer,request.offline,::checkActive,::commit,::download)
                done(if (online.enable) "온라인 번역 설정 완료 · 게임을 시작해 실제 번역을 확인하세요."
                    else "온라인 번역을 껐어요. 기존 번역 파일을 보존했어요.")
            }
            UnityAction.RECOVERY -> UnityResult(recovery = UnitySetup.reviewRecovery(root,files))
            UnityAction.RESTORE -> {
                val recovery = requireNotNull(review?.recovery)
                require(!recovery.restoreEnabled || request.offline && request.transfer)
                synchronized(SessionState.startLock) {
                    commit()
                    UnitySetup.recoverOnline(root,files,recovery)
                }
                done("중단된 온라인 번역 설정을 원래대로 복구했어요.")
            }
            UnityAction.PROFILE -> {
                synchronized(SessionState.startLock) {
                    checkActive()
                    UnityLoaderProfile.apply(app,root,requireNotNull(scope),request.restoring,::commit)
                }
                done(if (request.restoring) "이 게임의 로더 설정을 복원했어요."
                    else "이 게임의 Proton 로더 설정 적용 완료 · 실제 실행 기록을 확인하세요.")
            }
        }
        if (synchronized(jobs) { committing != task.id }) checkActive()
        return result
    }

    fun execute(app: Context, task: UnityTask, finished: () -> Unit) {
        val worker = Thread({
            var result: UnityResult? = null
            var failure: Throwable? = null
            try {
                result = task.work(task)
            } catch (e: Exception) { failure = e }
              catch (e: OutOfMemoryError) { failure = e }
            try {
                synchronized(jobs) {
                    val stopped = task.cancellation != null || failure is CancellationException
                    val message = when (val e = failure) {
                        null -> result?.message.orEmpty()
                        is CancellationException -> CANCELLED
                        is UnitySetup.Blocked -> e.userText
                        is UnityLoaderProfile.Blocked -> e.userText
                        is OnlineFailure, is UnityRelease.Failure -> e.message.orEmpty()
                        is OutOfMemoryError -> MEMORY
                        else -> "파일 상태와 설치 기록을 확인하고 다시 검토하세요. [DD-XUNITY-READ]"
                    }
                    val outcome = when {
                        stopped -> WorkStage.CANCELLED
                        failure != null -> WorkStage.FAILED
                        result?.review == true -> WorkStage.REVIEW
                        else -> WorkStage.DONE
                    }
                    if (committing == task.id) committing = null
                    runCatching { prefs(app).edit().remove(marker(task.key)).apply() }
                    jobs.finish(task,result,message,outcome)
                }
            } finally { finished() }
        }, "unity-tool")
        if (jobs.attach(task,worker)) worker.start()
    }
}
