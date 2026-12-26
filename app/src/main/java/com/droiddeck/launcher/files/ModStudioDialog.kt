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
import kotlinx.coroutines.*
import java.io.File

@Composable
internal fun ModStudioDialog(root: File, path: String, initialRequest: String = "", close: () -> Unit) {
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
    var busy by remember { mutableStateOf(false) }
    fun act(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: ChatGptPlanAi.LoginFailure) { message = e.label }
            catch (e: Exception) { message = e.localizedMessage ?: "모드 제작 실패" }
            finally { busy = false }
        }
    }
    LaunchedEffect(root, path) {
        busy = true
        try {
            original = withContext(Dispatchers.IO) { ModStudio.readSource(root, path) }.also {
                require(it.length <= 24000) { "초기 모드 제작은 24,000자 이하 파일만 지원합니다." }
            }
            key = withContext(Dispatchers.IO) { runCatching { store.load() }.getOrDefault("") }
            account = withContext(Dispatchers.IO) { runCatching { plan.account() }.getOrDefault(account) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { message = e.localizedMessage ?: "파일 불러오기 실패" }
        finally { busy = false }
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
    OutlinedAlertDialog(onDismissRequest = { if (!busy) close() }, title = { Text("AI 모드 제작") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(path)
            TextButton(enabled = !busy, onClick = { act {
                message = withContext(Dispatchers.IO) { ModLayers.summary(projects,root,path) }
            } }) { Text("설치된 모드 · 순서 및 대상 버전") }
            Text("초기 지원: 싱글플레이 게임 INI/CFG/JSON의 기존 숫자·참/거짓 값 변경. 실행 코드나 게임 바이너리는 변경하지 않습니다.")
            OutlinedTextField(request, { request = it.take(1000); draft = null; consent = false }, enabled = !busy,
                label = { Text("만들고 싶은 모드") })
            Text("내장 AI 우선 · 유효한 초안을 만들지 못하면 허용된 외부 AI로 전환")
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
            TextButton(enabled = !busy && request.isNotBlank() && original != null, onClick = { act {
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
            } }) { Text("AI 모드 초안 제작") }
            TextButton(enabled = !busy, onClick = { act {
                draft = null; consent = false
                original = withContext(Dispatchers.IO) { ModStudio.readSource(root, path) }.also {
                    require(it.length <= 24000)
                }
            } }) { Text("원본 다시 불러오기") }
            TextButton(enabled = !busy && hasSaved, onClick = { act {
                val saved = withContext(Dispatchers.IO) { ModProjectStore.load(projects, root, path) }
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
                original = restored; draft = null; consent = false
                message = "최근 변경을 원본으로 복원했습니다."
            } }) { Text("최근 변경 복원") }
            if (busy) LinearProgressIndicator()
            Text(message)
        }
    }, confirmButton = { TextButton(onClick = close, enabled = !busy) { Text("닫기") } })
}
