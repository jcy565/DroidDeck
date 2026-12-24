package com.droiddeck.launcher.files

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Common analysis entry point. A recommendation is not an applied setting or a benchmark. */
@Composable
internal fun UniversalGraphicsAnalysis(context: Context, root: File, prefix: File?, gameId: String?,
                                       modelReady: Boolean, sessionRunning: Boolean) {
    var report by remember(root,prefix,gameId) { mutableStateOf<GraphicsInventory.Report?>(null) }
    var recommendations by remember(root,prefix,gameId) { mutableStateOf<List<GraphicsInventory.Recommendation>?>(null) }
    var status by remember(root,prefix,gameId) { mutableStateOf("") }
    var busy by remember(root,prefix,gameId) { mutableStateOf(false) }
    var scanId by remember(root,prefix,gameId) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(root,prefix,gameId,scanId,sessionRunning) {
        if (sessionRunning) return@LaunchedEffect
        busy = true
        status = "게임 설정 파일 분석 중"
        try {
            val task = coroutineContext
            report = withContext(Dispatchers.IO) {
                AiGameGate.work { GraphicsInventory.inspect(UnitySetup.resolve(root,context.filesDir),prefix,gameId) { task.ensureActive(); AiGameGate.check() } }
            }
            recommendations = null
            status = ""
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { status = "게임 설정 파일을 확인하지 못했어요." }
        finally { busy = false }
    }
    fun recommend(goal: GraphicsGoal) {
        val source = report ?: return
        if (busy || !modelReady || sessionRunning || source.fields.isEmpty()) return
        busy = true
        recommendations = null
        status = "내장 AI가 설정을 분석하고 있어요."
        scope.launch {
            try {
                val task = coroutineContext
                recommendations = withContext(Dispatchers.IO) {
                    AiGameGate.work {
                        val fresh = GraphicsInventory.inspect(root,prefix,gameId) { task.ensureActive(); AiGameGate.check() }
                        require(fresh == source) { "설정이 바뀌었어요." }
                        val (excerpt,offered) = GraphicsInventory.excerpt(fresh,RuntimeReview.inspect(context,gameId,GraphicsInventory.verifiedPrefix(prefix,gameId)))
                        require(offered.isNotEmpty())
                        val output = OfflineAi.analyze(context, "${goal.title} 게임 그래픽 최적화", excerpt, graphicsOptimization = true)
                        task.ensureActive()
                        GraphicsInventory.parseProposal(output,offered)
                    }
                }
                status = if (recommendations.isNullOrEmpty()) "확실한 변경안을 찾지 못했어요." else "추천안 생성 완료 · 아직 변경하지 않았어요."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = "AI 추천안을 생성하거나 검증하지 못했어요. 설정 변경은 하지 않았어요." }
            finally { busy = false }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("AI 게임 설정 분석", style = MaterialTheme.typography.titleMedium)
        Text("실제 설정 파일의 그래픽 값과 기기 실행 환경을 분석합니다. 다른 게임, 계정·세이브 파일은 분석하지 않아요.")
        report?.let { data ->
            Text("확인한 설정 파일 ${data.examined}개 · 그래픽 항목 ${data.fields.size}개" +
                if (data.partial) " · 일부 검사" else "", modifier = Modifier.testTag("generic_graphics_inventory"))
            Text(if (data.prefixVerified) "게임 전용 Proton 설정 경로 확인" else "게임 전용 Proton 경로 미확인 · 설치 폴더만 분석")
            if (data.fields.isEmpty()) Text("지원하는 실제 그래픽 설정값을 찾지 못했어요. FPS 제한만으로 자동 최적화를 완료했다고 표시하지 않아요.")
            if (!modelReady) Text("AI 추천에는 검증된 내장 모델이 필요해요.")
            for (goal in GraphicsGoal.entries) {
                Button(enabled = !busy && modelReady && !sessionRunning && data.fields.isNotEmpty(),
                    onClick = { recommend(goal) }, modifier = Modifier.testTag("generic_graphics_${goal.name.lowercase()}")) {
                    Text("AI 추천 · ${goal.title}")
                }
            }
        }
        recommendations?.forEach {
            Text("${it.field.file} · ${it.field.key}")
            Text("${it.field.current} → ${it.proposed} · ${it.reason}")
        }
        if (!recommendations.isNullOrEmpty()) Text("추천안 검토 전용 · 실제 적용 및 복구는 아직 지원하지 않아요. 실측 FPS 없음.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.material3.TextButton(enabled = !busy && !sessionRunning, onClick = { scanId++ }) { Text("설정 다시 분석") }
        HorizontalDivider()
    }
}
