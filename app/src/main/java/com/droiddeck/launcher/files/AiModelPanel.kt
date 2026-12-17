package com.droiddeck.launcher.files

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import com.droiddeck.launcher.session.SessionState

@Composable
internal fun AiModelPanel(sessionRunning: Boolean) {
    val ctx = LocalContext.current.applicationContext
    val prefs = remember { ctx.getSharedPreferences("ai_model_ui", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(AiModelCatalog.selected(ctx)) }
    var installed by remember { mutableStateOf(HighQualityAiModel.tested(ctx, selected)) }
    var automatic by remember { mutableStateOf(prefs.getBoolean("automatic", true)) }
    var busy by remember { mutableStateOf(false) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var message by remember { mutableStateOf("") }
    var previous by remember { mutableStateOf(AiModelCatalog.previous(ctx)) }
    suspend fun update(checkOnly: Boolean) {
        if (busy || SessionState.running) return
        val epoch = AiGameGate.epoch()
        busy = true
        try {
            AiGameGate.check(epoch)
            message = "모델 목록 확인 중"
            val (offered, offeredEnvelope) = withContext(Dispatchers.IO) {
                try { AiModelCatalog.candidate(ctx) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { AiModelCatalog.selected(ctx) to null }
            }
            AiGameGate.check(epoch)
            val ram = OfflineAi.availableRam(ctx)
            val current = AiModelCatalog.selected(ctx)
            val baselineReady = HighQualityAiModel.tested(ctx, current)
            val candidate = if (baselineReady) offered else current
            val envelope = if (baselineReady) offeredEnvelope else null
            if (ram < 1024L * 1024 * 1024) {
                message = "고성능 AI 설치 시험에 필요한 메모리가 부족합니다. 다른 앱을 닫은 뒤 다시 시도하세요."; return
            }
            if (envelope == null && HighQualityAiModel.tested(ctx, candidate)) {
                val cleaned = withContext(Dispatchers.IO) {
                    AiGameGate.check(epoch)
                    OfflineAi.pruneInactiveModels(ctx)
                }
                message = if (cleaned) "${candidate.name} 사용 가능" else "이전 모델 파일 정리 실패"; return
            }
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            if (checkOnly && (cm.activeNetwork == null || cm.isActiveNetworkMetered)) {
                message = "자동 다운로드는 비종량제 연결에서만 진행합니다."; return
            }
            message = "${candidate.name} 다운로드 및 검증 중"
            val cleaned = withContext(Dispatchers.IO) {
                AiGameGate.check(epoch)
                val owner = currentCoroutineContext()
                val started = System.nanoTime()
                var initial = -1
                HighQualityAiModel.download(ctx, candidate) { pct ->
                    owner.ensureActive()
                    if (initial < 0) initial = pct
                    val seconds = (System.nanoTime() - started).coerceAtLeast(1L) / 1e9
                    val speed = (pct - initial) * candidate.size / 100.0 / seconds / 1048576
                    message = "$pct% · ${(100 - pct) * candidate.size / 104857600L} MiB 남음 · %.1f MiB/s".format(speed)
                }
                owner.ensureActive()
                AiGameGate.check(epoch)
                message = "모델 품질 시험 중 · 게임을 실행하면 중단됩니다."
                val peakRss = if (envelope == null) OfflineAi.testCandidate(ctx, candidate) else {
                    val baseline = OfflineAi.benchmarkCandidate(ctx, current)
                    owner.ensureActive()
                    AiGameGate.check(epoch)
                    val trial = OfflineAi.benchmarkCandidate(ctx, candidate)
                    val decision = ModelQualityGate.compare(baseline, trial)
                    owner.ensureActive()
                    AiGameGate.check(epoch)
                    if (!decision.accepted) {
                        synchronized(SessionState.startLock) {
                            AiGameGate.check(epoch)
                            AiModelCatalog.reject(ctx, candidate)
                        }
                        error(decision.reason)
                    }
                    trial.peakRss
                }
                owner.ensureActive()
                AiGameGate.check(epoch)
                synchronized(SessionState.startLock) {
                    AiGameGate.check(epoch)
                    HighQualityAiModel.markTested(ctx, candidate, peakRss)
                    if (envelope != null) {
                        check(AiModelCatalog.selected(ctx) == current) { "비교 기준 모델 변경 · 다시 시험하세요." }
                        AiModelCatalog.activate(ctx, envelope, candidate)
                    }
                }
                AiGameGate.check(epoch)
                OfflineAi.pruneInactiveModels(ctx)
            }
            selected = AiModelCatalog.selected(ctx)
            previous = AiModelCatalog.previous(ctx)
            installed = HighQualityAiModel.tested(ctx, selected)
            val peak = HighQualityAiModel.measuredPeak(ctx, candidate)
            message = "모델 시험 완료 · 최대 관측 RSS %.2f GB · 게임 실행 시 추론 중지".format(peak / 1_000_000_000.0) + if (cleaned) "" else " · 이전 모델 정리 실패"
        } catch (e: CancellationException) { message = "AI 모델 작업이 중단되었습니다."; throw e }
        catch (e: Exception) { message = e.message ?: "모델 설치 또는 시험 실패. 메모리와 연결 상태를 확인하세요." }
        finally { busy = false }
    }
    LaunchedEffect(automatic, sessionRunning) {
        if (automatic && !sessionRunning) { downloadJob = launch { update(true) } }
    }
    Column {
        Text("AI 모델 관리", style = MaterialTheme.typography.titleMedium)
        Text(selected.name + if (installed) " · 검증 완료" else " · 설치 필요")
        Text("모든 내장 AI 작업에 동일한 모델을 사용합니다.")
        Text("저장 공간은 기기 여유 용량 기준 · 추론 프로세스 RSS 목표 6 GB 미만")
        Text("서명된 후보 자동 비교 · 품질 및 자원 시험 통과 시 교체 (비종량제 인터넷)")
        Text("이전 검증 모델을 복구용으로 보관합니다. 추가 저장 공간이 필요합니다.")
        Switch(automatic, { automatic = it; prefs.edit().putBoolean("automatic", it).apply() }, enabled = !busy && !sessionRunning)
        TextButton(enabled = !busy && !sessionRunning, onClick = { downloadJob = scope.launch { update(false) } }) {
            Text("고성능 모델 설치 / 업데이트 확인")
        }
        if (previous != null) TextButton(enabled = !busy && !sessionRunning, onClick = {
            downloadJob = scope.launch {
                busy = true
                try {
                    val old = requireNotNull(previous)
                    withContext(Dispatchers.IO) {
                        OfflineAi.rollbackModel(ctx, old)
                    }
                    selected = AiModelCatalog.selected(ctx)
                    previous = AiModelCatalog.previous(ctx)
                    installed = HighQualityAiModel.tested(ctx, selected)
                    message = "이전 모델로 복구했습니다."
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { message = e.message ?: "모델 복구 실패" }
                finally { busy = false }
            }
        }) { Text("이전 모델 복구") }
        if (busy) { LinearProgressIndicator(); TextButton(onClick = { downloadJob?.cancel() }) { Text("일시중지") } }
        if (message.isNotBlank()) Text(message)
    }
}
