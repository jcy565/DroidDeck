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
import androidx.compose.material3.TextButton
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
    // Use fixed, stage-specific support codes; never display raw path or data.
    inline fun <T> guard(hint: Hint, block: () -> T): T = try { block() }
    catch (e: java.util.concurrent.CancellationException) { throw e }
    catch (e: AppEventLog.ModelFailure) { throw e }
    catch (e: Exception) { throw AppEventLog.ModelFailure(hint).also { it.initCause(e) } }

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
internal fun resolveGraphicsPrefix(context: Context, selected: File, prefix: File?, gameId: String?): GraphicsInventory.PrefixResolution =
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

private enum class BackupRecheck { NONE, PRESENT, UNKNOWN }

/** Common analysis and approved game-file changes. A saved setting is not a benchmark. */
@Composable
internal fun UniversalGraphicsAnalysis(context: Context, root: File, prefix: File?, gameId: String?,
                                       modelReady: Boolean, sessionRunning: Boolean,
                                       graphicsIo: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
                                       localAnalysis: ((String,String) -> String)? = null) {
    val key = remember(root,prefix,gameId) { GraphicsTarget(root,prefix,gameId) }
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    var visible by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            visible = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        }
        lifecycle.addObserver(observer)
        visible = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val states by GraphicsJobs.jobs.states.collectAsState()
    val job = states[key]
    val snapshot = job?.result?.snapshot
    val report = snapshot?.report
    val resolvedPrefix = snapshot?.resolution?.path
    val prefixStatus = snapshot?.resolution?.status
    val runtime = snapshot?.runtime.orEmpty()
    val evidence = snapshot?.evidence
    var backupRecheck by remember(key,snapshot) { mutableStateOf<BackupRecheck?>(null) }
    var reviewStale by remember(key,snapshot) { mutableStateOf(false) }
    val backup = when (backupRecheck) {
        BackupRecheck.PRESENT -> true
        BackupRecheck.NONE, BackupRecheck.UNKNOWN -> false
        null -> snapshot?.backup == true
    }
    val backupUnknown = backupRecheck == BackupRecheck.UNKNOWN ||
        (backupRecheck == null && snapshot?.backup == null)
    val recommendations = job?.result?.changes
    var status by remember(key) { mutableStateOf("") }
    var completion by remember(key) { mutableStateOf("") }
    var writing by remember(key) { mutableStateOf(false) }
    var deepAi by remember(key) { mutableStateOf(false) }
    var fullCoverage by remember(key,snapshot) { mutableStateOf(false) }
    val busy = writing || job?.id != null
    val scope = rememberCoroutineScope()

    fun start(goal: GraphicsGoal?, measure: Boolean = false) {
        if (busy || sessionRunning) return
        val fastProfile = !deepAi && localAnalysis == null
        if (goal != null && ((!fastProfile && !modelReady) || report?.fields.isNullOrEmpty() || backup || backupUnknown)) return
        val visible = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        completion = ""
        status = GraphicsJobs.start(context,key,visible,snapshot,goal,localAnalysis,fastProfile=fastProfile,measure=measure).orEmpty()
        if (status.isEmpty()) { backupRecheck = null; reviewStale = false }
    }

    LaunchedEffect(key,sessionRunning,visible) {
        // An initial composition can precede Activity STARTED. Wait for a real
        // visible lifecycle edge instead of attempting a forbidden service start.
        if (visible && !sessionRunning && GraphicsJobs.jobs.states.value[key] == null) {
            if (GraphicsJobs.interrupted(context,key))
                status = "이전 분석이 중단됐어요. 설정은 변경하지 않았어요. 다시 분석하세요."
            else start(null)
        }
    }
    fun applyOrRestore(restore: Boolean) {
        if (busy || sessionRunning || backupUnknown) return
        val source = report
        val selected = recommendations
        if (!restore && (source == null || selected.isNullOrEmpty() || backup || reviewStale)) return
        if (restore && !backup) return
        writing = true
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
                    GraphicsJobs.jobs.forget(key)
                }
                completion = if (restore) "게임 설정 및 실행 설정 원복 완료." else "게임/실행 설정 저장 검증 완료 · 실제 실행에서 사용되는 값/FPS는 미측정."
                status = ""
                // Do not offer a second plan from the stale pre-apply report.
                // Refresh from actual saved files/runtime and the transaction record.
                val visible = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
                status = GraphicsJobs.start(context,key,visible,null,null,localAnalysis).orEmpty()
                AppEventLog.record(context,AppEventLog.Work.GRAPHICS,if (restore) Step.GRAPHICS_RESTORE else Step.GRAPHICS_APPLY,AppEventLog.Result.DONE)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                reviewStale = AppEventLog.hint(e) in setOf(Hint.GRAPHICS_STALE,Hint.GRAPHICS_PLAN)
                val detail = GraphicsDiagnostics.fail(context,if (restore) Step.GRAPHICS_RESTORE else Step.GRAPHICS_APPLY,e)
                // A preflight failure does not mean backup metadata was lost.
                // Inspect only the current verified target; never infer absence from an exception.
                backupRecheck = withContext(graphicsIo) {
                    try {
                        val game = UnitySetup.resolve(root,context.filesDir)
                        val discovered = resolveGraphicsPrefix(context,game,prefix,gameId).path
                        require(discovered == resolvedPrefix)
                        if (GraphicsOptimizationCoordinator.hasBackup(context,game,discovered,gameId))
                            BackupRecheck.PRESENT else BackupRecheck.NONE
                    } catch (cancelled: CancellationException) { throw cancelled }
                      catch (_: Exception) { BackupRecheck.UNKNOWN }
                }
                status = "설정 변경 또는 복원을 끝내지 못했어요. $detail " + when (backupRecheck) {
                    BackupRecheck.PRESENT -> "복원용 백업을 확인했어요. 먼저 원복하세요."
                    BackupRecheck.NONE -> if (reviewStale) "활성 백업 기록이 없어요. 설정을 다시 분석하세요."
                        else "활성 백업 기록이 없어요. 다시 분석하거나 변경안을 확인해 재시도하세요."
                    else -> "백업 상태를 확인하지 못해 적용과 복원을 계속 보류해요."
                }
            } finally { writing = false }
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
            val hardware=remember(job?.id,sessionRunning) { RuntimeReview.deviceObservations(context,korean=true) }
            Text("기기 측정 정보 · $hardware", style=MaterialTheme.typography.bodySmall,
                modifier=Modifier.testTag("generic_graphics_device"))
            evidence?.let { Text(it.summary(), style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("generic_graphics_profile")) }
            Text("검증된 게임별 실행 설정 ${runtime.size}개 · FPS는 상한이며 실제 FPS가 아닙니다.")
            if (snapshot != null && !sessionRunning && !busy) {
                androidx.compose.runtime.key(job?.log?.id) {
                    GraphicsFeedbackPanel(key,snapshot) { start(null,measure=true) }
                }
            }
            if (data.fields.isEmpty()) Text("지원하는 실제 그래픽 설정값을 찾지 못했어요. FPS 제한만으로 자동 최적화를 완료했다고 표시하지 않아요.")
            val fastProfile = !deepAi && localAnalysis == null
            if (localAnalysis == null) {
                Text(if (fastProfile) "기기 자원과 확인된 설정을 바탕으로 목표 적합도를 비교해요. 점수는 추정이며 실제 FPS가 아니에요." else "AI 상세 검토는 시간이 오래 걸릴 수 있어요.")
                TextButton(enabled = !busy && modelReady, onClick = { deepAi = !deepAi }) {
                    Text(if (deepAi) "빠른 전체 추천으로 전환" else "AI 상세 검토로 전환")
                }
            }
            if (!modelReady && !fastProfile) Text("AI 추천에는 검증된 내장 모델이 필요해요.")
            for (goal in GraphicsGoal.entries) {
                Button(enabled = !busy && (fastProfile || modelReady) && !sessionRunning && data.fields.isNotEmpty() && !backup && !backupUnknown,
                    onClick = { start(goal) }, modifier = Modifier.testTag("generic_graphics_${goal.name.lowercase()}")) {
                    Text(if (fastProfile) "전체 추천 · ${goal.title}" else "AI 추천 · ${goal.title}")
                }
            }
        }
        job?.result?.coverage?.let { coverage ->
            Text("확인된 설정 ${coverage.size}개 전체 평가 · 변경 ${coverage.count { it.choice != it.field.current }}개 · 목표 적합도는 추정", modifier = Modifier.testTag("generic_graphics_coverage"))
            if (report?.partial == true) Text("파일 탐색 또는 지원 범위 제한이 있어 게임의 모든 설정을 발견했다고 보장할 수 없어요.")
            TextButton(onClick = { fullCoverage = !fullCoverage }) { Text(if (fullCoverage) "전체 검토 내역 접기" else "전체 검토 내역 보기") }
            if (fullCoverage) for (row in coverage) {
                Text("${row.field.file} · ${row.field.key}: ${row.field.current} → ${row.choice}")
                Text(if (row.currentScore == null) row.reason else "목표 적합도 ${row.currentScore} → ${row.proposedScore}점 (추정) · ${row.reason}")
            }
        }
        recommendations?.forEach {
            Text("${it.field.file} · ${it.field.key}")
            Text("${it.field.current} → ${it.proposed} · ${it.displayReason()}")
        }
        if (!recommendations.isNullOrEmpty() && !busy) {
            Text("위 게임 파일과 검증된 게임별 실행 설정만 백업 후 함께 변경해요. 공유 드라이버는 변경하지 않아요. 실측 FPS 없음.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val hasGameChange = recommendations.orEmpty().any { !it.field.kind.startsWith("runtime_") }
            if (!hasGameChange) Text("게임 내부 설정 추천이 없어 통합 최적화를 적용하지 않아요.")
            Button(enabled = !busy && !sessionRunning && !backup && !backupUnknown && !reviewStale && hasGameChange, onClick = { applyOrRestore(false) },
                modifier = Modifier.testTag("generic_graphics_apply")) { Text("검토한 게임 설정 일괄 적용") }
        }
        if (backup && !backupUnknown) Text("이전 AI 설정을 먼저 원복하면 새 추천을 받을 수 있어요.")
        if (backup) Button(enabled = !busy && !sessionRunning && !backupUnknown, onClick = { applyOrRestore(true) },
            modifier = Modifier.testTag("generic_graphics_restore")) { Text("AI 게임 설정 원복") }
        if (snapshot != null && backupUnknown && !busy) Text("이전 설정 백업 경로를 확인할 수 없어 적용과 복원을 보류했어요.")
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (job?.id != null) {
            Text("다른 앱을 사용해도 분석을 계속해요. 이 게임의 최적화 화면에서 결과를 확인하세요.")
            if (!remember(job.id) { GraphicsAnalysisService.notificationsVisible(context) })
                Text("알림이 꺼져 있어요. 이 화면에서 분석을 중단할 수 있어요.")
            TextButton(enabled = !job.stopping, modifier = Modifier.testTag("generic_graphics_cancel"),
                onClick = { GraphicsJobs.jobs.cancel(job.id, GraphicsJobs.CANCELLED) }) {
                Text(if (job.stopping) "중단 중" else "분석 중단")
            }
        }
        job?.log?.let { WorkLogView(it,job.id != null) }
        if (completion.isNotBlank()) Text(completion)
        val message = status.ifBlank { job?.message.orEmpty() }
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(enabled = !busy && !sessionRunning, onClick = { start(null) }) { Text("설정 다시 분석") }
        HorizontalDivider()
    }
}

@Composable
internal fun GraphicsFeedbackPanel(key: GraphicsTarget, snapshot: GraphicsSnapshot,
                                   book: GraphicsFeedback = GraphicsFeedback.local, arm: () -> Unit) {
    var state by remember(key,snapshot,book) { mutableStateOf(book.view(key,snapshot)) }
    Text(state.text, style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.testTag("generic_graphics_feedback"))
    if (state.canArm || state.pending && !state.confirm) {
        Text("앱을 종료하지 말고 30분 안에 RUN으로 직접 실행하세요. DroidDeck HUD를 켜고 같은 구간에서 준비 10초 후 30초를 측정해요. 기록은 앱 메모리에만 남아요.",
            style = MaterialTheme.typography.bodySmall)
    }
    if (state.canArm) TextButton(onClick = arm, modifier = Modifier.testTag("graphics_measure_arm")) { Text("이 설정으로 다음 실행 측정") }
    if (state.confirm) TextButton(onClick = {
        book.confirm(key,snapshot)
        state = book.view(key,snapshot)
    }, modifier = Modifier.testTag("graphics_measure_confirm")) { Text("동일 구간 확인 · 기록") }
    if (state.pending) TextButton(onClick = {
        book.discard(key)
        state = book.view(key,snapshot)
    }, modifier = Modifier.testTag("graphics_measure_discard")) { Text("이번 측정 취소") }
}
