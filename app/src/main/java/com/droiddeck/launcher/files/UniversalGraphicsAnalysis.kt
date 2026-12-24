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

/** Common analysis and approved game-file changes. A saved setting is not a benchmark. */
@Composable
internal fun UniversalGraphicsAnalysis(context: Context, root: File, prefix: File?, gameId: String?,
                                       modelReady: Boolean, sessionRunning: Boolean) {
    var report by remember(root,prefix,gameId) { mutableStateOf<GraphicsInventory.Report?>(null) }
    var recommendations by remember(root,prefix,gameId) { mutableStateOf<List<GraphicsInventory.Recommendation>?>(null) }
    var status by remember(root,prefix,gameId) { mutableStateOf("") }
    var busy by remember(root,prefix,gameId) { mutableStateOf(false) }
    var scanId by remember(root,prefix,gameId) { mutableIntStateOf(0) }
    var backup by remember(root,prefix,gameId) { mutableStateOf(false) }
    var backupUnknown by remember(root,prefix,gameId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(root,prefix,gameId,scanId,sessionRunning) {
        if (sessionRunning) return@LaunchedEffect
        busy = true
        status = "게임 설정 파일 분석 중"
        try {
            val task = coroutineContext
            val (data, existing) = withContext(Dispatchers.IO) {
                AiGameGate.work {
                    val selected = UnitySetup.resolve(root,context.filesDir)
                    GraphicsInventory.inspect(selected,prefix,gameId) { task.ensureActive(); AiGameGate.check() } to
                        runCatching { UniversalGraphicsChanges.hasBackup(context.noBackupFilesDir,selected,prefix,gameId) }.getOrNull()
                }
            }
            report = data
            backup = existing == true
            backupUnknown = existing == null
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
    fun applyOrRestore(restore: Boolean) {
        if (busy || sessionRunning || backupUnknown) return
        val source = report
        val selected = recommendations
        if (!restore && (source == null || selected.isNullOrEmpty() || backup)) return
        if (restore && !backup) return
        busy = true
        status = if (restore) "설정을 원본으로 복원하는 중이에요." else "원본 백업 후 검토한 설정을 적용하는 중이에요."
        scope.launch {
            try {
                val task = coroutineContext
                withContext(Dispatchers.IO) {
                    val game = UnitySetup.resolve(root,context.filesDir)
                    if (restore) UniversalGraphicsChanges.restore(context.noBackupFilesDir,game,prefix,gameId)
                    else UniversalGraphicsChanges.apply(context.noBackupFilesDir,game,prefix,gameId,
                        requireNotNull(source),requireNotNull(selected)) { task.ensureActive(); AiGameGate.check() }
                }
                backup = !restore
                recommendations = null
                status = if (restore) "게임 설정 원본 복원 완료." else "게임 설정 파일 저장 검증 완료 · 실제 실행에서 사용되는 값/FPS는 미측정."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                status = "설정 변경 또는 복원을 끝내지 못했어요. 백업 상태를 확인하세요."
                val existing = withContext(Dispatchers.IO) {
                    runCatching { UniversalGraphicsChanges.hasBackup(context.noBackupFilesDir,
                        UnitySetup.resolve(root,context.filesDir),prefix,gameId) }.getOrNull()
                }
                backup = existing == true
                backupUnknown = existing == null
            } finally { busy = false }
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
        if (!recommendations.isNullOrEmpty()) {
            Text("위 값만 백업 후 변경해요. 게임 파일 설정 적용이며 드라이버·실행 설정 통합은 아직 지원하지 않아요. 실측 FPS 없음.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(enabled = !busy && !sessionRunning && !backup && !backupUnknown, onClick = { applyOrRestore(false) },
                modifier = Modifier.testTag("generic_graphics_apply")) { Text("검토한 게임 설정 적용") }
        }
        if (backup) Button(enabled = !busy && !sessionRunning && !backupUnknown, onClick = { applyOrRestore(true) },
            modifier = Modifier.testTag("generic_graphics_restore")) { Text("AI 게임 설정 원복") }
        if (backupUnknown) Text("이전 설정 백업 경로를 확인할 수 없어 적용과 복원을 보류했어요.")
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.material3.TextButton(enabled = !busy && !sessionRunning, onClick = { scanId++ }) { Text("설정 다시 분석") }
        HorizontalDivider()
    }
}
