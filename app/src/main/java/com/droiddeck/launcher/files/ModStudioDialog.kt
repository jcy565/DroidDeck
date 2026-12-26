package com.droiddeck.launcher.files

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.*
import java.io.File

@Composable
internal fun ModStudioDialog(root: File, path: String, initialRequest: String = "",
                             identity: String = "", local: (() -> String)? = null,
                             readIo: CoroutineDispatcher = Dispatchers.IO, close: () -> Unit) {
    val target = ModTarget(root,path,identity)
    key(target) { ModEditor(target,initialRequest,local,readIo,close) }
}

@Composable
private fun ModEditor(target: ModTarget, initialRequest: String, local: (() -> String)?,
                      readIo: CoroutineDispatcher, close: () -> Unit) {
    val (root,path) = target
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    val states by ModDraftJobs.jobs.states.collectAsState()
    val state = states[target]
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val projects = remember { File(ctx.filesDir, "ai-mod-projects") }
    var hasSaved by remember(root, path) { mutableStateOf(ModProjectStore.exists(projects, root, path)) }
    val plan = remember { ChatGptPlanAi(ctx.applicationContext) }
    val store = remember { AiCredentials(ctx.applicationContext) }
    var account by remember { mutableStateOf(ChatGptPlanAi.Account("", false, false)) }
    var original by remember(root, path) { mutableStateOf<String?>(null) }
    var usePlan by remember { mutableStateOf(false) }
    var useFree by remember { mutableStateOf(false) }
    var consent by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
    var request by remember(root, path, initialRequest) { mutableStateOf(initialRequest) }
    var draft by remember { mutableStateOf<ModStudio.Draft?>(null) }
    var message by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var checking by remember { mutableStateOf(false) }
    val busy by remember { derivedStateOf { editing || loading || checking || states[target]?.id != null } }
    fun discard() {
        ModDraftJobs.jobs.forget(target)
        draft = null
        consent = false
        message = ""
    }
    fun act(block: suspend () -> Unit) {
        if (busy) return
        editing = true
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: ChatGptPlanAi.LoginFailure) { message = e.label }
            catch (e: Exception) { message = e.localizedMessage ?: "모드 제작 실패" }
            finally { editing = false }
        }
    }
    LaunchedEffect(root, path) {
        try {
            original = withContext(readIo) { ModStudio.readSource(root, path) }.also {
                require(it.length <= 24000) { "초기 모드 제작은 24,000자 이하 파일만 지원합니다." }
            }
            key = withContext(readIo) { runCatching { store.load() }.getOrDefault("") }
            account = withContext(readIo) { runCatching { plan.account() }.getOrDefault(account) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { message = e.localizedMessage ?: "파일 불러오기 실패" }
        finally { loading = false }
    }
    LaunchedEffect(state?.id,state?.log?.id,loading) {
        val turn = state?.result ?: return@LaunchedEffect
        request = turn.request
        consent = false
        draft = null
        if (state.id != null || loading) return@LaunchedEffect
        checking = true
        try {
            val validated = withContext(readIo) { ModDraftJobs.review(target,turn) }
            if (ModDraftJobs.jobs.states.value[target]?.result !== turn) return@LaunchedEffect
            draft = validated
            if (validated != null) original = validated.preview.original
            message = if (turn.draft != null && validated == null) ModDraftJobs.STALE else state.message
        } finally { checking = false }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val snapshot = draft
        if (uri != null && snapshot != null) act {
            withContext(Dispatchers.IO) {
                requireNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use { ModStudio.export(snapshot, it) }
            }
            message = "모드 ZIP을 내보냈습니다."
        }
    }
    OutlinedAlertDialog(onDismissRequest = { if (!editing) close() }, title = { Text("AI 모드 제작") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(path)
            state?.log?.let { WorkLogView(it,state.id != null) }
            if (state?.id != null) {
                Text(state.message)
                TextButton(enabled = !state.stopping, onClick = {
                    ModDraftJobs.jobs.cancel(state.id,ModDraftJobs.CANCELLED)
                }) { Text("초안 제작 중지") }
            }
            TextButton(enabled = !busy, onClick = { act {
                message = withContext(Dispatchers.IO) { ModLayers.summary(projects,root,path) }
            } }) { Text("설치된 모드 · 순서 및 대상 버전") }
            Text("초기 지원: 싱글플레이 게임 INI/CFG/JSON의 기존 숫자·참/거짓 값 변경. 실행 코드나 게임 바이너리는 변경하지 않습니다.")
            OutlinedTextField(request, { discard(); request = it.take(1000) }, enabled = !busy,
                modifier = Modifier.testTag("mod_request"), label = { Text("만들고 싶은 모드") })
            Text(if (usePlan || useFree) "외부 전송은 별도 동의 후 이 화면에서만 진행해요."
                else "내장 AI 초안은 화면을 닫아도 계속 만들어요.")
            if (!account.connected) TextButton(enabled = !busy, onClick = { act {
                account = plan.signIn()
                message = account.signInLabel + " 추가 크레딧 사용은 ChatGPT 계정 설정에서 제한하세요."
            } }) { Text("Continue with ChatGPT") }
            Text("ChatGPT 구독 사용 허용")
            Switch(usePlan, { usePlan = it; consent = false }, enabled = !busy && account.connected && !account.paused)
            Text("무료 OpenRouter 사용 허용")
            Switch(useFree, { useFree = it; consent = false }, enabled = !busy)
            if (useFree) OutlinedTextField(key, { key = it.take(512); consent = false }, enabled = !busy,
                singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                label = { Text("무료 OpenRouter 키") })
            if (usePlan || useFree) {
                Text("아래 설정 파일 전체와 위 요청을 선택한 외부 AI에 전송할 수 있습니다. 민감한 값이 포함되면 동의하지 마세요.")
                OutlinedTextField(original.orEmpty(), {}, readOnly = true, minLines = 3, maxLines = 6,
                    label = { Text("전송 내용 미리보기") })
                Checkbox(consent, { consent = it }, enabled = !busy && original != null)
            }
            TextButton(enabled = !busy && request.isNotBlank() && original != null, onClick = {
                val external = consent && ((usePlan && account.connected && !account.paused) ||
                    (useFree && key.isNotBlank()))
                if (!external) {
                    consent = false
                    val error = ModDraftJobs.start(ctx,target,
                        lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED),
                        request,requireNotNull(original),local)
                    if (error == null) draft = null
                    message = error.orEmpty()
                } else act {
                    ModDraftJobs.jobs.forget(target)
                    draft = null
                    val command = request
                    val data = requireNotNull(original)
                    val approvedPlan = consent && usePlan && account.connected && !account.paused
                    val approvedFree = consent && useFree && key.isNotBlank()
                    val freeKey = key.trim()
                    consent = false
                    draft = withContext(Dispatchers.IO) {
                        ModStudio.generate(ctx.applicationContext, root, path, command, data,
                            plan = if (approvedPlan) ({ plan.analyze(command, data, mod = true) }) else null,
                            free = if (approvedFree) ({ requestAi(freeKey, HybridAi.FREE_MODEL, command, data, mod = true) }) else null)
                    }
                    account = withContext(Dispatchers.IO) { runCatching { plan.account() }.getOrDefault(account) }
                    message = draft?.provider.orEmpty() + " 초안. 값의 실제 효과와 게임 호환성은 직접 확인하세요."
                }
            }) { Text("AI 모드 초안 제작") }
            TextButton(enabled = !busy, onClick = { act {
                discard()
                original = null
                original = withContext(Dispatchers.IO) { ModStudio.readSource(root, path) }.also {
                    require(it.length <= 24000)
                }
            } }) { Text("원본 다시 불러오기") }
            TextButton(enabled = !busy && hasSaved, onClick = { act {
                val saved = withContext(Dispatchers.IO) { ModProjectStore.load(projects, root, path) }
                ModDraftJobs.jobs.forget(target)
                request = saved.request; draft = saved.draft; consent = false
                original = saved.draft.preview.original
                message = "저장된 모드 초안을 불러왔습니다. 변경 사항을 확인하세요."
            } }) { Text("저장한 모드 불러오기") }
            draft?.let { d ->
                d.preview.changes.forEach { Text(it.key + ": " + it.before + " → " + it.after) }
                TextButton(enabled = !busy, onClick = { act {
                    val command = request
                    withContext(Dispatchers.IO) { ModProjectStore.save(projects, root, command, d) }
                    hasSaved = true
                    message = "모드 초안을 저장했습니다. 원본 파일은 변경되지 않았습니다."
                } }) { Text("모드 초안 저장") }
                TextButton(enabled = !busy, onClick = { export.launch("droiddeck-mod.zip") }) { Text("모드 ZIP 내보내기") }
                TextButton(enabled = !busy, onClick = { act {
                    val command = request
                    withContext(Dispatchers.IO) {
                        ModProjectStore.save(projects, root, command, d)
                        ModStudio.install(ctx.applicationContext, root, d)
                    }
                    hasSaved = true
                    ModDraftJobs.jobs.forget(target)
                    draft = null
                    message = "백업 후 적용했습니다. 기존 설정 변경·복원 메뉴에서 원본을 복원할 수 있습니다."
                } }) { Text("확인 · 백업 후 적용") }
            }
            TextButton(enabled = !busy, onClick = { act {
                val restored = withContext(Dispatchers.IO) {
                    synchronized(com.droiddeck.launcher.session.SessionState.startLock) {
                        check(!com.droiddeck.launcher.session.SessionState.running && com.droiddeck.launcher.session.SessionState.phase in setOf(com.droiddeck.launcher.session.SessionPhase.IDLE, com.droiddeck.launcher.session.SessionPhase.FAILED)) { "게임을 먼저 종료하세요." }
                        val dir = File(ctx.filesDir, "game-patch-backups")
                        val backup = GamePatchStore.findMatchingBackup(root, path, dir) ?: error("현재 파일과 일치하는 백업이 없습니다.")
                        GamePatchStore.restore(root, backup, path)
                        ModStudio.readSource(root, path)
                    }
                }
                ModDraftJobs.jobs.forget(target)
                original = restored; draft = null; consent = false
                message = "최근 변경을 원본으로 복원했습니다."
            } }) { Text("최근 변경 복원") }
            // The foreground job already shows its own stage and measured counters above.
            when {
                loading -> Text("모드 원본 불러오는 중")
                checking -> Text("모드 초안과 원본 확인 중")
                editing -> LinearProgressIndicator()
            }
            Text(message)
        }
    }, confirmButton = { TextButton(onClick = close, enabled = !editing) { Text("닫기") } })
}
