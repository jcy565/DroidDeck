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
    var automatic by remember { mutableStateOf(prefs.getBoolean("automatic", false)) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    suspend fun update(checkOnly: Boolean) {
        if (busy || SessionState.running) return
        busy = true
        try {
            message = "모델 목록 확인 중"
            val (candidate, envelope) = withContext(Dispatchers.IO) {
                runCatching { AiModelCatalog.candidate(ctx) }.getOrElse { AiModelCatalog.selected(ctx) to null }
            }
            if (checkOnly && envelope == null && installed) {
                message = "현재 승인된 모델 사용 중"; return
            }
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            if (checkOnly && (cm.activeNetwork == null || cm.isActiveNetworkMetered)) {
                message = "자동 다운로드는 비종량제 연결에서만 진행합니다."; return
            }
            message = "${candidate.name} 다운로드 및 검증 중"
            withContext(Dispatchers.IO) {
                HighQualityAiModel.download(ctx, candidate)
                OfflineAi.testCandidate(ctx, candidate)
                synchronized(SessionState.startLock) {
                    check(!SessionState.running)
                    HighQualityAiModel.markTested(ctx, candidate)
                    if (envelope != null) AiModelCatalog.activate(ctx, envelope, candidate)
                }
            }
            selected = AiModelCatalog.selected(ctx)
            installed = HighQualityAiModel.tested(ctx, selected)
            message = "모델 검증 완료. 게임 실행 시 추론은 중지됩니다."
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { message = "모델 설치 또는 시험 실패. 기존 모델을 유지합니다." }
        finally { busy = false }
    }
    LaunchedEffect(automatic, sessionRunning) {
        if (automatic && !sessionRunning) update(true)
    }
    Column {
        Text("AI 모델 관리", style = MaterialTheme.typography.titleMedium)
        Text(selected.name + if (installed) " · 다운로드됨" else " · 미설치 (경량 모델 대체)")
        Text("모델 용량 약 " + (selected.size / 100_000_000 / 10.0) + " GB · 별도 이용료 없음")
        Text("승인된 모델 자동 업데이트 (비종량제 인터넷에서 AI 화면을 열 때)")
        Switch(automatic, { automatic = it; prefs.edit().putBoolean("automatic", it).apply() }, enabled = !busy && !sessionRunning)
        TextButton(enabled = !busy && !sessionRunning, onClick = { scope.launch { update(false) } }) {
            Text("고성능 모델 설치 / 업데이트 확인")
        }
        if (busy) LinearProgressIndicator()
        if (message.isNotBlank()) Text(message)
    }
}
