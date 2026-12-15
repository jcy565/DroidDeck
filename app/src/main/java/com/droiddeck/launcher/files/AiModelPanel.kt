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
    var nanbeigeInstalled by remember { mutableStateOf(HighQualityAiModel.tested(ctx, AiModelCatalog.nanbeige)) }
    var installed by remember { mutableStateOf(HighQualityAiModel.tested(ctx, selected)) }
    var standardInstalled by remember { mutableStateOf(HighQualityAiModel.tested(ctx, AiModelCatalog.standard)) }
    var balancedInstalled by remember { mutableStateOf(HighQualityAiModel.tested(ctx, AiModelCatalog.balanced)) }
    var automatic by remember { mutableStateOf(prefs.getBoolean("automatic", true)) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    suspend fun update(checkOnly: Boolean) {
        if (busy || SessionState.running) return
        busy = true
        try {
            message = "모델 목록 확인 중"
            val (offered, offeredEnvelope) = withContext(Dispatchers.IO) {
                runCatching { AiModelCatalog.candidate(ctx) }.getOrElse { AiModelCatalog.selected(ctx) to null }
            }
            val ram = OfflineAi.availableRam(ctx)
            val candidate = (listOf(offered).filter { offeredEnvelope != null } + AiModelCatalog.preferred(ctx)).distinctBy { it.sha }
                .firstOrNull {
                    val required = if (HighQualityAiModel.tested(ctx, it))
                        HighQualityAiModel.measuredPeak(ctx, it) else it.minRam
                    ram >= required
                } ?: AiModelCatalog.balanced
            val envelope = offeredEnvelope.takeIf { candidate == offered }
            val required = if (HighQualityAiModel.tested(ctx, candidate))
                HighQualityAiModel.measuredPeak(ctx, candidate) else candidate.minRam
            if (ram < required) {
                message = "고성능 AI 설치 시험에 필요한 메모리가 부족합니다. 다른 앱을 닫은 뒤 다시 시도하세요."; return
            }
            if (envelope == null && HighQualityAiModel.tested(ctx, candidate)) {
                message = "${candidate.name} 사용 가능"; return
            }
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            if (checkOnly && (cm.activeNetwork == null || cm.isActiveNetworkMetered)) {
                message = "자동 다운로드는 비종량제 연결에서만 진행합니다."; return
            }
            message = "${candidate.name} 다운로드 및 검증 중"
            withContext(Dispatchers.IO) {
                HighQualityAiModel.download(ctx, candidate)
                val peakRss = OfflineAi.testCandidate(ctx, candidate)
                synchronized(SessionState.startLock) {
                    check(!SessionState.running)
                    HighQualityAiModel.markTested(ctx, candidate, peakRss)
                    if (envelope != null) AiModelCatalog.activate(ctx, envelope, candidate)
                }
            }
            selected = AiModelCatalog.selected(ctx)
            installed = HighQualityAiModel.tested(ctx, selected)
            nanbeigeInstalled = HighQualityAiModel.tested(ctx, AiModelCatalog.nanbeige)
            standardInstalled = HighQualityAiModel.tested(ctx, AiModelCatalog.standard)
            balancedInstalled = HighQualityAiModel.tested(ctx, AiModelCatalog.balanced)
            val peak = HighQualityAiModel.measuredPeak(ctx, candidate)
            message = "모델 시험 완료 · 최대 관측 RSS %.2f GB · 게임 실행 시 추론 중지".format(peak / 1_000_000_000.0)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { message = "모델 설치 또는 시험 실패. 기존 모델을 유지합니다." }
        finally { busy = false }
    }
    LaunchedEffect(automatic, sessionRunning) {
        if (automatic && !sessionRunning) update(true)
    }
    Column {
        Text("AI 모델 관리", style = MaterialTheme.typography.titleMedium)
        Text(AiModelCatalog.nanbeige.name + if (nanbeigeInstalled) " · 검증 완료" else " · 우선 시험 모델")
        Text(selected.name + if (installed) " · 검증 완료" else " · 설치 필요")
        Text(AiModelCatalog.standard.name + if (standardInstalled) " · 검증 완료" else " · 메모리 부족 시 설치")
        Text(AiModelCatalog.balanced.name + if (balancedInstalled) " · 검증 완료" else " · 메모리 부족 시 설치")
        Text("한글 패치와 모드 제작은 검증된 고성능 모델만 사용합니다.")
        Text("저장 공간은 기기 여유 용량 기준 · 추론 프로세스 RSS 목표 6 GB 미만")
        Text("고성능 모델 자동 설치 및 업데이트 (비종량제 인터넷에서 AI 화면을 열 때)")
        Switch(automatic, { automatic = it; prefs.edit().putBoolean("automatic", it).apply() }, enabled = !busy && !sessionRunning)
        TextButton(enabled = !busy && !sessionRunning, onClick = { scope.launch { update(false) } }) {
            Text("고성능 모델 설치 / 업데이트 확인")
        }
        if (busy) LinearProgressIndicator()
        if (message.isNotBlank()) Text(message)
    }
}
