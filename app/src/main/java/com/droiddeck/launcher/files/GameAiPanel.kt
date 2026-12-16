package com.droiddeck.launcher.files

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun GameAiPanel(title: String, root: File, sessionRunning: Boolean) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val history = remember(root) { mutableStateListOf<Pair<String, String>>() }
    var chatJob by remember(root) { mutableStateOf<Job?>(null) }
    var busy by remember(root) { mutableStateOf(false) }
    var scan by remember { mutableIntStateOf(1) }
    var report by remember { mutableStateOf<FolderUsage.Report?>(null) }
    var message by remember { mutableStateOf("") }
    var local by remember { mutableStateOf<String?>(null) }
    var cloud by remember { mutableStateOf<String?>(null) }
    var studio by remember { mutableStateOf<String?>(null) }
    var modStudio by remember { mutableStateOf<String?>(null) }
    var recovery by remember(root) { mutableStateOf<List<String>?>(null) }
    var command by remember(root) { mutableStateOf("") }
    var routed by remember(root) { mutableStateOf<GameCommandRouter.Route?>(null) }
    var prefill by remember(root) { mutableStateOf("") }
    var showAdvanced by remember(root) { mutableStateOf(false) }
    var selectedTask by remember(root) { mutableStateOf<GameCommandRouter.Task?>(null) }
    var chooseTask by remember(root) { mutableStateOf(false) }
    fun openTask(task: GameCommandRouter.Task, path: String) {
        prefill = command.trim()
        routed = null
        when (task) {
            GameCommandRouter.Task.RESTORE -> recovery = listOf(path)
            GameCommandRouter.Task.TRANSLATE -> studio = path
            GameCommandRouter.Task.MOD -> modStudio = path
            GameCommandRouter.Task.OPTIMIZE -> local = path
            GameCommandRouter.Task.DIAGNOSE, GameCommandRouter.Task.ANALYZE -> cloud = path
        }
    }
    LaunchedEffect(sessionRunning) {
        if (sessionRunning) {
            chatJob?.cancel()
            local = null; cloud = null; studio = null; modStudio = null; recovery = null
            routed = null; chooseTask = false; scan = 0
        }
    }
    LaunchedEffect(root, scan, sessionRunning) {
        if (sessionRunning) return@LaunchedEffect
        if (scan == 0) return@LaunchedEffect
        report = null
        routed = null
        message = ""
        try {
            report = withContext(Dispatchers.IO) { FolderUsage.inspect(root) { ensureActive() } }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { message = "설치 폴더를 읽을 수 없습니다. 게임 설치 상태와 저장소 권한을 확인하세요." }
    }
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(if (sessionRunning) "DroidDeck 게임 세션 실행 중" else "DroidDeck 게임 세션 중지됨")
        Text("내장 AI 대화 · 파일이 없어도 질문할 수 있습니다.")
        history.forEach { (role, body) ->
            Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text(role, style = MaterialTheme.typography.labelMedium)
                    Text(body)
                }
            }
        }
        OutlinedTextField(command, { command = it.take(1000); routed = null },
            label = { Text("AI에게 원하는 작업을 말하세요") },
            placeholder = { Text("예: 30 FPS 최적화, 한글 패치 만들기") }, enabled = !sessionRunning && !busy, modifier = Modifier.fillMaxWidth())
        Button(enabled = !sessionRunning && !busy && command.isNotBlank(), onClick = {
            val question = command.trim()
            val previous = history.takeLast(6).joinToString("\n") { (role, body) -> role + ": " + body.take(350) }.takeLast(1300)
            val inventory = report?.let { "파일 " + it.files + "개, " + it.bytes / 1048576 + " MiB. 지원 파일: " + it.inputs.take(12).joinToString(", ") } ?: "파일 검색 결과 없음"
            history.add("나" to question)
            busy = true
            chatJob = scope.launch {
                try {
                    val answer = withContext(Dispatchers.IO) {
                        AiGameGate.work {
                            OfflineAi.analyze(context, question, ("게임: $title\n$inventory\n이전 대화:\n$previous").take(2200), chat = true)
                        }
                    }
                    history.add("DroidDeck AI" to answer)
                } catch (e: CancellationException) {
                    history.add("상태" to "AI 작업이 중지되었습니다.")
                    throw e
                } catch (e: Exception) {
                    history.add("오류" to (e.message ?: "AI 응답 실패. 모델 설치 및 검증 상태를 확인하세요."))
                    showAdvanced = true
                } finally { busy = false }
            }
        }) { Text("AI에게 보내기") }
        if (busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("내장 AI 응답 생성 중…")
        }
        TextButton(enabled = !busy, onClick = { history.clear() }) { Text("대화 지우기") }
        TextButton(enabled = !sessionRunning && !busy, onClick = { chooseTask = true }) {
            Text(selectedTask?.let { GameCommandRouter.label(it) } ?: "작업 자동 선택")
        }
        if (chooseTask) AlertDialog(onDismissRequest = { chooseTask = false }, title = { Text("작업 선택") }, text = {
            Column {
                TextButton(onClick = { selectedTask = null; routed = null; chooseTask = false }) { Text("자동 선택") }
                GameCommandRouter.Task.values().forEach { task ->
                    TextButton(onClick = { selectedTask = task; routed = null; chooseTask = false }) { Text(GameCommandRouter.label(task)) }
                }
            }
        }, confirmButton = { TextButton(onClick = { chooseTask = false }) { Text("닫기") } })
        TextButton(enabled = !sessionRunning && report != null && command.isNotBlank(), onClick = {
            val plan = GameCommandRouter.route(command, report?.inputs.orEmpty(), selectedTask)
            if (plan.task == GameCommandRouter.Task.RESTORE && plan.candidates.isNotEmpty()) {
                routed = null
                recovery = plan.candidates
            } else if (plan.candidates.size == 1) openTask(plan.task, plan.candidates.single()) else routed = plan
        }) { Text("파일 작업 시작") }
        routed?.let { plan ->
            Text(GameCommandRouter.label(plan.task))
            if (plan.candidates.isEmpty()) Text("지원되는 대상 파일을 찾지 못했습니다. 자동으로 파일을 생성하거나 수정하지 않습니다.")
            else {
                Text("대상 파일을 선택하세요.")
                plan.candidates.forEach { path -> TextButton(enabled = !sessionRunning, onClick = { openTask(plan.task, path) }) { Text(path) } }
            }
        }
        report?.let { data ->
            TextButton(enabled = !sessionRunning, onClick = {
                recovery = GameCommandRouter.route("복원", data.inputs).candidates
            }) { Text("변경 기록 · 복원") }
        }
        TextButton(onClick = { showAdvanced = !showAdvanced }) { Text(if (showAdvanced) "상세 도구 접기" else "AI 모델 · 상세 도구") }
        if (showAdvanced) AiModelPanel(sessionRunning)
        val data = report
        if (data == null && message.isEmpty() && scan != 0) {
            Text("설정과 로그를 찾는 중…")
            TextButton(onClick = { scan = 0 }) { Text("검색 취소") }
        } else {
            if (message.isNotEmpty()) Text(message)
            data?.let {
                Text("확인한 파일 ${it.files}개 · ${it.bytes / 1048576} MiB" + if (it.partial) " · 일부만 확인" else "")
                if (it.inputs.isEmpty()) Text("지원하는 로그, 설정 또는 strings.properties 언어 파일을 찾지 못했습니다.")
                if (showAdvanced) it.inputs.forEach { path ->
                    Text(path)
                    if (path.endsWith(".properties", true)) {
                        TextButton(enabled = !sessionRunning, onClick = { prefill = ""; studio = path }) { Text("한글 패치 제작") }
                    } else {
                        TextButton(enabled = !sessionRunning, onClick = { prefill = ""; local = path }) {
                            Text(if (path.endsWith(".log", true)) "오류 진단" else "최적화 · 변경 복원")
                        }
                        TextButton(enabled = !sessionRunning, onClick = { prefill = ""; cloud = path }) { Text("AI에 질문하기") }
                        if (ModStudio.supports(path)) TextButton(enabled = !sessionRunning, onClick = { prefill = ""; modStudio = path }) { Text("AI 모드 제작") }
                    }
                }
            }
            TextButton(enabled = !sessionRunning, onClick = { scan++ }) { Text("다시 검색") }
        }
    }
    }
    recovery?.let { paths -> GameRecoveryDialog(root, paths, sessionRunning) { recovery = null } }
    local?.let { GamePatchDialog(root, it, initialCommand = prefill) { local = null } }
    cloud?.let { AiFileAdvisorDialog(File(root, it), root, initialQuestion = prefill.ifBlank { "오류 원인을 분석하고 안전한 해결 방법을 알려줘." }) { cloud = null } }
    studio?.let { KoreanPatchDialog(root, it) { studio = null } }
    modStudio?.let { ModStudioDialog(root, it, initialRequest = prefill) { modStudio = null } }
}
