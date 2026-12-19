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

@Composable
internal fun AiModelPanel(sessionRunning: Boolean, onReadyChanged: (Boolean) -> Unit = {}) {
    val ctx = LocalContext.current.applicationContext
    val prefs = remember { ctx.getSharedPreferences("ai_model_ui", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(AiModelCatalog.selected(ctx)) }
    var installed by remember { mutableStateOf(HighQualityAiModel.tested(ctx, selected)) }
    var automatic by remember { mutableStateOf(prefs.getBoolean("automatic", true)) }
    var busy by remember { mutableStateOf(false) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var message by remember { mutableStateOf("") }
    val transfer = remember { MutableStateFlow<String?>(null) }
    val progress by transfer.collectAsState()
    LaunchedEffect(installed) { onReadyChanged(installed) }
    suspend fun update(checkOnly: Boolean) {
        if (busy || SessionState.running) return
        val epoch = AiGameGate.epoch()
        busy = true
        var step = AppEventLog.Step.LOOKUP
        try {
            AiGameGate.check(epoch)
            message = "모델 목록 확인 중"
            val (offered, offeredEnvelope) = withContext(Dispatchers.IO) {
                try { AiModelCatalog.candidate(ctx) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { AiModelCatalog.selected(ctx) to null }
            }
            AiGameGate.check(epoch)
            val candidate = offered
            val envelope = offeredEnvelope
            if (envelope == null) {
                val intact = withContext(Dispatchers.IO) {
                    AiGameGate.check(epoch)
                    HighQualityAiModel.readyFile(ctx, candidate) != null
                }
                installed = intact
                if (intact) {
                    message = "${candidate.name} 사용 가능"; return
                }
            }
            if (OfflineAi.availableRam(ctx) < 1024L * 1024 * 1024) {
                AppEventLog.record(ctx, AppEventLog.Work.MODEL, AppEventLog.Step.VERIFY,
                    AppEventLog.Result.FAILED, AppEventLog.Hint.MEMORY)
                message = "고성능 AI 설치 시험에 필요한 메모리가 부족합니다. 다른 앱을 닫은 뒤 다시 시도하세요."; return
            }
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            if (checkOnly && (cm.activeNetwork == null || cm.isActiveNetworkMetered)) {
                message = "자동 다운로드는 비종량제 연결에서만 진행합니다."; return
            }
            step = AppEventLog.Step.DOWNLOAD
            message = "${candidate.name} 다운로드 및 검증 중"
            withContext(Dispatchers.IO) {
                AiGameGate.check(epoch)
                val owner = currentCoroutineContext()
                val started = System.nanoTime()
                var initial = -1
                HighQualityAiModel.download(ctx, candidate) { pct ->
                    owner.ensureActive()
                    if (initial < 0) initial = pct
                    val seconds = (System.nanoTime() - started).coerceAtLeast(1L) / 1e9
                    val speed = (pct - initial) * candidate.size / 100.0 / seconds / 1048576
                    transfer.value = aiModelProgressText(pct, candidate.size, speed)
                }
                owner.ensureActive()
                AiGameGate.check(epoch)
                step = AppEventLog.Step.VERIFY
                transfer.value = "다운로드 완료 · 모델 검증 중"
                val peakRss = OfflineAi.testCandidate(ctx, candidate)
                AiGameGate.check(epoch)
                synchronized(SessionState.startLock) {
                    AiGameGate.check(epoch)
                    HighQualityAiModel.markTested(ctx, candidate, peakRss)
                    if (envelope != null) AiModelCatalog.activate(ctx, envelope, candidate)
                }
                AiGameGate.check(epoch)
            }
            selected = AiModelCatalog.selected(ctx)
            installed = HighQualityAiModel.tested(ctx, selected)
            val peak = HighQualityAiModel.measuredPeak(ctx, candidate)
            message = "모델 시험 완료 · 최대 관측 RSS %.2f GB · 게임 실행 시 추론 중지".format(peak / 1_000_000_000.0)
            AppEventLog.record(ctx, AppEventLog.Work.MODEL, step, AppEventLog.Result.DONE)
        } catch (e: CancellationException) {
            AppEventLog.record(ctx, AppEventLog.Work.MODEL, step, AppEventLog.Result.STOPPED)
            message = "AI 모델 작업이 중단되었습니다."
            throw e
        } catch (e: Exception) {
            val hint = AppEventLog.hint(e)
            AppEventLog.record(ctx, AppEventLog.Work.MODEL, step, AppEventLog.Result.FAILED, hint)
            message = "${step.title} 실패 · ${hint.title} 설정의 앱 로그에서 확인할 수 있어요."
        }
        finally { transfer.value = null; busy = false }
    }
    LaunchedEffect(automatic, sessionRunning) {
        if (automatic && !sessionRunning) { downloadJob = launch { update(true) } }
    }
    Column {
        Text("AI 모델 관리", style = MaterialTheme.typography.titleMedium)
        Text(selected.name + if (installed) " · 검증 완료" else " · 설치 필요")
        Text("모든 내장 AI 작업에 동일한 모델을 사용합니다.")
        Text("저장 공간은 기기 여유 용량 기준 · 추론 프로세스 RSS 목표 6 GB 미만")
        Text("AI 업데이트는 이전 모델 파일을 자동 삭제하지 않습니다.")
        Text("고성능 모델 자동 설치 및 업데이트 (비종량제 인터넷에서 AI 화면을 열 때)")
        Switch(automatic, { automatic = it; prefs.edit().putBoolean("automatic", it).apply() }, enabled = !busy && !sessionRunning)
        TextButton(enabled = !busy && !sessionRunning, onClick = { downloadJob = scope.launch { update(false) } }) {
            Text("고성능 모델 설치 / 업데이트 확인")
        }
        if (busy) { LinearProgressIndicator(); TextButton(onClick = { downloadJob?.cancel() }) { Text("일시중지") } }
        val status = progress ?: message
        if (status.isNotBlank()) Text(status)
    }
}
