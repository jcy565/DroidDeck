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
import com.droiddeck.launcher.session.AppEventLog
import com.droiddeck.launcher.session.AppEventLog.Hint
import com.droiddeck.launcher.session.AppEventLog.Step
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The log carries only fixed support IDs, not raw file paths, model output or exception text. */
internal object GraphicsDiagnostics {
    internal fun describe(step: Step, error: Throwable): Pair<Hint,String> {
        val hint = AppEventLog.hint(error)
        val code = requireNotNull(AppEventLog.errorCode(AppEventLog.Work.GRAPHICS,step,AppEventLog.Result.FAILED,hint))
        return hint to "${hint.title} [$code]"
    }

    fun fail(context: Context, step: Step, error: Throwable): String {
        val (hint,message) = describe(step,error)
        AppEventLog.record(context,AppEventLog.Work.GRAPHICS,step,AppEventLog.Result.FAILED,hint)
        return message
    }
}

/** Discover the actual game-owned profile from registered Steam storage when
 * the cached library card has no valid prefix. Both client architectures can
 * own an installed game. Never follow an arbitrary user-supplied symlink. */
private fun resolveGraphicsPrefix(context: Context, selected: File, prefix: File?, gameId: String?): GraphicsInventory.PrefixResolution =
    GraphicsInventory.resolvePrefixDetails(prefix,gameId,context.filesDir,selected) {
        try {
            listOf("arm64","x86_64").flatMap { arch ->
                val libraries = com.droiddeck.launcher.frontend.Library.steamLibraries(context,arch).map { it.first }
                com.droiddeck.launcher.frontend.Library.compatdataDirs(context,libraries)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Incomplete storage enumeration is not authorization to choose
            // a different profile. Retain the installation-only scan.
            null
        }
    }

/** Common analysis and approved game-file changes. A saved setting is not a benchmark. */
@Composable
internal fun UniversalGraphicsAnalysis(context: Context, root: File, prefix: File?, gameId: String?,
                                       modelReady: Boolean, sessionRunning: Boolean,
                                       graphicsIo: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
                                       localAnalysis: ((String,String) -> String)? = null) {
    var resolvedPrefix by remember(root,prefix,gameId) { mutableStateOf<File?>(null) }
    var prefixStatus by remember(root,prefix,gameId) { mutableStateOf<GraphicsInventory.PrefixStatus?>(null) }
    var evidence by remember(root,prefix,gameId) { mutableStateOf<GraphicsRunEvidence?>(null) }
    var report by remember(root,prefix,gameId) { mutableStateOf<GraphicsInventory.Report?>(null) }
    var runtime by remember(root,prefix,gameId) { mutableStateOf<List<GraphicsOptimizationCoordinator.RuntimeOption>>(emptyList()) }
    var recommendations by remember(root,prefix,gameId) { mutableStateOf<List<GraphicsInventory.Recommendation>?>(null) }
    var status by remember(root,prefix,gameId) { mutableStateOf("") }
    var completion by remember(root,prefix,gameId) { mutableStateOf("") }
    var busy by remember(root,prefix,gameId) { mutableStateOf(false) }
    var scanId by remember(root,prefix,gameId) { mutableIntStateOf(0) }
    var backup by remember(root,prefix,gameId) { mutableStateOf(false) }
    var backupUnknown by remember(root,prefix,gameId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(root,prefix,gameId,scanId,sessionRunning) {
        if (sessionRunning) return@LaunchedEffect
        busy = true
        status = "게임 설정 파일 분석 중"
        report = null
        runtime = emptyList()
        resolvedPrefix = null
        prefixStatus = null
        backupUnknown = true
        recommendations = null
        try {
            val task = coroutineContext
            val (data, settings, existing) = withContext(graphicsIo) {
                AiGameGate.work {
                    val selected = UnitySetup.resolve(root,context.filesDir)
                    val resolution = resolveGraphicsPrefix(context,selected,prefix,gameId)
                    val discovered = resolution.path
                    val inventory = GraphicsInventory.inspect(selected,discovered,gameId) { task.ensureActive(); AiGameGate.check() }
                    Triple(inventory to resolution, GraphicsOptimizationCoordinator.options(context,gameId,inventory.fields.size+1) to
                        RuntimeReview.evidence(context,gameId),
                        runCatching { GraphicsOptimizationCoordinator.hasBackup(context,selected,discovered,gameId) }.getOrNull())
                }
            }
            report = data.first
            resolvedPrefix = data.second.path
            prefixStatus = data.second.status
            runtime = settings.first
            evidence = settings.second
            backup = existing == true
            backupUnknown = existing == null
            recommendations = null
            status = ""
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            report = null
            runtime = emptyList()
            backupUnknown = true
            status = "게임 설정 파일을 확인하지 못했어요. " + GraphicsDiagnostics.fail(context,Step.GRAPHICS_SCAN,e)
        }
        finally { busy = false }
    }
    fun recommend(goal: GraphicsGoal) {
        val source = report ?: return
        if (busy || !modelReady || sessionRunning || source.fields.isEmpty() || backup || backupUnknown) return
        completion = ""
        busy = true
        recommendations = null
        status = "내장 AI가 설정을 분석하고 있어요."
        scope.launch {
            try {
                val task = coroutineContext
                recommendations = withContext(graphicsIo) {
                    AiGameGate.work {
                        val discovered = resolveGraphicsPrefix(context,UnitySetup.resolve(root,context.filesDir),prefix,gameId).path
                        if (discovered != resolvedPrefix) throw AppEventLog.ModelFailure(Hint.GRAPHICS_STALE)
                        val fresh = GraphicsInventory.inspect(UnitySetup.resolve(root,context.filesDir),discovered,gameId) { task.ensureActive(); AiGameGate.check() }
                        val profile = RuntimeReview.evidence(context,gameId)
                        if (profile != evidence || fresh != source || runtime != GraphicsOptimizationCoordinator.options(context,gameId,fresh.fields.size+1))
                            throw AppEventLog.ModelFailure(Hint.GRAPHICS_STALE)
                        val originals = runtime.map { it.field } + fresh.fields
                        val offeredReport = fresh.copy(fields = GraphicsInventory.choicesForGoal(originals,goal))
                        val (excerpt,offered) = GraphicsInventory.actionableExcerpt(offeredReport,RuntimeReview.inspect(context,gameId,GraphicsInventory.verifiedPrefix(discovered,gameId),profile))
                            ?: return@work emptyList()
                        val query = "${goal.title} 게임 그래픽 최적화"
                        val output = localAnalysis?.invoke(query,excerpt)
                            ?: OfflineAi.analyze(context, query, excerpt, graphicsOptimization = true)
                        task.ensureActive()
                        AppEventLog.modelCheck(Hint.GRAPHICS_PLAN) {
                            GraphicsInventory.parseProposal(output,offered,strictChoices=true).map { change ->
                                change.copy(field = originals.single { it.id == change.field.id })
                            }
                        }
                    }
                }
                status = if (recommendations.isNullOrEmpty()) "확실한 변경안을 찾지 못했어요." else "추천안 생성 완료 · 아직 변경하지 않았어요."
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                status = "AI 추천 실패 · 설정 변경 없음. " + GraphicsDiagnostics.fail(context,Step.GRAPHICS_RECOMMEND,e)
            }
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
        completion = ""
        status = if (restore) "설정을 원본으로 복원하는 중이에요." else "원본 백업 후 검토한 설정을 적용하는 중이에요."
        scope.launch {
            try {
                val task = coroutineContext
                withContext(graphicsIo) {
                    val game = UnitySetup.resolve(root,context.filesDir)
                    val discovered = resolveGraphicsPrefix(context,UnitySetup.resolve(root,context.filesDir),prefix,gameId).path
                    if (discovered != resolvedPrefix) throw AppEventLog.ModelFailure(Hint.GRAPHICS_STALE)
                    if (restore) GraphicsOptimizationCoordinator.restore(context,game,discovered,gameId)
                    else GraphicsOptimizationCoordinator.apply(context,game,discovered,gameId,
                        requireNotNull(source),runtime,requireNotNull(selected), reviewedProfile = requireNotNull(evidence)) { task.ensureActive(); AiGameGate.check() }
                }
                backup = !restore
                recommendations = null
                completion = if (restore) "게임 설정 및 실행 설정 원복 완료." else "게임/실행 설정 저장 검증 완료 · 실제 실행에서 사용되는 값/FPS는 미측정."
                status = ""
                // Do not offer a second plan from the stale pre-apply report.
                // Refresh from actual saved files/runtime and the transaction record.
                report = null
                runtime = emptyList()
                backupUnknown = true
                scanId++
                AppEventLog.record(context,AppEventLog.Work.GRAPHICS,if (restore) Step.GRAPHICS_RESTORE else Step.GRAPHICS_APPLY,AppEventLog.Result.DONE)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                status = "설정 변경 또는 복원을 끝내지 못했어요. 백업 상태를 확인하세요. " +
                    GraphicsDiagnostics.fail(context,if (restore) Step.GRAPHICS_RESTORE else Step.GRAPHICS_APPLY,e)
                val existing = withContext(graphicsIo) {
                    runCatching { GraphicsOptimizationCoordinator.hasBackup(context,
                        UnitySetup.resolve(root,context.filesDir),resolvedPrefix,gameId) }.getOrNull()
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
            Text(if (data.prefixVerified) "게임 전용 Proton 설정 경로 확인" else "게임 전용 Proton 경로 미확인 · 설치 폴더만 분석 (다른 프로필은 사용하지 않아요)")
            prefixStatus?.let { Text(it.label, modifier = Modifier.testTag("generic_graphics_prefix_status")) }
            if (data.prefixVerified && !data.documentsScanned)
                Text("이 게임 프로필의 Documents 폴더는 안전하게 탐색하지 못했어요.", modifier = Modifier.testTag("generic_graphics_documents"))
            if (data.unreadable > 0)
                Text("설정 파일 ${data.unreadable}개는 읽거나 해석하지 못해 제외했어요.", modifier = Modifier.testTag("generic_graphics_unreadable"))
            val settingsNames = data.fields.mapNotNull(GraphicsInventory::userSettingsName).distinct()
            if (settingsNames.isNotEmpty()) {
                Text("설정 후보 · ${settingsNames.joinToString()}\n게임이 실제로 사용하는 파일은 미확인입니다. 적용 전 추천안의 파일명을 확인하세요.")
            }
            val hardware=remember(scanId,sessionRunning) { RuntimeReview.deviceObservations(context,korean=true) }
            Text("기기 측정 정보 · $hardware", style=MaterialTheme.typography.bodySmall,
                modifier=Modifier.testTag("generic_graphics_device"))
            evidence?.let { Text(it.summary(), style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("generic_graphics_profile")) }
            Text("검증된 게임별 실행 설정 ${runtime.size}개 · FPS는 상한이며 실제 FPS가 아닙니다.")
            if (data.fields.isEmpty()) Text("지원하는 실제 그래픽 설정값을 찾지 못했어요. FPS 제한만으로 자동 최적화를 완료했다고 표시하지 않아요.")
            if (!modelReady) Text("AI 추천에는 검증된 내장 모델이 필요해요.")
            for (goal in GraphicsGoal.entries) {
                Button(enabled = !busy && modelReady && !sessionRunning && data.fields.isNotEmpty() && !backup && !backupUnknown,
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
            Text("위 게임 파일과 검증된 게임별 실행 설정만 백업 후 함께 변경해요. 공유 드라이버는 변경하지 않아요. 실측 FPS 없음.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val hasGameChange = recommendations.orEmpty().any { !it.field.kind.startsWith("runtime_") }
            if (!hasGameChange) Text("게임 내부 설정 추천이 없어 통합 최적화를 적용하지 않아요.")
            Button(enabled = !busy && !sessionRunning && !backup && !backupUnknown && hasGameChange, onClick = { applyOrRestore(false) },
                modifier = Modifier.testTag("generic_graphics_apply")) { Text("검토한 게임 설정 일괄 적용") }
        }
        if (backup && !backupUnknown) Text("이전 AI 설정을 먼저 원복하면 새 추천을 받을 수 있어요.")
        if (backup) Button(enabled = !busy && !sessionRunning && !backupUnknown, onClick = { applyOrRestore(true) },
            modifier = Modifier.testTag("generic_graphics_restore")) { Text("AI 게임 설정 원복") }
        if (backupUnknown && !busy) Text("이전 설정 백업 경로를 확인할 수 없어 적용과 복원을 보류했어요.")
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (completion.isNotBlank()) Text(completion)
        if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.material3.TextButton(enabled = !busy && !sessionRunning, onClick = { completion = ""; scanId++ }) { Text("설정 다시 분석") }
        HorizontalDivider()
    }
}
