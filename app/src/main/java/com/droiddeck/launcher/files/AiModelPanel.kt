package com.droiddeck.launcher.files

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale
import com.droiddeck.launcher.session.AppEventLog
import com.droiddeck.launcher.session.SessionState

internal fun aiModelProgressText(percent: Int, bytes: Long, speed: Double): String =
    "$percent% · ${(100 - percent) * bytes / 104857600L} MiB 남음 · " +
        String.format(Locale.ROOT, "%.1f MiB/s", speed)

internal enum class VerificationStep(val title: String) {
    FILE("저장된 모델 무결성 확인"), PREPARE("기기 검증 준비"), NAME("1/3 · 이름 변수 번역"), COUNT("2/3 · 숫자 변수 번역"),
    EDIT("3/3 · 설정 변경 시험"), SAVE("검증 결과 저장")
}

internal data class VerificationProgress(val step: VerificationStep, val started: Long, val since: Long) {
    fun label(now: Long): String {
        val total = (now - started).coerceAtLeast(0) / 1000
        val current = (now - since).coerceAtLeast(0) / 1000
        return "${step.title} · 이번 단계 ${current}초 · 전체 ${total}초"
    }
}

@Composable
internal fun VerificationStatus(progress: VerificationProgress) {
    var now by remember(progress) { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(progress) {
        while (isActive) {
            delay(1000)
            now = android.os.SystemClock.elapsedRealtime()
        }
    }
    Text(progress.label(now))
}

internal class ModelTransfer(private val scope: CoroutineScope) {
    data class State(val busy: Boolean = false, val paused: Boolean = false,
                     val progress: String? = null, val message: String = "", val revision: Int = 0,
                     val verification: VerificationProgress? = null,
                     val target: String? = null, val percent: Int? = null, val downloading: Boolean = false,
                     val log: WorkLog? = null)
    private val current = MutableStateFlow(State())
    val state: kotlinx.coroutines.flow.StateFlow<State> get() = current
    private var active: Job? = null

    fun start(automatic: Boolean, block: suspend ModelTransfer.() -> Unit): Job? =
        prepare(automatic,block = block)?.also { it.start() }

    @Synchronized fun prepare(automatic: Boolean, id: String? = null, block: suspend ModelTransfer.() -> Unit): Job? {
        if (active != null || automatic && current.value.paused) return null
        current.value = State(busy = true, revision = current.value.revision,
            log = id?.let { WorkLog(it).record(WorkStage.QUEUED) })
        val job = scope.launch(start = CoroutineStart.LAZY) { block() }
        active = job
        job.invokeOnCompletion { cause ->
            synchronized(this) {
                active = null
                val old = current.value
                current.value = old.copy(busy = false, verification = null, revision = old.revision + 1,
                    log = old.log?.record(if (old.paused || cause is CancellationException) WorkStage.CANCELLED else WorkStage.ENDED),
                    progress = if (old.paused) old.progress else null,
                    message = when {
                        old.paused -> old.message
                        cause is CancellationException -> "AI 모델 작업이 중단되었습니다."
                        else -> old.message
                    })
            }
        }
        return job
    }

    @Synchronized fun pause(reason: String = "일시중지됨 · 설치 버튼을 누르면 이어서 확인합니다.") {
        val job = active ?: return
        current.value = current.value.copy(paused = true, message = reason)
        job.cancel()
    }

    @Synchronized fun target(model: AiModelCatalog.Model) {
        current.value = current.value.copy(target = "${model.name} · ${ModelResourceSummary.format(model.size)}")
    }

    @Synchronized fun downloading() {
        val old = current.value
        if (old.busy && !old.paused) current.value = old.copy(verification = null, downloading = true,
            progress = null, percent = null, log = old.log?.record(WorkStage.DOWNLOAD))
    }

    @Synchronized fun downloadProgress(percent: Int, bytes: Long, speed: Double) {
        if (!current.value.paused) current.value = current.value.copy(percent = percent,
            log = current.value.log?.record(WorkStage.DOWNLOAD,percent.toLong()),
            progress = aiModelProgressText(percent,bytes,speed))
    }

    @Synchronized fun verifying(step: VerificationStep, now: Long = android.os.SystemClock.elapsedRealtime()) {
        val old = current.value
        if (old.busy && !old.paused) current.value = old.copy(progress = null, percent = null, downloading = false,
            log = old.log?.record(when (step) {
                VerificationStep.FILE -> WorkStage.INTEGRITY
                VerificationStep.PREPARE -> WorkStage.TEST
                VerificationStep.NAME -> WorkStage.NAME
                VerificationStep.COUNT -> WorkStage.COUNT
                VerificationStep.EDIT -> WorkStage.EDIT
                VerificationStep.SAVE -> WorkStage.SAVE
            }),
            verification = VerificationProgress(step, old.verification?.started ?: now, now))
    }

    // Local file hashing is not a Binder inference event. Accept only observed
    // percentage during the current FILE stage; never invent a cached check.
    @Synchronized fun integrityProgress(percent: Long) {
        val old = current.value
        if (!old.busy || old.paused || old.verification?.step != VerificationStep.FILE ||
            percent !in 0L..100L || percent <= (old.percent?.toLong() ?: -1L)) return
        current.value = old.copy(percent = percent.toInt(),
            progress = "저장된 모델 무결성 확인 · $percent%",
            log = old.log?.record(WorkStage.INTEGRITY, percent))
    }

    // Binder events contain only known stages and observed counters. A cancelled
    // transfer must not accept a late native callback or display stale progress.
    @Synchronized fun inferenceEvent(stage: WorkStage, count: Long? = null) {
        val old = current.value
        if (!old.busy || old.paused || old.log == null) return
        if (stage == WorkStage.INTEGRITY) {
            // The actual conversation probe forwards local-file progress before native
            // inference. Do not reject a legitimate cold-cache hash as an AI failure.
            // A saved-model verification has its own FILE progress path.
            if (old.verification != null || count == null || count !in 0L..100L ||
                old.log.entries.lastOrNull()?.stage !in setOf(WorkStage.PREPARE, WorkStage.INTEGRITY)) return
        } else require(stage in setOf(WorkStage.PREPARE, WorkStage.LOAD, WorkStage.INPUT, WorkStage.CONTEXT,
            WorkStage.PROMPT, WorkStage.GENERATE, WorkStage.ANSWER, WorkStage.DONE, WorkStage.FAILED))
        current.value = old.copy(log = old.log.record(stage,count))
    }

    @Synchronized fun status(text: String, progress: Boolean = false) {
        val old = current.value
        if (!old.paused) current.value = if (progress) old.copy(progress = text) else old.copy(message = text)
    }
}

// Only the application context and process scope survive a change of screen.
internal object ModelDownloads {
    private val owner = ModelTransfer(CoroutineScope(SupervisorJob() + Dispatchers.IO))
    val state get() = owner.state
    val foreground = ModelForeground(owner)
    fun pause() {
        if (!foreground.pauseCurrent()) owner.pause()
    }
    fun start(context: Context, checkOnly: Boolean, visible: Boolean, verifySaved: Boolean = false,
              useLight: Boolean? = null) {
        require(useLight == null || (!checkOnly && !verifySaved))
        val ctx = context.applicationContext
        require(!checkOnly || !verifySaved)
        val action = when {
            verifySaved -> ModelAction.VERIFY
            useLight == true -> ModelAction.LIGHT
            useLight == false -> ModelAction.STANDARD
            else -> ModelAction.UPDATE
        }
        foreground.request(ctx,action,checkOnly,visible) { job, epoch, commit ->
            update(ctx,checkOnly,epoch,verifySaved,useLight,job,commit)
        }
    }

    fun deleteUnused(context: Context, model: HighQualityAiModel.StoredModel, visible: Boolean) {
        val ctx = context.applicationContext
        foreground.request(ctx,ModelAction.DELETE,false,visible) { job,epoch,commit ->
            status(model.label(ctx) + " · 삭제 확인 중")
            try {
                val bytes = synchronized(SessionState.startLock) {
                    job.ensureActive()
                    AiGameGate.check(epoch)
                    // The file list and selected model must still match the reviewed state.
                    require(HighQualityAiModel.storedModels(ctx).singleOrNull { it.sha == model.sha } == model) {
                        "파일 상태가 바뀌었어요. 삭제 대상을 다시 확인하세요."
                    }
                    require(AiModelCatalog.selected(ctx).sha != model.sha) { "현재 사용 중인 모델은 삭제할 수 없어요." }
                    commit()
                    HighQualityAiModel.deleteUnused(ctx,model.sha)
                }
                status("미사용 모델 파일 삭제 완료 · ${ModelResourceSummary.format(bytes)}")
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { status("모델 파일을 삭제하지 못했어요. 대상과 현재 사용 중인 모델을 다시 확인하세요.") }
        }
    }

    fun testConversation(context: Context, visible: Boolean) {
        foreground.conversation(context, visible)
    }

    private fun ModelTransfer.update(ctx: Context, checkOnly: Boolean, epoch: Long, verifySaved: Boolean, useLight: Boolean?,
                                     owner: Job, commit: () -> Unit) {
        var step = AppEventLog.Step.LOOKUP
        var targetName: String? = null
        try {
            AiGameGate.check(epoch)
            owner.ensureActive()
            if (checkOnly) {
                val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                if (cm.activeNetwork == null || cm.isActiveNetworkMetered) {
                    status("자동 다운로드는 비종량제 연결에서만 진행합니다.")
                    return
                }
            }
            if (!verifySaved) status("모델 목록 확인 중")
            val (offered, offeredEnvelope) = run {
                if (useLight != null) return@run (if (useLight) AiModelCatalog.light else AiModelCatalog.standard(ctx)) to null
                if (verifySaved) return@run AiModelCatalog.selected(ctx) to null
                try { AiModelCatalog.candidate(ctx) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { AiModelCatalog.selected(ctx) to null }
            }
            AiGameGate.check(epoch)
            owner.ensureActive()
            val candidate = offered
            targetName = candidate.name
            target(candidate)
            val envelope = offeredEnvelope
            if (envelope == null) {
                val intact = run {
                    AiGameGate.check(epoch)
                    if (HighQualityAiModel.tested(ctx,candidate)) {
                        step = AppEventLog.Step.VERIFY
                        verifying(VerificationStep.FILE)
                        HighQualityAiModel.verifiedFileObserved(ctx,candidate,
                            { owner.ensureActive(); AiGameGate.check(epoch) }, { count -> integrityProgress(count) }) != null
                    } else false
                }

                if (intact) {
                    if (useLight != null) synchronized(SessionState.startLock) {
                        owner.ensureActive()
                        AiGameGate.check(epoch)
                        commit()
                        AppEventLog.modelCheck(AppEventLog.Hint.MODEL_ACTIVATE) {
                            AiModelCatalog.selectTestedProfile(ctx, useLight, candidate)
                        }
                    }
                    status("${candidate.name} 사용 가능"); return
                }
            }
            if (OfflineAi.availableRam(ctx) < 1024L * 1024 * 1024) {
                AppEventLog.record(ctx, AppEventLog.Work.MODEL, AppEventLog.Step.VERIFY,
                    AppEventLog.Result.FAILED, AppEventLog.Hint.MEMORY)
                status("고성능 AI 설치 시험에 필요한 메모리가 부족합니다. 다른 앱을 닫은 뒤 다시 시도하세요."); return
            }
            val finished = run {
                AiGameGate.check(epoch)
                if (verifySaved) {
                    step = AppEventLog.Step.VERIFY
                    verifying(VerificationStep.FILE)
                    val file = AiGameGate.work {
                        HighQualityAiModel.verifiedFileObserved(ctx, candidate,
                            { owner.ensureActive(); AiGameGate.check(epoch) }, { count -> integrityProgress(count) })
                    }
                    if (file == null) throw AppEventLog.ModelFailure(AppEventLog.Hint.MODEL_FILE)
                } else {
                    val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                    if (checkOnly && (cm.activeNetwork == null || cm.isActiveNetworkMetered)) {
                        status("자동 다운로드는 비종량제 연결에서만 진행합니다."); return@run false
                    }
                    var started = 0L
                    var initial = -1
                    var nextNetworkCheck = 0L
                    HighQualityAiModel.transferObserved(ctx, candidate, checkpoint = {
                        owner.ensureActive()
                        if (checkOnly && android.os.SystemClock.elapsedRealtime() >= nextNetworkCheck) {
                            if (cm.activeNetwork == null || cm.isActiveNetworkMetered)
                                throw CancellationException("비종량제 연결 종료")
                            nextNetworkCheck = android.os.SystemClock.elapsedRealtime() + 1000L
                        }
                    }, onTransfer = {
                        owner.ensureActive()
                        AiGameGate.check(epoch)
                        step = AppEventLog.Step.DOWNLOAD
                        downloading()
                        status("${candidate.name} 다운로드 및 검증 중")
                        started = System.nanoTime()
                    }, integrity = { count ->
                        owner.ensureActive()
                        AiGameGate.check(epoch)
                        if (count == 0L) {
                            step = AppEventLog.Step.VERIFY
                            verifying(VerificationStep.FILE)
                            status("${candidate.name} 저장된 파일 확인 중")
                        }
                        integrityProgress(count)
                    }) { pct ->
                        owner.ensureActive()
                        if (initial < 0) initial = pct
                        val seconds = (System.nanoTime() - started).coerceAtLeast(1L) / 1e9
                        val speed = (pct - initial) * candidate.size / 100.0 / seconds / 1048576
                        downloadProgress(pct, candidate.size, speed)
                    }
                }
                owner.ensureActive()
                AiGameGate.check(epoch)
                step = AppEventLog.Step.VERIFY
                verifying(VerificationStep.PREPARE)
                val peakRss = OfflineAi.testCandidateObserved(ctx, candidate, { verifying(it) },
                    { owner.ensureActive() }) { stage,count -> inferenceEvent(stage,count) }
                verifying(VerificationStep.SAVE)
                owner.ensureActive()
                AiGameGate.check(epoch)
                synchronized(SessionState.startLock) {
                    AiGameGate.check(epoch)
                    owner.ensureActive()
                    commit()
                    AppEventLog.modelCheck(AppEventLog.Hint.MODEL_SAVE) {
                        HighQualityAiModel.markTested(ctx, candidate, peakRss)
                    }
                    if (useLight != null) AppEventLog.modelCheck(AppEventLog.Hint.MODEL_ACTIVATE) {
                        AiModelCatalog.selectTestedProfile(ctx, useLight, candidate)
                    }
                    if (envelope != null) AppEventLog.modelCheck(AppEventLog.Hint.MODEL_ACTIVATE) {
                        AiModelCatalog.activate(ctx, envelope, candidate)
                    }
                }
                AiGameGate.check(epoch)
                true
            }
            if (!finished) return
            val peak = HighQualityAiModel.measuredPeak(ctx, candidate)
            status("모델 시험 완료 · 최대 관측 RSS %.2f GB · 게임 실행 시 추론 중지".format(peak / 1_000_000_000.0))
            AppEventLog.record(ctx, AppEventLog.Work.MODEL, step, AppEventLog.Result.DONE)
        } catch (e: CancellationException) {
            AppEventLog.record(ctx, AppEventLog.Work.MODEL, step, AppEventLog.Result.STOPPED)
            status("AI 모델 작업이 중단되었습니다.")
            throw e
        } catch (e: Exception) {
            val hint = AppEventLog.hint(e)
            val progress = state.value.verification.takeIf { step == AppEventLog.Step.VERIFY }
            val phase = progress?.let { AppEventLog.ModelPhase.valueOf(it.step.name) }
            val seconds = progress?.let { (android.os.SystemClock.elapsedRealtime() - it.since).coerceAtLeast(0) / 1000 }
            val code = AppEventLog.errorCode(AppEventLog.Work.MODEL, step, AppEventLog.Result.FAILED, hint, phase)
            AppEventLog.record(ctx, AppEventLog.Work.MODEL, step, AppEventLog.Result.FAILED, hint, phase, seconds)
            val next = if (hint == AppEventLog.Hint.WORKER_LOW_MEMORY && AiModelCatalog.selected(ctx) != AiModelCatalog.light)
                " 유튜브나 작은 화면 재생을 끄고 재검증하거나 경량 모델을 선택할 수 있어요." else ""
            status((targetName?.let { "$it · " } ?: "") + "${step.title} 실패 [$code] · ${hint.title}$next 설정의 앱 로그에서 확인할 수 있어요.")
        }
    }
}

@Composable
internal fun AiModelPanel(sessionRunning: Boolean, onReadyChanged: (Boolean) -> Unit = {}) {
    val ctx = LocalContext.current.applicationContext
    val prefs = remember { ctx.getSharedPreferences("ai_model_ui", Context.MODE_PRIVATE) }
    val state by ModelDownloads.state.collectAsState()
    val busy = state.busy
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    fun visible() = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    val interrupted = remember(state.revision,busy) { if (busy) null else ModelForeground.interrupted(ctx) }
    val selected = remember(state.revision) { AiModelCatalog.selected(ctx) }
    val installed = remember(state.revision) { HighQualityAiModel.tested(ctx, selected) }
    var resourceRefresh by remember { mutableIntStateOf(0) }
    val resources by produceState<ModelResourceSummary?>(null, ctx, state.revision, resourceRefresh) {
        value = withContext(Dispatchers.IO) {
            val memory = runCatching {
                ctx.getSystemService(android.app.ActivityManager::class.java)?.let { manager ->
                    android.app.ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
                }
            }.getOrNull()
            ModelResourceSummary(
                storageBytes = runCatching { ctx.noBackupFilesDir.usableSpace }.getOrNull(),
                availableRamBytes = memory?.availMem,
                lowMemory = memory?.lowMemory == true,
                totalRamBytes = memory?.totalMem,
                lowMemoryThresholdBytes = memory?.threshold,
            )
        }
    }
    val stored by produceState<List<HighQualityAiModel.StoredModel>>(emptyList(),ctx,state.revision,resourceRefresh) {
        value = withContext(Dispatchers.IO) { runCatching { HighQualityAiModel.storedModels(ctx) }.getOrDefault(emptyList()) }
    }
    var deleteReview by remember(selected.sha) { mutableStateOf<HighQualityAiModel.StoredModel?>(null) }
    var automatic by remember { mutableStateOf(prefs.getBoolean("automatic", true)) }
    LaunchedEffect(installed) { onReadyChanged(installed) }
    LaunchedEffect(automatic, sessionRunning) {
        if (automatic && !sessionRunning && interrupted == null) ModelDownloads.start(ctx,true,visible())
    }
    Column {
        ChatGptConnectionPanel(sessionRunning)
        HorizontalDivider()
        Text("AI 모델 관리", style = MaterialTheme.typography.titleMedium)
        Text(selected.name + " · " + ModelResourceSummary.format(selected.size) + when {
            installed -> " · 검증 완료"
            HighQualityAiModel.installed(ctx, selected) -> " · 파일 있음 · 기기 검증 필요"
            else -> " · 설치 필요"
        })
        Text("모든 내장 AI 작업에 동일한 모델을 사용합니다.")
        resources?.let { info ->
            Text(info.storageLabel())
            Text(info.ramLabel())
            info.totalRamLabel()?.let { Text(it) }
            info.lowMemoryThresholdLabel()?.let { Text(it) }
            Text("RAM은 측정 순간의 값이에요. Android 시스템 예비 공간이나 RAM Plus를 앱이 물리 RAM으로 전환할 수 없어요.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            info.lowMemoryAdvice()?.let { Text(it) }
        }
        Text("AI 추론 상한: ${ModelResourceSummary.format(OfflineAi.RAM_BUDGET_BYTES)} 미만 · AI에 이만큼의 RAM을 미리 확보하는 것은 아니에요.")
        val measured = remember(state.revision, selected) { HighQualityAiModel.measuredPeak(ctx, selected) }
        if (installed && measured > 0) {
            Text("지난 기기 검증에서 AI가 사용한 최대 RAM: ${ModelResourceSummary.format(measured)}")
            resources?.measuredRamComparison(measured)?.let {
                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        TextButton(enabled = !busy, onClick = { resourceRefresh++ }) { Text("여유 공간·RAM 다시 확인") }
        TextButton(enabled = installed && !busy && !sessionRunning,
            onClick = { ModelDownloads.testConversation(ctx, visible()) }) { Text("내장 AI 실제 대화 시험") }
        Text("기존 모델과 실제 대화 엔진으로 짧은 한국어 인사를 확인해요. 게임·계정 정보를 전송하지 않아요.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("AI 업데이트는 이전 모델 파일을 자동 삭제하지 않습니다.")
        val lightSelected = selected == AiModelCatalog.light
        Text(if (lightSelected) "경량 모델 사용 중 · 기존 모델 파일 유지"
            else "고성능 모델 자동 설치 및 업데이트 (비종량제 인터넷에서 AI 화면을 열 때)")
        Switch(automatic, { automatic = it; prefs.edit().putBoolean("automatic", it).apply() }, enabled = !busy && !sessionRunning)
        if (!installed && HighQualityAiModel.installed(ctx, selected)) {
            TextButton(enabled = !busy && !sessionRunning, onClick = {
                ModelDownloads.start(ctx, checkOnly = false, visible = visible(), verifySaved = true)
            }) { Text("저장된 모델만 다시 검증") }
        }
        TextButton(enabled = !busy && !sessionRunning, onClick = { ModelDownloads.start(ctx, false, visible()) }) {
            Text(if (lightSelected) "경량 모델 확인" else "고성능 모델 설치 / 업데이트 확인")
        }
        val alternate = if (lightSelected) AiModelCatalog.standard(ctx) else AiModelCatalog.light
        TextButton(enabled = !busy && !sessionRunning, onClick = {
            ModelDownloads.start(ctx, checkOnly = false, visible = visible(), useLight = !lightSelected)
        }) {
            val action = if (lightSelected) "기존 모델로 돌아가기" else "경량 모델 선택"
            Text("$action · ${alternate.name} · ${ModelResourceSummary.format(alternate.size)}" + when {
                HighQualityAiModel.tested(ctx,alternate) -> " · 검증 기록 있음 · 파일 확인 후 전환"
                HighQualityAiModel.installed(ctx,alternate) -> " · 저장된 파일 검증 후 전환"
                else -> " 다운로드"
            })
        }
        if (HighQualityAiModel.installed(ctx,alternate))
            Text("저장된 전환 대상이 손상된 경우에만 파일을 다시 받아 검증해요.")
        val unused = stored.filter { it.sha != selected.sha }
        if (unused.isNotEmpty()) {
            Text("사용하지 않는 모델 파일", style = MaterialTheme.typography.titleSmall)
            Text("저장 공간만 확보해요. 현재 사용하는 모델과 게임·설정은 변경하지 않아요.")
            unused.forEach { model ->
                Text(model.label(ctx) + " · " + ModelResourceSummary.format(model.bytes))
                TextButton(enabled = !busy && !sessionRunning && deleteReview == null, onClick = {
                    deleteReview = model
                }) { Text("삭제 검토 · " + model.label(ctx)) }
            }
        }
        deleteReview?.let { model ->
            val current = unused.singleOrNull { it.sha == model.sha }
            Text("${model.label(ctx)} 파일만 삭제할까요? 다시 사용하려면 다운로드와 검증이 필요합니다.")
            TextButton(enabled = !busy && !sessionRunning && current == model, onClick = {
                deleteReview = null
                ModelDownloads.deleteUnused(ctx,model,visible())
            }) { Text("확인 · 선택한 모델 삭제") }
            TextButton(onClick = { deleteReview = null }) { Text("모델 삭제 취소") }
        }
        if (busy) {
            state.target?.let { Text("작업 대상 · $it") }
            if (state.target != null && !GraphicsAnalysisService.notificationsVisible(ctx))
                Text("알림이 꺼져 있어요. 이 화면에서 작업을 일시중지할 수 있어요.")
            LinearProgressIndicator()
            TextButton(enabled = !state.paused, onClick = { ModelDownloads.pause() }) { Text("일시중지") }
        } else if (interrupted != null) {
            Text("이전 작업 · ${interrupted.label} · 완료를 확인하지 못했어요. 같은 작업을 다시 선택하면 저장된 파일을 먼저 확인해요.")
        }
        val status = if (state.paused) listOfNotNull(state.progress, state.message).joinToString("\n") else state.progress ?: state.message
        state.log?.let { WorkLogView(it,busy) }
        val verification = state.verification
        when {
            state.paused && busy -> Text("작업을 중지하고 있어요.")
            verification != null -> {
                VerificationStatus(verification)
                if (verification.step == VerificationStep.FILE) state.progress?.let { Text(it) }
            }
            status.isNotBlank() -> Text(status)
        }
    }
}
