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
                     val verification: VerificationProgress? = null)
    private val current = MutableStateFlow(State())
    val state: kotlinx.coroutines.flow.StateFlow<State> get() = current
    private var active: Job? = null

    @Synchronized fun start(automatic: Boolean, block: suspend ModelTransfer.() -> Unit): Job? {
        if (active != null || automatic && current.value.paused) return null
        current.value = State(busy = true, revision = current.value.revision)
        val job = scope.launch(start = CoroutineStart.LAZY) { block() }
        active = job
        job.invokeOnCompletion { cause ->
            synchronized(this) {
                active = null
                val old = current.value
                current.value = old.copy(busy = false, verification = null, revision = old.revision + 1,
                    progress = if (old.paused) old.progress else null,
                    message = when {
                        old.paused -> "일시중지됨 · 설치 버튼을 누르면 이어서 확인합니다."
                        cause is CancellationException -> "AI 모델 작업이 중단되었습니다."
                        else -> old.message
                    })
            }
        }
        job.start()
        return job
    }

    @Synchronized fun pause() {
        val job = active ?: return
        current.value = current.value.copy(paused = true)
        job.cancel()
    }

    @Synchronized fun verifying(step: VerificationStep, now: Long = android.os.SystemClock.elapsedRealtime()) {
        val old = current.value
        if (old.busy && !old.paused) current.value = old.copy(progress = null,
            verification = VerificationProgress(step, old.verification?.started ?: now, now))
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
    fun pause() = owner.pause()
    fun start(context: Context, checkOnly: Boolean, verifySaved: Boolean = false,
              useLight: Boolean? = null) {
        require(useLight == null || (!checkOnly && !verifySaved))
        val ctx = context.applicationContext
        if (SessionState.running) return
        val epoch = AiGameGate.epoch()
        owner.start(checkOnly) { update(ctx, checkOnly, epoch, verifySaved, useLight) }
    }

    fun testConversation(context: Context) {
        val ctx=context.applicationContext
        if (SessionState.running) return
        val model=AiModelCatalog.selected(ctx)
        val epoch=AiGameGate.epoch()
        owner.start(false) {
            status("${model.name} · 내장 AI 실제 대화 시험 중")
            try {
                val job=currentCoroutineContext()
                val answer=withContext(Dispatchers.IO) {
                    AiGameGate.work {
                        job.ensureActive()
                        AiGameGate.check(epoch)
                        if (AiModelCatalog.selected(ctx)!=model || !HighQualityAiModel.tested(ctx,model))
                            throw AppEventLog.ModelFailure(AppEventLog.Hint.NO_MODEL)
                        val result=LocalAiConversationProbe.answer { q,excerpt ->
                            OfflineAi.analyze(ctx,q,excerpt,chat=true,answerOnly=true,brief=true)
                        }
                        job.ensureActive()
                        AiGameGate.check(epoch)
                        result
                    }
                }
                AppEventLog.record(ctx,AppEventLog.Work.CHAT,AppEventLog.Step.LOCAL_TEST,AppEventLog.Result.DONE)
                status("${model.name} · 실제 기기 대화 시험 성공\n$answer")
            } catch(e: CancellationException) {
                AppEventLog.record(ctx,AppEventLog.Work.CHAT,AppEventLog.Step.LOCAL_TEST,AppEventLog.Result.STOPPED)
                throw e
            } catch(e: Exception) {
                val hint=AppEventLog.hint(e)
                AppEventLog.record(ctx,AppEventLog.Work.CHAT,AppEventLog.Step.LOCAL_TEST,AppEventLog.Result.FAILED,hint)
                val code=AppEventLog.errorCode(AppEventLog.Work.CHAT,AppEventLog.Step.LOCAL_TEST,AppEventLog.Result.FAILED,hint)
                status("${model.name} · 실제 대화 시험 실패 [$code] · ${hint.title}")
            }
        }
    }

    private suspend fun ModelTransfer.update(ctx: Context, checkOnly: Boolean, epoch: Long, verifySaved: Boolean, useLight: Boolean?) {
        var step = AppEventLog.Step.LOOKUP
        var targetName: String? = null
        try {
            AiGameGate.check(epoch)
            if (!verifySaved) status("모델 목록 확인 중")
            val (offered, offeredEnvelope) = withContext(Dispatchers.IO) {
                if (useLight != null) return@withContext (if (useLight) AiModelCatalog.light else AiModelCatalog.standard(ctx)) to null
                if (verifySaved) return@withContext AiModelCatalog.selected(ctx) to null
                try { AiModelCatalog.candidate(ctx) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { AiModelCatalog.selected(ctx) to null }
            }
            AiGameGate.check(epoch)
            val candidate = offered
            targetName = candidate.name
            val envelope = offeredEnvelope
            if (envelope == null) {
                val intact = withContext(Dispatchers.IO) {
                    AiGameGate.check(epoch)
                    HighQualityAiModel.readyFile(ctx, candidate) != null
                }

                if (intact) {
                    val owner = currentCoroutineContext()
                    if (useLight != null) synchronized(SessionState.startLock) {
                        owner.ensureActive()
                        AiGameGate.check(epoch)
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
            val finished = withContext(Dispatchers.IO) {
                AiGameGate.check(epoch)
                val owner = currentCoroutineContext()
                if (verifySaved) {
                    step = AppEventLog.Step.VERIFY
                    verifying(VerificationStep.FILE)
                    val file = AiGameGate.work {
                        HighQualityAiModel.verifiedFile(ctx, candidate) { owner.ensureActive(); AiGameGate.check(epoch) }
                    }
                    if (file == null) throw AppEventLog.ModelFailure(AppEventLog.Hint.MODEL_FILE)
                } else {
                    val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                    if (checkOnly && (cm.activeNetwork == null || cm.isActiveNetworkMetered)) {
                        status("자동 다운로드는 비종량제 연결에서만 진행합니다."); return@withContext false
                    }
                    step = AppEventLog.Step.DOWNLOAD
                    status("${candidate.name} 다운로드 및 검증 중")
                    val started = System.nanoTime()
                    var initial = -1
                    var nextNetworkCheck = 0L
                    HighQualityAiModel.transfer(ctx, candidate, checkpoint = {
                        owner.ensureActive()
                        if (checkOnly && android.os.SystemClock.elapsedRealtime() >= nextNetworkCheck) {
                            if (cm.activeNetwork == null || cm.isActiveNetworkMetered)
                                throw CancellationException("비종량제 연결 종료")
                            nextNetworkCheck = android.os.SystemClock.elapsedRealtime() + 1000L
                        }
                    }) { pct ->
                        owner.ensureActive()
                        if (initial < 0) initial = pct
                        val seconds = (System.nanoTime() - started).coerceAtLeast(1L) / 1e9
                        val speed = (pct - initial) * candidate.size / 100.0 / seconds / 1048576
                        status(aiModelProgressText(pct, candidate.size, speed), progress = true)
                    }
                }
                owner.ensureActive()
                AiGameGate.check(epoch)
                step = AppEventLog.Step.VERIFY
                verifying(VerificationStep.PREPARE)
                val peakRss = OfflineAi.testCandidate(ctx, candidate, { verifying(it) }) { owner.ensureActive() }
                verifying(VerificationStep.SAVE)
                owner.ensureActive()
                AiGameGate.check(epoch)
                synchronized(SessionState.startLock) {
                    AiGameGate.check(epoch)
                    owner.ensureActive()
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
            )
        }
    }
    var automatic by remember { mutableStateOf(prefs.getBoolean("automatic", true)) }
    LaunchedEffect(installed) { onReadyChanged(installed) }
    LaunchedEffect(automatic, sessionRunning) {
        if (automatic && !sessionRunning) { ModelDownloads.start(ctx, true) }
    }
    Column {
        ChatGptConnectionPanel(sessionRunning)
        HorizontalDivider()
        Text("AI 모델 관리", style = MaterialTheme.typography.titleMedium)
        Text(selected.name + when {
            installed -> " · 검증 완료"
            HighQualityAiModel.installed(ctx, selected) -> " · 파일 있음 · 기기 검증 필요"
            else -> " · 설치 필요"
        })
        Text("모든 내장 AI 작업에 동일한 모델을 사용합니다.")
        resources?.let { info ->
            Text(info.storageLabel())
            Text(info.ramLabel())
            info.totalRamLabel()?.let { Text(it) }
            info.lowMemoryAdvice()?.let { Text(it) }
        }
        Text("AI 추론 상한: ${ModelResourceSummary.format(OfflineAi.RAM_BUDGET_BYTES)} 미만 · AI에 이만큼의 RAM을 미리 확보하는 것은 아니에요.")
        val measured = remember(state.revision, selected) { HighQualityAiModel.measuredPeak(ctx, selected) }
        if (installed && measured > 0) {
            Text("지난 기기 검증에서 AI가 사용한 최대 RAM: ${ModelResourceSummary.format(measured)}")
            if ((resources?.availableRamBytes ?: Long.MAX_VALUE) < measured)
                Text("현재 여유 RAM이 이전 추론 최대치보다 적어요. 다른 앱을 닫고 다시 시도하세요. 경량 파일은 삭제하지 않아도 돼요.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(enabled = !busy, onClick = { resourceRefresh++ }) { Text("여유 공간·RAM 다시 확인") }
        TextButton(enabled = installed && !busy && !sessionRunning,
            onClick = { ModelDownloads.testConversation(ctx) }) { Text("내장 AI 실제 대화 시험") }
        Text("기존 모델과 실제 대화 엔진으로 짧은 한국어 인사를 확인해요. 게임·계정 정보를 전송하지 않아요.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("AI 업데이트는 이전 모델 파일을 자동 삭제하지 않습니다.")
        val lightSelected = selected == AiModelCatalog.light
        Text(if (lightSelected) "경량 모델 사용 중 · 기존 모델 파일 유지"
            else "고성능 모델 자동 설치 및 업데이트 (비종량제 인터넷에서 AI 화면을 열 때)")
        Switch(automatic, { automatic = it; prefs.edit().putBoolean("automatic", it).apply() }, enabled = !busy && !sessionRunning)
        if (!installed && HighQualityAiModel.installed(ctx, selected)) {
            TextButton(enabled = !busy && !sessionRunning, onClick = {
                ModelDownloads.start(ctx, checkOnly = false, verifySaved = true)
            }) { Text("저장된 모델만 다시 검증") }
        }
        TextButton(enabled = !busy && !sessionRunning, onClick = { ModelDownloads.start(ctx, false) }) {
            Text(if (lightSelected) "경량 모델 확인" else "고성능 모델 설치 / 업데이트 확인")
        }
        val alternate = if (lightSelected) AiModelCatalog.standard(ctx) else AiModelCatalog.light
        TextButton(enabled = !busy && !sessionRunning, onClick = {
            ModelDownloads.start(ctx, checkOnly = false, useLight = !lightSelected)
        }) {
            val action = if (lightSelected) "기존 모델로 돌아가기" else "경량 모델 선택"
            Text("$action · ${alternate.name}" + if (HighQualityAiModel.installed(ctx, alternate)) " · 저장된 파일 사용"
                else " · %.2f GB 다운로드".format(Locale.ROOT, alternate.size / 1_000_000_000.0))
        }
        if (busy) { LinearProgressIndicator(); TextButton(onClick = { ModelDownloads.pause() }) { Text("일시중지") } }
        val status = if (state.paused) listOfNotNull(state.progress, state.message).joinToString("\n") else state.progress ?: state.message
        val verification = state.verification
        when {
            state.paused && busy -> Text("작업을 중지하고 있어요.")
            verification != null -> VerificationStatus(verification)
            status.isNotBlank() -> Text(status)
        }
    }
}
