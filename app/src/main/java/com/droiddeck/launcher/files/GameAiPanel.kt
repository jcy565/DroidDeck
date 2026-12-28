package com.droiddeck.launcher.files

import com.droiddeck.launcher.ui.tabPanel
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import com.droiddeck.launcher.files.AgentJournal.State as TaskState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.saveable.rememberSaveable
import com.droiddeck.launcher.session.SessionState
import com.droiddeck.launcher.session.AppEventLog
import com.droiddeck.launcher.session.SessionPrefs
import com.droiddeck.launcher.session.SessionService
import com.droiddeck.launcher.ui.Actions
import com.droiddeck.launcher.ui.PrimaryButton
import com.droiddeck.launcher.ui.SecondaryButton
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

@Composable
internal fun GameAiPanel(title: String, root: File, sessionRunning: Boolean, identity: String = title, general: Boolean = false, gameId: String? = null, prefix: File? = null, steamId: Int? = null,
                         localKorean: ((String) -> String)? = null,
                         graphicsIo: CoroutineDispatcher = Dispatchers.IO,
                         addedScope: String? = null,
                         epicInstall: UnitySetup.Epic? = null,
                         localChat: ((String, String) -> String)? = null,
                         resourceIo: CoroutineDispatcher = Dispatchers.IO,
                         loaderScope: String? = null) {
    val context = LocalContext.current.applicationContext
    val translateKorean = localKorean ?: { source: String ->
        OfflineAi.analyze(context, KoreanAiTranslator.QUESTION, source, translation = true)
    }
    val scope = rememberCoroutineScope()
    val store = remember(root, identity) { ConversationStore(context, "$identity|${root.absolutePath}") }
    val journal = remember(store) { AgentJournal(context, "$identity|${root.absolutePath}") }
    val history = remember(store) { mutableStateListOf<Pair<String, String>>().also { it.addAll(store.load()) } }
    var days by remember(store) { mutableIntStateOf(store.days) }
    var limit by remember(store) { mutableStateOf<RuntimeReview.Limit?>(null) }
    var draft by remember(store) { mutableStateOf<ModStudio.Draft?>(null) }
    var brief by rememberSaveable(identity) { mutableStateOf(true) }
    var taskId by remember(store) { mutableStateOf("") }
    var progress by remember(store) { mutableStateOf("") }
    val list = rememberLazyListState()
    fun record(role: String, body: String) {
        history.add(role to body)
        if (history.size > 60) history.removeAt(0)
        store.append(role, body)
    }
    var panelBusy by remember(store) { mutableStateOf(false) }
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    val hanpaKey = remember(root,identity) { HanpaTarget(root,identity) }
    // Worker-owned StateFlows can emit on a real background thread. Keep UI snapshot
    // collection on Android Main rather than inheriting an arbitrary composition dispatcher.
    val hanpaStates by HanpaJobs.jobs.states.collectAsState(context = Dispatchers.Main.immediate)
    val hanpa = if (general) null else hanpaStates[hanpaKey]
    val reviewBatches by ReviewBatchJobs.jobs.states.collectAsState(context = Dispatchers.Main.immediate)
    val reviewBatch = if (general) null else (reviewBatches.entries.lastOrNull { it.key.root == root && it.value.id != null }
        ?: reviewBatches.entries.lastOrNull { it.key.root == root })
    val chatStates by ChatJobs.jobs.states.collectAsState(context = Dispatchers.Main.immediate)
    val turnState = chatStates[store.key]
    val witcher = steamId == WitcherCalibration.APP
    val launchId = gameId?.takeIf { (!witcher && steamId != 2200) || it == steamId.toString() }
    val target = GameQuestion(root,identity,title,launchId,prefix)
    val gameReview = turnState?.result?.game?.answer?.review
    var checking by remember(store) { mutableStateOf(false) }
    val busy by remember(hanpaKey,general,store) {
        derivedStateOf {
            panelBusy || checking || chatStates[store.key]?.id != null ||
                (!general && (hanpaStates[hanpaKey]?.id != null ||
                    reviewBatches.any { it.key.root == root && it.value.id != null }))
        }
    }
    var scan by remember(store) { mutableIntStateOf(1) }
    var report by remember(store) { mutableStateOf<FolderUsage.Report?>(null) }
    var message by remember(store) { mutableStateOf("") }
    var local by remember(store) { mutableStateOf<String?>(null) }
    var cloud by remember(store) { mutableStateOf<String?>(null) }
    var projects by remember(store) { mutableStateOf<List<KoreanBuild.Table>>(emptyList()) }
    var resources by remember(store) { mutableStateOf<Pair<StudioTool,String>?>(null) }
    var hasResourceBackup by remember(store) { mutableStateOf(false) }
    LaunchedEffect(store, resources, sessionRunning) {
        if (!general && resources == null && !sessionRunning) {
            hasResourceBackup = withContext(Dispatchers.IO) {
                runCatching { ContentTransactions.records(context.noBackupFilesDir,root).isNotEmpty() }.getOrDefault(false)
            }
        }
    }
    var discovered by remember(store) { mutableStateOf(emptyList<String>()) }
    var examined by remember(store) { mutableStateOf<KoreanBuild.Scan?>(null) }
    var opened by remember(store) { mutableStateOf(emptySet<String>()) }
    var reviewQueue by remember(store) { mutableStateOf<List<String>>(emptyList()) }
    var patchTools by remember(store) { mutableStateOf<UnityToolGuide?>(null) }
    var patchNotice by remember(store) { mutableStateOf("") }
    var translationFailures by remember(store) { mutableStateOf<Map<String, String>>(emptyMap()) }
    fun recordTranslationFailure(summary: KoreanBuild.Summary, report: Boolean) {
        val hint = summary.firstFailure ?: return
        val failure = summary.failureReport() ?: return
        translationFailures = translationFailures + (summary.path to failure)
        patchNotice = failure
        if (report) AppEventLog.record(context, AppEventLog.Work.PATCH, AppEventLog.Step.TRANSLATE,
            if (summary.ready > 0) AppEventLog.Result.PARTIAL else AppEventLog.Result.FAILED, hint)
    }
    var studio by remember(store) { mutableStateOf<String?>(null) }
    var modStudio by remember(store) { mutableStateOf<String?>(null) }
    var undoTarget by remember(store) { mutableStateOf<AgentFollowUp.Target?>(null) }
    var planRequest by remember(store) { mutableStateOf("") }
    var recovery by remember(store) { mutableStateOf<List<String>?>(null) }
    var command by rememberSaveable(store.key,general) { mutableStateOf("") }
    var chatError by rememberSaveable(store.key,general) { mutableStateOf("") }
    var chatErrorCode by rememberSaveable(store.key,general) { mutableStateOf("") }
    fun dismissGameReview() {
        if (!general && turnState?.result?.game?.answer?.review != null) {
            ChatJobs.dismiss(store.key,turnState.result)
        }
    }
    LaunchedEffect(store,general,turnState?.id,turnState?.log?.id,target,sessionRunning && !general) {
        if (sessionRunning && !general) return@LaunchedEffect
        val turn = turnState?.result
        if (!general && turn?.game != null) {
            val reply = turn.game
            if (turn.saved) {
                history.clear()
                history.addAll(store.load())
            } else if (history.takeLast(2) != listOf("나" to turn.question.trim(),reply.role to reply.answer.text)) {
                history.add("나" to turn.question.trim())
                history.add(reply.role to reply.answer.text)
                while (history.size > 60) history.removeAt(0)
            }
            command = ""
            chatError = ""
            chatErrorCode = ""
            if (reply.answer.review == null) return@LaunchedEffect
            checking = true
            try {
                val valid = withContext(Dispatchers.IO) { reply.current(context,target) }
                if (ChatJobs.jobs.states.value[store.key]?.result !== turn) return@LaunchedEffect
                if (!valid) {
                    draft = null
                    limit = null
                    chatError = "게임이나 원본이 변경되어 제안을 보류했어요. 다시 질문하세요."
                    dismissGameReview()
                    return@LaunchedEffect
                }
                taskId = requireNotNull(turnState.log).id.take(8)
                planRequest = turn.question.trim()
                draft = reply.draft
                limit = reply.limit
                try {
                    journal.write(taskId,TaskState.WAITING_APPROVAL,reply.draft)
                } catch (_: Exception) {
                    chatError = "검토 기록 저장에 실패했어요. 앱 종료 후 다시 질문해야 할 수 있어요."
                }
                when (reply.answer.review) {
                    "propose_translation" -> {
                        val path = requireNotNull(reply.answer.path)
                        val ext = path.substringAfterLast('.').lowercase()
                        val type = listOf(StudioTool.IMAGE,StudioTool.PACK).firstOrNull { ext in it.extensions }
                        if (type == null) studio = path else resources = type to path
                    }
                    "restore_transaction" -> recovery = listOf(requireNotNull(reply.answer.path))
                }
            } finally { checking = false }
            return@LaunchedEffect
        }
        when {
            turn == null -> if (store.pending) chatError = "이전 대화가 중단됐어요. 자동 전송하지 않아요."
            turnState.id != null -> command = turn.question
            turn.saved -> {
                history.clear()
                history.addAll(store.load())
                command = ""
                chatError = ""
                chatErrorCode = ""
            }
            turn.answer != null -> {
                history.add("나" to turn.question.trim())
                history.add("DroidDeck AI · 답변" to turn.answer)
                while (history.size > 60) history.removeAt(0)
                command = ""
                chatError = ""
                chatErrorCode = ""
            }
            else -> {
                command = turn.question
                chatError = turnState.message + " 질문은 그대로 남아 있어요."
                chatErrorCode = turn.code
            }
        }
    }
    var routed by remember(root) { mutableStateOf<GameCommandRouter.Route?>(null) }
    var prefill by remember(root) { mutableStateOf("") }
    var lastResolution by remember(root, steamId) { mutableStateOf<GameRenderReview.Plan?>(null) }
    var restoreRequested by remember(root, steamId) { mutableStateOf(false) }
    var optimize by remember(root) { mutableStateOf(false) }
    var bundleStatus by remember(root,steamId) { mutableStateOf("") }
    var optimizationOpen by remember(root) { mutableStateOf(0) }
    var expandedChat by remember(store) { mutableStateOf(false) }
    // Hand off to the existing review surfaces without duplicating the conversation or approving a tool.
    LaunchedEffect(studio, resources, recovery, draft, limit, hanpa?.id, projects) {
        if (studio != null || resources != null || recovery != null || draft != null ||
            limit != null || hanpa?.id != null || projects.isNotEmpty()) expandedChat = false
    }
    var showAdvanced by remember(store) { mutableStateOf(false) }
    var showModel by remember(root) { mutableStateOf(false) }
    val transfer by ModelDownloads.state.collectAsState(context = Dispatchers.Main.immediate)
    var modelReady by remember(context, transfer.revision) { mutableStateOf(OfflineAi.available(context)) }
    var selectedTask by remember(root) { mutableStateOf<GameCommandRouter.Task?>(null) }
    var chooseTask by remember(root) { mutableStateOf(false) }
    LaunchedEffect(store) {
        if (!sessionRunning && !general && turnState == null) {
            try {
                val pending = withContext(Dispatchers.IO) { journal.resume(root) }
                if (pending != null && taskId.isEmpty() && !busy) {
                    taskId = pending.id
                    draft = pending.draft
                    planRequest = history.lastOrNull { it.first=="나" && !AgentFollowUp.pending(it.second) }?.second.orEmpty()
                    record("승인 대기 $taskId","이전 변경안을 복구했습니다. 원본 해시를 확인했습니다.")
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { record("복구 보류", "원본 파일이나 권한이 바뀌었습니다. 새로 검토하세요.") }
        }
    }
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
    // Only presentation belongs to Compose. The foreground job owns every scan and draft.
    fun presentHanpa(finished: HanpaReview) {
        val task = finished.id.take(8)
        taskId = task
        val scan = finished.scan
        val previous = examined
        val first = !finished.reported
        finished.reported = true
        val reviewOnly = finished.mode == HanpaMode.REVIEW
        opened = finished.opened + opened.filter { path ->
            previous?.installation == scan.installation && previous?.fingerprints?.get(path) == scan.fingerprints[path]
        }
        finished.opened = opened
        examined = scan
        projects = scan.tables
        patchTools = null
        patchNotice = ""
        translationFailures = emptyMap()
        reviewQueue = emptyList()
        if (finished.mode == HanpaMode.STALE) {
            patchNotice = HanpaJobs.STALE
            if (first) journal.write(task,TaskState.WAITING_APPROVAL)
            return
        }
        if (first) record("분석 $task",scan.details + "\n" + scan.scopeSummary())
        if (finished.reviewing != null) {
            for (summary in finished.summaries) recordTranslationFailure(summary,false)
            projects = emptyList()
            studio = finished.reviewing
            reviewQueue = finished.remaining
            return
        }
        if (finished.alreadyKorean) {
            projects = emptyList()
            patchNotice = "한국어 문장을 찾았어요. 게임 언어 설정에서 한국어를 확인하세요."
            if (first) journal.write(task, TaskState.SUCCEEDED)
            return
        }
        if (!reviewOnly && projects.isEmpty() && (scan.unityTables+scan.gettextTables).isNotEmpty()) {
            patchNotice = if (scan.gettextTables.isEmpty()) "Unity 언어 표를 찾았어요. 번역할 원문과 적용 전 변경 내용을 확인하세요."
                else "GNU MO 또는 Unity 언어 표를 찾았어요. 번역할 원문과 적용 전 변경 내용을 확인하세요."
            discovered = scan.unityTables+scan.gettextTables
            resources = StudioTool.PACK to ""
            if (first) journal.write(task, TaskState.WAITING_APPROVAL)
            return
        }
        if (projects.isEmpty()) {
            if (!reviewOnly) patchTools = scan.tools
            patchNotice = "지원하는 언어 표를 찾지 못했어요. AI 설정에서 검사 기록을 확인하세요."
            if (first) record("도구 $task","편집 가능한 언어 표를 찾지 못했습니다. 압축·암호화 자산은 변경하지 않았습니다.")
            if (first) journal.write(task,TaskState.FAILED)
            return
        }
        if (reviewOnly || (finished.mode != HanpaMode.SELECTED && projects.any { it.applied })) {
            if (first) journal.write(task,TaskState.WAITING_APPROVAL)
            val only = projects.singleOrNull()
            if (only != null) { projects = emptyList(); studio = only.path }
            else if (first) record("도구 $task","아래에서 제작하거나 복원할 언어 파일을 선택하세요.")
            return
        }
        if (finished.mode == HanpaMode.AUTOMATIC) {
            val batch = KoreanBuild.automaticSources(scan)
            if (batch.isEmpty()) {
                if (scan.rejected > 0 || scan.incomplete)
                    patchNotice = "일부 언어 파일을 확인하지 못했어요. 자동 제작 대신 아래 후보를 직접 검토하세요."
                if (first) journal.write(task, TaskState.WAITING_APPROVAL)
                return
            }
            if (projects.any { it.sample && it !in batch })
                patchNotice = "작은 예제 후보는 자동 제작에서 제외했어요. 기존 한패 검토 · 가져오기에서 확인할 수 있어요."
            projects = emptyList()
            if (finished.needsModel) {
                val hint = AppEventLog.Hint.NO_MODEL
                val result = AppEventLog.Result.WAIT
                val ready = finished.summaries.sumOf { it.ready }
                patchNotice = if (ready > 0) "검토 가능 초안 ${ready}개 · 남은 번역은 내장 AI 모델을 준비한 뒤 이어가세요."
                    else "번역 준비 중지 [${AppEventLog.errorCode(AppEventLog.Work.PATCH, AppEventLog.Step.TRANSLATE, result, hint)}] · ${hint.title}"
                if (first) AppEventLog.record(context, AppEventLog.Work.PATCH, AppEventLog.Step.TRANSLATE, result, hint)
                if (ready == 0) {
                    if (first) journal.write(task, TaskState.WAITING_APPROVAL)
                    if (batch.size == 1) studio = batch.single().path
                    else projects = scan.tables
                    return
                }
            }
        }
        val completed = finished.summaries
        if (completed.isEmpty()) {
            patchNotice = when {
                scan.existing.isNotEmpty() -> "한국어 후보가 있습니다. 별도 제작이 필요하면 아래에서 원문을 선택하세요."
                scan.requiresSelection -> "요청한 이름으로 파일이 여러 개 검색됐어요. 아래에서 경로를 확인하고 원문을 선택하세요."
                else -> "원문을 확정하지 못했어요. 아래에서 사용할 파일을 선택하세요."
            }
            if (first) journal.write(task,TaskState.WAITING_APPROVAL)
            return
        }
        for (summary in completed) {
            if (first) record("한글 패치 $task",summary.describe())
            recordTranslationFailure(summary,first)
        }
        if (first) journal.write(task,TaskState.WAITING_APPROVAL)
        val order = completed.sortedBy { it.ready == it.total }.map { it.path }
        projects = emptyList()
        reviewQueue = order.drop(1)
        studio = order.first()
    }
    var presented by remember(store) { mutableStateOf<String?>(null) }
    LaunchedEffect(store, hanpa, sessionRunning, panelBusy, gameReview) {
        if (general || sessionRunning || panelBusy || gameReview != null || hanpa?.id != null) return@LaunchedEffect
        val result = hanpa?.result ?: return@LaunchedEffect
        if (presented != result.id && HanpaJobs.jobs.states.value[hanpaKey]?.result === result) {
            presented = result.id
            presentHanpa(result)
        }
    }
    fun startHanpa(request: HanpaRequest = HanpaRequest.Automatic) {
        if (busy || general || sessionRunning || gameReview != null || draft != null || limit != null) return
        val visible = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        val error = HanpaJobs.start(context,hanpaKey,visible,
            translateKorean.takeIf { modelReady || localKorean != null },request,
            observedTranslate = if (localKorean == null && modelReady) ({ source, progress ->
                OfflineAi.analyze(context, KoreanAiTranslator.QUESTION, source, translation = true, progress = progress)
            }) else null)
        patchNotice = error.orEmpty()
        if (error == null) {
            patchTools = null
            projects = emptyList()
            reviewQueue = emptyList()
            if (request === HanpaRequest.Automatic || request is HanpaRequest.Question) {
                opened = emptySet()
                examined = null
            }
            translationFailures = emptyMap()
        }
    }
    fun closeCandidates() {
        projects = emptyList()
        hanpa?.result?.let { HanpaJobs.dismiss(context,hanpaKey,it) }
    }
    LaunchedEffect(sessionRunning) {
        if (sessionRunning) {
            ChatJobs.jobs.cancel(turnState?.id,"게임 실행으로 대화를 중단했어요.")
            presented = null
            HanpaJobs.jobs.cancel(hanpa?.id,HanpaJobs.CANCELLED)
            reviewBatch?.takeIf { !general && it.key.root == root }?.let {
                ReviewBatchJobs.jobs.cancel(it.value.id,ReviewBatchJobs.CANCELLED)
            }
            limit = null; draft = null; projects = emptyList(); reviewQueue = emptyList()
            local = null; cloud = null; undoTarget = null; discovered = emptyList(); resources = null; studio = null; modStudio = null; recovery = null
            routed = null; chooseTask = false; optimize = false; scan = 0
        }
    }
    LaunchedEffect(store, scan, sessionRunning) {
        if (sessionRunning) return@LaunchedEffect
        if (general || scan == 0) return@LaunchedEffect
        report = null
        routed = null
        message = ""
        try {
            report = withContext(Dispatchers.IO) {
                val data = FolderUsage.inspect(root) { ensureActive() }
                data.copy(inputs = data.inputs.filter(GameAgent::safe))
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { message = "설치 폴더를 읽을 수 없습니다. 게임 설치 상태와 저장소 권한을 확인하세요." }
    }
    studio?.let { path ->
        val overview = examined?.takeIf { it.tables.size > 1 && it.tables.any { table -> table.path == path } }
        val review = hanpa?.result?.takeIf { it.scan === examined && path in it.scan.fingerprints }
        SideEffect {
            review?.reviewing = path
            review?.remaining = reviewQueue
        }
        key(store,path) {
            KoreanPatchDialog(root, path, translateKorean, expectedScan = review?.scan, coverage = overview?.coverage(opened + path),
                inspection = listOfNotNull(examined?.inspection(path), translationFailures[path]).joinToString("\n").takeIf { it.isNotBlank() },
                localReady = { modelReady || localKorean != null },
                observedLocal = if (localKorean == null) ({ source, progress ->
                    OfflineAi.analyze(context, KoreanAiTranslator.QUESTION, source, translation = true, progress = progress)
                }) else null, onVerified = { applied ->
                    projects = projects.map { if (it.path == path) it.copy(applied = applied) else it }
                    record(if (applied) "적용 완료 $taskId" else "복원 완료 $taskId", "$path · 파일 대조 완료 · 게임 내 표시는 미확인")
            }) {
                dismissGameReview()
                opened = opened + path
                reviewQueue = reviewQueue - path
                review?.opened = opened
                if (reviewQueue.isEmpty()) review?.let { HanpaJobs.dismiss(context,hanpaKey,it) }
                else {
                    review?.reviewing = reviewQueue.first()
                    review?.remaining = reviewQueue.drop(1)
                }
                studio = null
            }
        }
        return
    }
    val conversation = if (general) GeneralAiChat.messages(history) else history.filter { (role, _) ->
        role == "나" || role == "DroidDeck AI" || role == "AI" ||
            role.startsWith("DroidDeck AI ·") || role == "AI 제안 · 미적용"
    }
    LaunchedEffect(store, conversation) {
        if (conversation.isNotEmpty()) {
            withFrameNanos { }
            list.scrollToItem(conversation.lastIndex)
        }
    }
    com.droiddeck.launcher.ui.ReadablePanel {
    val frame = if (general) Modifier else Modifier.fillMaxWidth().tabPanel()
    Column(frame, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (general) Text(title, style = MaterialTheme.typography.titleMedium)
        else Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("DroidDeck AI", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { expandedChat = true }, modifier = Modifier.testTag("game_chat_open")) {
                Text("대화 열기")
            }
            SecondaryButton(text = "AI 설정", compact = true, onClick = { showAdvanced = true })
        }
        val fpsKey = SessionPrefs.fpsLimitKey(SessionService.MODE_RUN, launchId)
        val canStart = !busy && !sessionRunning && gameReview == null && draft == null && limit == null
        if (!general) {
            Spacer(Modifier.height(8.dp))
            Actions {
                PrimaryButton(text = "한패 만들기", enabled = canStart, onClick = { startHanpa() })
                SecondaryButton(text = "게임 최적화", enabled = canStart && fpsKey != null, onClick = { restoreRequested = false; optimizationOpen++; optimize = true })
            }
            hanpa?.log?.let { WorkLogView(it,hanpa.id != null) }
            if (hanpa?.id != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(hanpa.message)
                if (!GraphicsAnalysisService.notificationsVisible(context))
                    Text("알림이 꺼져 있어요. 이 화면에서 진행 상황을 확인하거나 중지할 수 있어요.")
                TextButton(enabled = !hanpa.stopping, onClick = {
                    HanpaJobs.jobs.cancel(hanpa.id,HanpaJobs.CANCELLED)
                }) { Text("한패 제작 중지") }
            } else if (!panelBusy && !sessionRunning) {
                val status = remember(hanpaKey,hanpa) { hanpa?.message ?: HanpaJobs.previous(context,hanpaKey) }
                if (status.isNotBlank()) Text(status)
            }
            if (!sessionRunning) reviewBatch?.let { (target,status) ->
                Text("한패 검토 · ${target.path.substringAfterLast('/')}")
                Text(status.message)
                status.log?.let { WorkLogView(it,status.id != null) }
                if (status.id != null) LinearProgressIndicator(Modifier.fillMaxWidth())
                TextButton(enabled = !panelBusy && gameReview == null && draft == null && limit == null, onClick = {
                    // Reopen the exact reviewed file; the dialog reloads the current source and saved rows.
                    examined = null
                    projects = emptyList()
                    reviewQueue = emptyList()
                    studio = target.path
                }) { Text("한패 초안 작업 다시 열기") }
                if (status.id != null) TextButton(enabled = !status.stopping,onClick = {
                    ReviewBatchJobs.jobs.cancel(status.id,ReviewBatchJobs.CANCELLED)
                }) { Text("한패 초안 작업 중지") }
            }
            if (hasResourceBackup) {
                SecondaryButton(text = "리소스 복원 검토", enabled = canStart, onClick = { resources = StudioTool.HISTORY to "" })
            }
            if (steamId == 2200) {
                var interrupted by remember(root,steamId) { mutableStateOf(false) }
                LaunchedEffect(root,steamId,busy,optimizationOpen) {
                    if (!busy) interrupted = withContext(graphicsIo) {
                        runCatching { ArenaBundle.pending(root,context.filesDir) }.getOrDefault(false)
                    }
                }
                if (interrupted) Text("통합 설정 저장이 중단됐어요. 실행 전에 게임 최적화에서 복원을 검토하세요.")
                else if (bundleStatus.isNotEmpty()) Text(bundleStatus)
            }
            if (addedScope != null && bundleStatus.isNotEmpty()) Text(bundleStatus)
            lastResolution?.let { applied ->
                Text(if (applied.restoring) "해상도 복원 완료 · ${applied.label}" else "해상도 저장 완료 · ${applied.label}")
                if (!applied.restoring) TextButton(enabled = canStart && fpsKey != null, onClick = {
                    restoreRequested = true
                    optimizationOpen++
                    optimize = true
                }) { Text("방금 변경한 해상도 되돌리기 검토") }
            }
            if (!busy && !sessionRunning) {
                if (patchNotice.isNotBlank()) Text(patchNotice)
                examined?.takeIf { projects.isEmpty() }?.let {
                    Text(it.scopeSummary(), modifier = Modifier.testTag("hanpa_scan_scope"))
                }
                examined?.takeIf { it.mixedUnity && it.installation == root.absolutePath && studio == null }?.let { scan ->
                    if (scan.unityTables.isNotEmpty()) {
                        Text("일반 언어 파일과 별도로 편집 가능한 Unity 언어 표를 찾았어요. 게임 전체 대사인지는 알 수 없어요.")
                        SecondaryButton(text = "Unity 언어 표 따로 검토", enabled = canStart, onClick = {
                            discovered = scan.unityTables
                            resources = StudioTool.PACK to ""
                        })
                    } else {
                        Text(if (scan.tables.any { it.tinyExport }) "Unity 에셋이 있지만 제한된 검사에서 편집 가능한 언어 표를 확인하지 못했어요. JSON 한패는 에셋 속 대사를 번역하지 않아요." else "Unity 에셋이 있지만 제한된 검사에서 편집 가능한 언어 표를 확인하지 못했어요. 일반 언어 파일 한패는 에셋 속 대사를 번역하지 않아요.")
                        if (patchTools == null && scan.tools != null)
                            SecondaryButton(text = "외부 번역 도구 호환 정보 보기", enabled = canStart,
                                onClick = { patchTools = scan.tools })
                    }
                }
                examined?.takeIf { it.gettextTables.isNotEmpty() && it.installation == root.absolutePath && studio == null }?.let { scan ->
                    SecondaryButton(text = "GNU MO 언어 표 검토", enabled = canStart, onClick = {
                        discovered = scan.gettextTables
                        resources = StudioTool.PACK to ""
                    })
                }
                HanpaToolCard(root, title, patchTools, epicInstall, loaderScope)
            }
            val note = when {
                sessionRunning -> "게임을 종료하면 한패와 최적화를 사용할 수 있어요."
                busy -> "작업이 끝나면 다른 도구를 사용할 수 있어요."
                draft != null || limit != null -> "변경안을 먼저 확인하거나 취소하세요."
                steamId == 2200 && launchId == null -> "Quake III Arena의 Steam ID와 실행 프로필이 일치해야 최적화할 수 있어요."
                witcher && launchId == null -> "위쳐 3의 Steam ID와 실행 프로필을 확인할 수 없어 최적화를 잠갔어요."
                fpsKey == null -> "게임 정보를 확인할 수 없어 FPS 설정을 바꿀 수 없어요."
                else -> null
            }
            if (note != null) Text(note, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
        } else if (sessionRunning) Text("게임 세션을 종료하면 AI를 사용할 수 있어요.")
        if (optimize && canStart && fpsKey != null) {
            var transport by remember(root,gameId,addedScope,optimizationOpen) { mutableStateOf<OpenTtdReview.Plan?>(null) }
            var transportDetected by remember(root,gameId,addedScope,optimizationOpen) { mutableStateOf(false) }
            var reviewTransport by remember(root,gameId,addedScope,optimizationOpen) { mutableStateOf(false) }
            LaunchedEffect(root,gameId,addedScope,optimizationOpen) {
                if (addedScope != null && steamId == null) {
                    transportDetected = withContext(graphicsIo) { File(root,"openttd.exe").isFile }
                    if (transportDetected) transport = withContext(graphicsIo) {
                        runCatching { OpenTtdReview.preview(context,root,addedScope,gameId) }.getOrNull()
                    }
                }
            }
            var bundles by remember(root,steamId,optimizationOpen) { mutableStateOf(emptyList<ArenaBundle.Plan>()) }
            var combined by remember(root,steamId,optimizationOpen) { mutableStateOf<ArenaBundle.Plan?>(null) }
            var blocked by remember(root,steamId,optimizationOpen) { mutableStateOf(false) }
            var arenaPlans by remember(root,steamId,optimizationOpen) { mutableStateOf(emptyList<ArenaGraphics.Plan>()) }
            var graphics by remember(root,steamId,optimizationOpen) { mutableStateOf<ArenaGraphics.Plan?>(null) }
            var render by remember(root,steamId,optimizationOpen) { mutableStateOf<GameRenderReview.Plan?>(null) }
            var filters by remember(root,steamId,optimizationOpen) { mutableStateOf(GameTextureReview.Choices()) }
            var reviewingTexture by remember(root,steamId,optimizationOpen) { mutableStateOf<GameTextureReview.Plan?>(null) }
            var checked by remember(root,steamId,optimizationOpen) { mutableStateOf(false) }
            var filtersUnavailable by remember(root,steamId,optimizationOpen) { mutableStateOf(false) }
            var reviewing by remember(root,steamId,optimizationOpen) { mutableStateOf(false) }
            LaunchedEffect(root,steamId,optimizationOpen,graphicsIo) {
                if (steamId == 2200) {
                    bundles = withContext(graphicsIo) {
                        runCatching { ArenaBundle.choices(root,context.filesDir,steamId,ArenaBundle.launcher(context)) }
                            .getOrDefault(emptyList())
                    }
                    blocked = withContext(graphicsIo) { ArenaBundle.active(context.filesDir) }
                }
                if (steamId == 2200 && !blocked) arenaPlans = withContext(graphicsIo) {
                    runCatching { ArenaGraphics.preview(root, context.filesDir, steamId, true) }.getOrNull()
                        ?.let { listOf(it) } ?: GraphicsGoal.entries.mapNotNull { goal ->
                            runCatching { ArenaGraphics.preview(root, context.filesDir, steamId, false, goal) }.getOrNull()
                        }.distinctBy { it.after }
                }
                val filterResult = withContext(graphicsIo) {
                    try { Result.success(GameTextureReview.choices(context, steamId)) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) { Result.failure<GameTextureReview.Choices>(failure) }
                }
                filtersUnavailable = filterResult.isFailure
                filters = filterResult.getOrDefault(GameTextureReview.Choices())
                render = withContext(graphicsIo) { runCatching { GameRenderReview.preview(context,steamId) }.getOrNull() }
                if (restoreRequested) {
                    val applied = lastResolution
                    if (applied != null && render?.restores(applied) == true) reviewing = true
                    else {
                        lastResolution = null
                        record("해상도 복원 보류", "저장했던 해상도와 현재 설정이 달라요. 설정을 다시 확인하세요.")
                    }
                    restoreRequested = false
                }
                checked = true
            }
            val texturePlan = reviewingTexture
            val resolutionPlan = render
            val bundle = combined
            val proposed = graphics
            val current = SessionPrefs.savedFpsLimit(context, fpsKey)
            val restorePlan = remember(current, launchId) { runCatching { RuntimeReview.preview(context, launchId, null) }.getOrNull() }
            fun reviewTarget(fps: Int?) {
                val plan = runCatching { RuntimeReview.preview(context, launchId, fps) }.getOrNull()
                if (plan == null) {
                    record("최적화 보류", "게임 설정이 바뀌었어요. 다시 확인하세요.")
                } else {
                    val id = java.util.UUID.randomUUID().toString().take(8)
                    taskId = id
                    limit = plan
                    journal.write(id, TaskState.WAITING_APPROVAL)
                }
                optimize = false
            }
            val ttd = transport
            if (reviewTransport && ttd != null && addedScope != null) {
                AlertDialog(
                    onDismissRequest = { reviewTransport = false },
                    title = { Text(ttd.label) },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text("OpenTTD 14.1 · ${root.name}/openttd.cfg")
                            Text("게임 창 · ${ttd.before.label} → ${ttd.target.label}")
                            Text("화면 갱신 설정 · ${ttd.before.rate} → ${ttd.target.rate} Hz")
                            Text("직접 실행 Proton · ${ttd.launcher.label} → ${ttd.target.label}")
                            Text("실측 FPS 없음 · 게임 창 크기는 실제 화면에 따라 달라질 수 있어요.")
                            Text(if (ttd.restoring) "백업한 게임 설정과 실행 해상도를 함께 복원해요."
                                else "두 설정을 백업하고 함께 저장해요. 낮은 설정은 글자 선명도와 움직임의 부드러움을 줄일 수 있어요.")
                        }
                    },
                    dismissButton = { SecondaryButton(text = "취소", onClick = { reviewTransport = false }) },
                    confirmButton = {
                        PrimaryButton(text = if (ttd.restoring) "통합 복원 승인" else "통합 적용 승인", onClick = {
                            if (busy || sessionRunning) return@PrimaryButton
                            optimize = false
                            panelBusy = true
                            scope.launch {
                                try {
                                    withContext(graphicsIo) { OpenTtdReview.apply(context,root,addedScope,gameId,ttd) }
                                    bundleStatus = if (ttd.restoring) "OpenTTD 설정 복원 완료" else "OpenTTD 설정 저장 완료"
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) { bundleStatus = "저장을 확인하지 못했어요. 게임 최적화에서 설정과 복원 여부를 다시 확인하세요." }
                                finally { panelBusy = false }
                            }
                        })
                    }
                )
            } else if (texturePlan != null) {
                AlertDialog(
                    onDismissRequest = { reviewingTexture = null },
                    title = { Text("DXVK · 텍스처 필터링") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(texturePlan.label)
                            Text(if (texturePlan.restoring) "이 게임의 이전 필터링 값으로 복원해요."
                                else if (texturePlan.after == 8) "균형 · 8× 필터링으로 선명도와 GPU 부하를 절충해요."
                                else if (texturePlan.after > texturePlan.before) "화질 우선 · 예상 효과: 비스듬한 표면이 선명해질 수 있어요. GPU 부하가 늘 수 있어요."
                                else "성능 우선 · 예상 효과: 비스듬한 표면이 덜 선명해질 수 있어요. GPU 부하가 줄 수 있지만 FPS는 보장하지 않아요.")
                            Text("이 게임을 Proton으로 직접 실행할 때 DXVK에만 적용돼요. 드라이버와 해상도는 바꾸지 않아요.")
                        }
                    },
                    dismissButton = { SecondaryButton(text = "취소", onClick = { reviewingTexture = null }) },
                    confirmButton = {
                        PrimaryButton(
                            text = if (texturePlan.restoring) "텍스처 필터링 복원 승인" else "텍스처 필터링 적용 승인",
                            enabled = !busy && !sessionRunning,
                            onClick = {
                                if (busy || sessionRunning) return@PrimaryButton
                                optimize = false
                                panelBusy = true
                                scope.launch {
                                    try {
                                        withContext(graphicsIo) { GameTextureReview.apply(context, steamId, texturePlan) }
                                        record("텍스처 필터링", if (texturePlan.restoring) "복원 완료" else "설정 저장 완료")
                                    } catch (cancelled: CancellationException) { throw cancelled }
                                    catch (_: Exception) { record("텍스처 필터링", "저장 확인 실패 · 실행 상태와 설정을 다시 확인하세요.") }
                                    finally { panelBusy = false }
                                }
                            },
                        )
                    },
                )
            } else if (reviewing && (bundle != null || proposed != null || resolutionPlan != null)) {
                val restoring = if (bundle != null) bundle.goal == null else resolutionPlan?.restoring ?: (proposed?.backup != null)
                AlertDialog(
                    onDismissRequest = { reviewing = false },
                    title = { Text(if (resolutionPlan == null) "Quake III Arena · 게임 그래픽" else "실행 프로필 · 게임 해상도") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (bundle != null) {
                                Text("Steam 2200 · baseq3/q3config.cfg + 이 게임의 직접 실행 해상도")
                                if (bundle.recovery) Text("중단된 작업 · 현재 파일과 실행 설정을 다시 확인했어요. 최초 백업으로 복원하고 실행 설정을 다시 저장해요.")
                                if (bundle.goal == GraphicsGoal.BALANCED)
                                    Text("균형 · 게임 창과 Proton을 720p로 맞춰요. 동적 조명은 켜고 그림자는 끄며 텍스처 축소는 1단계로 설정해요.")
                                Text(bundle.changes)
                                Text(if (restoring) "두 설정을 최초 적용 전으로 복원해요."
                                    else "두 설정을 함께 저장해요. 화질을 높이면 부하가 늘 수 있어요. FPS 미측정.")
                            } else if (resolutionPlan != null) {
                                Text(resolutionPlan.label)
                                Text(resolutionPlan.pixelComparison)
                                Text("설정값으로 계산한 픽셀 수예요. 실제 FPS와 GPU 부하는 게임마다 달라요.")
                                Text(when {
                                    restoring -> "이 게임의 해상도를 이전 값으로 복원해요."
                                    resolutionPlan.higherQuality ->
                                        "화질 우선 · 직접 실행 해상도를 높여요. 작은 글자가 선명해질 수 있지만 GPU 부하가 늘 수 있어요."
                                    else -> "성능 우선 · 직접 실행 해상도를 낮춰요. GPU 부하가 줄 수 있지만 작은 글자가 흐려질 수 있어요."
                                })
                                Text("출력 크기와 드라이버는 그대로예요. 게임 자체의 설정에 따라 실제 렌더 크기는 다를 수 있어요.")
                            } else if (proposed != null) {
                            if (!restoring) Text(proposed.goal.title + " · baseq3/q3config.cfg")
                            Text(proposed.changes)
                            Text(if (restoring) "백업한 그래픽 설정으로 복원해요." else
                                "그림자·동적 조명은 0이 꺼짐이에요. 텍스처 축소 단계가 높을수록 덜 선명해요. 화질을 높이면 GPU 부하가 늘 수 있어요. FPS 미측정.")
                            Text("다음 기본 게임 실행부터 반영돼요. 모드나 실행 옵션에 따라 달라질 수 있어요. 드라이버와 FPS 제한은 그대로예요.")
                            }
                        }
                    },
                    dismissButton = { SecondaryButton(text = "취소", onClick = { reviewing = false }) },
                    confirmButton = {
                        PrimaryButton(text = if (resolutionPlan != null) {
                            if (restoring) "해상도 복원 승인" else "해상도 적용 승인"
                        } else if (restoring) "그래픽 복원 승인" else "그래픽 적용 승인", onClick = {
                            if (busy || sessionRunning) return@PrimaryButton
                            optimize = false
                            panelBusy = true
                            scope.launch {
                                try {
                                    withContext(graphicsIo) {
                                        if (bundle != null) ArenaBundle.apply(root,context.filesDir,steamId,ArenaBundle.launcher(context),bundle)
                                        else if (resolutionPlan != null) GameRenderReview.apply(context,steamId,resolutionPlan)
                                        else ArenaGraphics.apply(root,context.filesDir,steamId,requireNotNull(proposed))
                                    }
                                    if (bundle != null) bundleStatus = if (restoring) "게임 그래픽과 실행 해상도 복원 완료"
                                        else "게임 그래픽과 실행 해상도 저장 완료"
                                    if (resolutionPlan != null) lastResolution = resolutionPlan
                                    record("게임 그래픽", if (restoring) "복원 완료" else "백업 및 설정 저장 완료")
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) {
                                    if (bundle != null) bundleStatus = "통합 저장 확인 실패 · 게임 최적화에서 설정을 다시 확인하세요."
                                    record("게임 그래픽", "저장 확인 실패 · 게임 실행 상태와 설정을 다시 확인하세요.")
                                }
                                finally { panelBusy = false }
                            }
                        })
                    }
                )
            } else AlertDialog(
            containerColor = MaterialTheme.colorScheme.surface,
                onDismissRequest = { optimize = false },
                title = { Text("게임 그래픽 · $title") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        UniversalGraphicsAnalysis(context, root, prefix, steamId?.toString() ?: launchId, modelReady, sessionRunning)
                        Text("기존 수동 실행 설정 · 실측 FPS 없음")
                        if (witcher) {
                            Text("DroidDeck · 위쳐 3 실행 설정")
                            Text("FPS 제한과 지원되는 실행 옵션은 각각 승인 후 이 게임에만 저장하고 복원할 수 있어요. 게임 내부 설정은 그대로예요.")
                            if (checked && resolutionPlan == null)
                                Text("해상도 변경 보류 · Proton 직접 실행, 고정 720p 또는 1080p, 복원 기록과 일치하는 설정이 필요해요.")
                        }
                        if (resolutionPlan != null) {
                            Text("직접 실행 · ${resolutionPlan.label} · " + when {
                                resolutionPlan.restoring -> "복원"
                                resolutionPlan.higherQuality -> "화질 우선"
                                else -> "성능 우선"
                            })
                            SecondaryButton(text = if (resolutionPlan.restoring) "게임 해상도 복원 검토" else "게임 해상도 검토",
                                onClick = { reviewing = true })
                        }
                        if (ttd != null) {
                            SecondaryButton(text = ttd.label, onClick = { reviewTransport = true })
                        } else if (transportDetected) {
                            Text("OpenTTD 통합 변경 보류 · 14.1 창 모드, 직접 실행, 선택한 openttd.exe와 같은 폴더의 설정(-c openttd.cfg), 720p/30 또는 1080p/60, 수직 동기화 꺼짐 및 백업 일치가 필요해요.")
                        }
                        if (blocked && bundles.isEmpty())
                            Text("기존 통합 백업과 게임 경로·설정 또는 직접 실행 프로필이 맞지 않아 변경을 보류했어요.")
                        bundles.forEach { plan ->
                            SecondaryButton(text = plan.goal?.let { "${it.title} · 그래픽과 해상도 함께 검토" }
                                ?: "그래픽과 해상도 함께 복원 검토",
                                onClick = { combined = plan; graphics = null; reviewing = true })
                        }
                        arenaPlans.forEach { plan ->
                            SecondaryButton(text = when {
                                plan.backup != null -> "게임 그래픽 복원 검토"
                                plan.goal == GraphicsGoal.PERFORMANCE -> "게임 그래픽 검토"
                                else -> "${plan.goal.title} · 게임 그래픽 검토"
                            }, onClick = { combined = null; graphics = plan; reviewing = true })
                        }
                        filters.balanced?.let { plan ->
                            SecondaryButton(text = "균형 · 필터링 ${plan.label}", modifier = Modifier.testTag("game_texture_balanced"), onClick = { reviewingTexture = plan })
                        }
                        filters.standard?.let { plan ->
                            Text("DXVK · " + (if (plan.restoring) "복원" else "성능 우선") + " · ${plan.label}")
                            SecondaryButton(
                                text = if (plan.restoring) "텍스처 필터링 복원 검토" else "텍스처 필터링 검토",
                                modifier = Modifier.testTag(if (plan.restoring) "game_texture_restore" else "game_texture_performance"),
                                onClick = { reviewingTexture = plan },
                            )
                        }
                        filters.quality?.let { plan ->
                            SecondaryButton(text = "화질 우선 · 필터링 ${plan.label}", modifier = Modifier.testTag("game_texture_quality"), onClick = { reviewingTexture = plan })
                        }
                        if (!checked) Text("게임 그래픽 설정을 확인하는 중이에요.")
                        if (filtersUnavailable) Text("텍스처 설정을 읽지 못했어요. 닫았다 다시 열어 주세요.")
                        val fpsOnly = !witcher && !transportDetected && checked && !filtersUnavailable &&
                            resolutionPlan == null && bundles.isEmpty() && arenaPlans.isEmpty() &&
                            filters.balanced == null && filters.standard == null && filters.quality == null
                        if (fpsOnly) {
                            Text("현재 지원 범위 · FPS 제한만 변경 가능",
                                modifier = Modifier.testTag("optimization_fps_only"))
                            Text("게임 내부 해상도·그래픽 품질·수직 동기화는 변경되지 않아요. 자동 그래픽 최적화가 아닙니다.")
                            Text("$title · 게임 내부 설정의 자동 변경은 현재 지원되지 않습니다.")
                        }
                        Text("FPS 설정")
                        Text("FPS 제한은 최대값이에요. 실제 프레임을 높이거나 보장하지 않아요. 공유 드라이버·렌더러는 변경하지 않아요.")
                        Text("현재: " + if (current == 0) "제한 없음" else "$current FPS")
                        Actions {
                            for (fps in listOf(0, 30, 40, 45, 60, 90, 120)) {
                                SecondaryButton(text = if (fps == 0) "제한 해제" else "$fps FPS", compact = true, enabled = fps != current,
                                    onClick = { reviewTarget(fps) })
                            }
                        }
                        if (restorePlan != null) SecondaryButton(text = "이전 제한 검토", onClick = { reviewTarget(null) })
                        if (steamId == WitcherCalibration.APP) {
                            var evidence by remember(root,prefix) { mutableStateOf("") }
                            var reading by remember(root,prefix) { mutableStateOf(false) }
                            val reviewScope = rememberCoroutineScope()
                            fun capture(compare: Boolean) {
                                if (reading || sessionRunning) return
                                reading = true
                                reviewScope.launch {
                                    try {
                                        evidence = withContext(graphicsIo) {
                                            WitcherCalibration.review(steamId,compare) {
                                                val libraries = com.droiddeck.launcher.frontend.Library.steamLibraries(context).map { it.first }
                                                val dirs = com.droiddeck.launcher.frontend.Library.compatdataDirs(context,libraries)
                                                WitcherCalibration.Location(root,prefix,libraries,dirs)
                                            }
                                        }
                                    } finally { reading = false }
                                }
                            }
                            Text("위쳐 3 · 게임 내부 설정 (읽기 전용)")
                            Text("게임 버전 미확인 · Steam 빌드 번호만으로 4.04와 리마스터 5.x를 구분할 수 없어요.")
                            Text("렌더러 미확인 · 파일 이름만으로 DX11·DX12를 판별할 수 없어 게임 내부 설정과 실행 설정을 함께 적용할 수 없어요.")
                            Text("기준을 읽고 게임에서 그래픽 항목 하나를 바꾼 뒤 종료하고 비교하세요. user.settings의 일부 숫자만 앱 메모리에 보관해요. 게임이 실제로 사용한 파일인지는 확인되지 않아요.")
                            SecondaryButton(text = "비교 기준 읽기", enabled = !reading, onClick = { capture(false) })
                            SecondaryButton(text = "변경 후 설정 비교", enabled = !reading, onClick = { capture(true) })
                            if (reading) Text("설정 확인 중") else if (evidence.isNotEmpty()) Text(evidence)
                            TextButton(enabled = !reading, onClick = {
                                WitcherCalibration.clear()
                                evidence = "비교 기준을 지웠어요."
                            }) { Text("비교 기준 지우기") }
                        }
                    }
                },
                confirmButton = { SecondaryButton(text = "닫기", onClick = { optimize = false }) },
            )
        }
        limit?.let { plan ->
            Text("게임 FPS 제한 · ${FpsLimitHistory.label(plan.before)} → ${FpsLimitHistory.label(plan.after)}")
            Actions {
            PrimaryButton(text = if (plan.restoring) "이전 제한 복원 승인" else "제한 변경 승인", enabled = !sessionRunning && !busy, onClick = {
                panelBusy = true
                progress = "게임 설정 확인 중"
                dismissGameReview()
                record("적용 중 $taskId","FPS 제한 변경")
                scope.launch {
                    try {
                        journal.write(taskId,TaskState.APPLYING)
                        withContext(Dispatchers.IO) { RuntimeReview.apply(context, launchId, plan) }
                        journal.write(taskId,if (plan.restoring) TaskState.ROLLED_BACK else TaskState.SUCCEEDED)
                        record(if (plan.restoring) "복원 완료 $taskId" else "적용 완료 $taskId", "FPS 제한 ${plan.before} → ${plan.after}")
                    } catch (e: Exception) { journal.write(taskId,TaskState.FAILED); record("오류", e.message ?: "설정 변경 실패") }
                    finally { limit = null; panelBusy = false }
                }
            })
            SecondaryButton(text = "취소", enabled = !busy, onClick = { dismissGameReview(); journal.write(taskId,TaskState.CANCELED); record("취소 $taskId","FPS 제한"); limit = null })
            }
        }
        ChatFrame(expandedChat, { expandedChat = false }) {
        val chatReady = modelReady || localChat != null
        if (general) {
        Text("AI 대화", style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = { showModel = !showModel }) {
            Text(if (showModel) "모델 설정 닫기" else if (chatReady) "모델 설정" else "AI 모델 준비")
        }
        Text(GeneralAiChat.availability(chatReady, transfer.busy, sessionRunning, busy).message,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        if (showModel) AiModelPanel(sessionRunning || busy) { modelReady = it }
        } else if (sessionRunning || busy || transfer.busy) {
            Text(when {
                sessionRunning -> GeneralAiChat.Availability.GAME_RUNNING.message
                turnState?.id != null -> GeneralAiChat.Availability.REPLYING.message
                busy -> "작업이 끝나면 질문을 입력할 수 있어요."
                else -> GeneralAiChat.Availability.PREPARING.message
            })
        } else if (!chatReady && localKorean == null) {
            Text("내장 모델이 필요해요. AI 설정에서 설치하세요.",
                 style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(min = if (general) 0.dp else 84.dp, max = 220.dp),
            state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!general && conversation.isEmpty()) item {
            Text("이 게임에 대해 무엇이든 물어보세요.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(conversation) { (role, body) ->
            Surface(color = if (role == "나") MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
                contentColor = if (role == "나") com.droiddeck.launcher.ui.readablePanelText(MaterialTheme.colorScheme.surfaceVariant,
                    MaterialTheme.colorScheme.onSurface) else MaterialTheme.colorScheme.onSurface,
                shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(role, style = MaterialTheme.typography.labelMedium)
                    androidx.compose.foundation.text.selection.SelectionContainer { Text(body) }
                    if (general) TextButton(onClick = {
                        context.getSystemService(android.content.ClipboardManager::class.java)
                            ?.setPrimaryClip(android.content.ClipData.newPlainText("DroidDeck", body))
                    }) { Text("복사") }
                }
            }
        }
        }
        if (chatError.isNotBlank()) {
            Text(chatError, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (chatErrorCode.isNotBlank()) {
                Text(chatErrorCode, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = {
                    context.getSystemService(android.content.ClipboardManager::class.java)
                        ?.setPrimaryClip(android.content.ClipData.newPlainText("DroidDeck 오류 코드", chatErrorCode))
                }) { Text("오류 코드 복사") }
            }
        }
        turnState?.let { state ->
            state.log?.let { WorkLogView(it,state.id != null) }
            if (state.id != null) TextButton(enabled = !state.stopping, onClick = {
                ChatJobs.jobs.cancel(state.id,ChatJobs.CANCELLED)
            }) { Text("대화 중지") }
        }
        val inputFocus = remember { FocusRequester() }
        LaunchedEffect(store, expandedChat) {
            if ((general || expandedChat) && !sessionRunning && !busy) inputFocus.requestFocus()
        }
        OutlinedTextField(command, {
            if (general || gameReview == null) {
                ChatJobs.jobs.forget(store.key)
                if (store.pending) store.pending = false
            }
            command = it.take(1000); routed = null; chatError = ""; chatErrorCode = "" },
            label = { Text(if (general) "DroidDeck AI에게 질문" else "AI에게 원하는 작업을 말하세요") },
            placeholder = { Text(if (general) "예: 이 게임 초반에 뭘 하면 좋아?"
                else "예: 30 FPS 최적화, 한글 패치 만들기") },
            enabled = !sessionRunning && !busy, maxLines = 4,
            modifier = Modifier.fillMaxWidth().focusRequester(inputFocus).testTag(if (general) "general_chat_input" else "game_chat_input"))
        val backgroundAi = hanpaStates.values.any { it.id != null }
        if (backgroundAi && hanpa?.id == null) Text("한패 제작 중 · 작업이 끝나면 AI에게 보낼 수 있어요.")
        val sendEnabled = !backgroundAi && if (general) GeneralAiChat.canSend(command, chatReady, transfer.busy, sessionRunning, busy)
            else !sessionRunning && !busy && command.isNotBlank()
        Button(enabled = sendEnabled, onClick = {
            val question = command.trim()
            if (general) {
                if (!GeneralAiChat.canSend(question, chatReady, transfer.busy, sessionRunning, busy)) return@Button
                chatErrorCode = ""
                chatError = ChatJobs.start(context,store,
                    lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED),
                    command,GeneralAiChat.context(history),brief,localChat).orEmpty()
                return@Button
            }
            val previous = GameAgent.previousContext(history)
            chatError = ""
            chatErrorCode = ""
            fun acceptQuestion() {
                record("나", question)
                command = ""
            }
            if (!general && AgentFollowUp.pending(question) && (draft!=null || limit!=null)) {
                acceptQuestion()
                record("승인 대기 $taskId","이전 제안을 유지했습니다. 변경 내용을 확인한 뒤 아래 승인 버튼을 눌러주세요.")
                return@Button
            }
            if (draft != null || limit != null || gameReview != null) {
                chatError = "기존 제안을 승인하거나 취소한 뒤 다시 보내세요."
                return@Button
            }
            undoTarget=null
            if (!general) AgentFollowUp.undo(question,history)?.let { undo ->
                acceptQuestion()
                when (undo.type) {
                    AgentFollowUp.Type.MOD -> {
                        undoTarget=undo
                        recovery=listOf(undo.path)
                    }
                    AgentFollowUp.Type.KOREAN -> { taskId=undo.id; draft=null; limit=null; studio=undo.path }
                    AgentFollowUp.Type.RESOURCE -> { undoTarget=undo; resources=StudioTool.HISTORY to "" }
                    AgentFollowUp.Type.FPS -> {
                        val plan=runCatching { RuntimeReview.preview(context,launchId,null) }.getOrNull()
                        if (plan==null || undo.copy!="FPS 제한 ${plan.after} → ${plan.before}") {
                            record("복원 보류","현재 제한과 작업 기록이 일치하지 않습니다.")
                            return@Button
                        }
                        taskId=undo.id
                        draft=null
                        limit=plan
                    }
                    AgentFollowUp.Type.UNKNOWN -> {
                        record("복원 보류","적용 기록을 특정하지 못했습니다. 게임 파일이나 설정 이름을 알려주세요.")
                        return@Button
                    }
                }
                record("복원 검토 ${undo.id}","대상 · ${undo.path.ifBlank { undo.copy }} · 승인 전까지 변경하지 않습니다.")
                return@Button
            }
            planRequest=question
            projects = emptyList()
            if (!general) StudioTool.route(question)?.let { acceptQuestion(); resources = it to question; return@Button }
            if (!general && KoreanBuild.requested(question)) {
                acceptQuestion()
                startHanpa(HanpaRequest.Question(question))
                return@Button
            }
            if (transfer.busy) {
                chatError = GeneralAiChat.Availability.PREPARING.message
                return@Button
            }
            chatError = ChatJobs.start(context,store,
                lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED),
                command,previous,brief,localChat,target).orEmpty()
        }) { Text("AI에게 보내기") }
        }
        if (!general && !busy && chatError.isBlank()) history.lastOrNull()?.let { (role, body) ->
            if (role.startsWith("오류") || role.endsWith("보류") || role.startsWith("중지") || role.startsWith("적용 완료") || role.startsWith("복원 완료"))
                Text(when {
                    role.startsWith("적용 완료") -> "변경을 적용했어요."
                    role.startsWith("복원 완료") -> "복원했어요."
                    role.startsWith("오류") -> "작업을 완료하지 못했어요. AI 설정에서 기록을 확인하세요."
                    else -> body
                }, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (panelBusy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(progress)
        }
        if (!busy && !sessionRunning && projects.isEmpty()) examined?.takeIf { it.tables.size > 1 }?.let { overview ->
            Text(overview.coverage(opened))
            SecondaryButton(text = "검색한 언어 파일 모두 보기", onClick = { startHanpa(HanpaRequest.ReviewOnly) })
        }
        if (!busy && !sessionRunning && reviewQueue.isNotEmpty()) {
            SecondaryButton(text = "다음 초안 검토 · ${reviewQueue.size}개 남음", onClick = {
                studio = reviewQueue.first()
                reviewQueue = reviewQueue.drop(1)
            })
        }
        if (!busy && !sessionRunning && projects.isNotEmpty()) AlertDialog(
            containerColor = MaterialTheme.colorScheme.surface,
            onDismissRequest = { closeCandidates() },
            title = { Text("한글 패치 검토") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("한글 패치 · 언어 파일 ${projects.size}개")
            if (patchNotice.isNotBlank()) Text(patchNotice)
            examined?.let { Text(it.coverage(opened)); Text(it.scopeSummary(),modifier = Modifier.testTag("hanpa_scan_scope")) }
            var page by remember(projects) { mutableIntStateOf(0) }
            projects.drop(page*4).take(4).forEach { table ->
                Text("${table.path} · ${table.count}개")
                examined?.inspection(table.path)?.let { Text(it) }
                if (table.covered) Text("한국어 짝 파일 전체 일치 · 게임 언어 설정을 확인하세요.")
                else if (table.reference != null) Text("한국어 짝 파일에서 ${table.matched}개 재사용 가능")
                if (table.sample) Text("작은 예제 후보 · 직접 확인 가능")
                else if (table.gameplay) Text("대사·메뉴 후보")
                Row {
                    if (!table.applied && !table.covered) TextButton(enabled = !sessionRunning, onClick = {
                        val previous = hanpa?.result
                        if (previous != null && previous.scan === examined) startHanpa(HanpaRequest.Selected(previous,table))
                        else patchNotice = HanpaJobs.STALE
                    }) { Text("제작·이어하기") }
                    TextButton(enabled = !sessionRunning, onClick = { studio = table.path; projects = emptyList() }) { Text(if (table.applied) "적용됨 · 원본 복원 검토" else "검토·가져오기") }
                }
            }
            Row {
                if (page > 0) TextButton(onClick = { page-- }) { Text("이전") }
                if ((page+1)*4 < projects.size) TextButton(onClick = { page++ }) { Text("다음") }
            }
        } },
            confirmButton = { TextButton(onClick = { closeCandidates() }) { Text("닫기") } }
        )
        draft?.let { plan ->
            Text("승인 대기 · ${plan.path} · 원본 백업 후 설정 변경")
            Text("요청 · " + planRequest)
            Text("게임 동작과 안정성에 영향을 줄 수 있습니다. 오프라인 싱글 플레이에서만 사용하세요.")
            plan.preview.changes.forEach { Text("${it.key}   ${it.before} → ${it.after}") }
            Button(enabled = !busy && !sessionRunning, onClick = {
                panelBusy = true
                progress = "백업 및 변경 확인 중"
                dismissGameReview()
                record("적용 중 $taskId",plan.path)
                scope.launch {
                    try {
                        val backup = withContext(Dispatchers.IO) {
                            journal.write(taskId,TaskState.APPLYING,plan)
                            val saved = ModStudio.install(context, root, plan, taskId)
                            journal.write(taskId,TaskState.VERIFYING,plan)
                            check(ModStudio.readSource(root,plan.path) == plan.preview.proposed)
                            journal.write(taskId,TaskState.SUCCEEDED)
                            saved
                        }
                        record("적용 완료 $taskId", "${plan.path} · 백업 ${backup.name}")
                        draft = null
                    } catch (e: Exception) { journal.write(taskId,TaskState.FAILED); record("오류", e.message ?: "적용 실패") }
                    finally { panelBusy = false }
                }
            }) { Text("변경 승인") }
            TextButton(enabled = !busy && !sessionRunning, onClick = {
                val request = planRequest
                panelBusy = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            ModProjectStore.save(File(context.filesDir, "ai-mod-projects"),root,request,plan)
                        }
                        record("초안 저장", plan.path)
                    } catch (e: Exception) { record("오류",e.message ?: "저장 실패") }
                    finally { panelBusy = false }
                }
            }) { Text("모드 프로젝트로 저장") }
            TextButton(enabled = !busy, onClick = { dismissGameReview(); journal.write(taskId,TaskState.CANCELED); record("취소 $taskId",plan.path); draft = null }) { Text("제안 취소") }
        }
        if (general) TextButton(onClick = { showAdvanced = !showAdvanced }) { Text(if (showAdvanced) "고급 도구 접기" else "고급 도구") }
        @Composable fun settingsContent() {
        if (!general) {
            AiModelPanel(sessionRunning || busy) { modelReady = it }
            val managedTool by produceState(false, root) {
                value = withContext(Dispatchers.IO) {
                    runCatching { UnitySetup.installed(root, context.filesDir) != null }.getOrDefault(false)
                }
            }
            if (managedTool) TextButton(enabled = canStart, onClick = {
                showAdvanced = false
                patchNotice = ""
                patchTools = UnityToolGuide(UnityToolGuide.Runtime.UNKNOWN, false)
            }) { Text("설치한 XUnity 관리 · 제거") }
            TextButton(enabled = canStart, onClick = { showAdvanced = false; startHanpa(HanpaRequest.ReviewOnly) }) {
                Text("기존 한패 검토 · 가져오기")
            }
        }
        TextButton(enabled = !busy, onClick = { brief = !brief }) {
            Text(if (brief) "일반 대화 · 한 문단" else "일반 대화 · 자세히")
        }
        if (general && modelReady && !showModel) AiModelPanel(sessionRunning || busy) { modelReady = it }
        if (!general) TextButton(enabled = !busy && !sessionRunning, onClick = { resources=StudioTool.IMAGE to command }) {
            Text("이미지·압축 한패 / 모드 / 창작마당 / 복원")
        }
        Row {
            TextButton(enabled = !busy, onClick = { ChatJobs.jobs.forget(store.key); history.clear(); journal.clear(); store.clear(); limit = null; draft = null; command = ""; chatError = ""; chatErrorCode = "" }) { Text("새 대화 · 삭제") }
            TextButton(enabled = !busy && history.any { it.first == "나" }, onClick = {
                if (general || gameReview == null) ChatJobs.jobs.forget(store.key)
                command = history.last { it.first == "나" }.second
            }) { Text("다시 질문") }
            TextButton(enabled = !busy && gameReview == null, onClick = {
                days = when (days) { 7 -> 30; 30 -> 0; else -> 7 }
                ChatJobs.jobs.forget(store.key)
                store.days = days
                if (days == 0) journal.clear()
            }) { Text(if (days == 0) "저장 안 함" else "$days 일 보관") }
        }
        if (!general && !busy) {
        TextButton(enabled = !sessionRunning && !busy, onClick = { chooseTask = true }) {
            Text(selectedTask?.let { GameCommandRouter.label(it) } ?: "작업 자동 선택")
        }
        if (chooseTask) AlertDialog(containerColor = MaterialTheme.colorScheme.surface, onDismissRequest = { chooseTask = false }, title = { Text("작업 선택") }, text = {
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
        val data = report
        if (data == null && message.isEmpty() && scan != 0) {
            Text("설정과 로그를 찾는 중…")
            TextButton(onClick = { scan = 0 }) { Text("검색 취소") }
        } else {
            if (message.isNotEmpty()) Text(message)
            data?.let {
                Text("확인한 파일 ${it.files}개 · ${it.bytes / 1048576} MiB" + if (it.partial) " · 일부만 확인" else "")
                if (it.inputs.isEmpty()) Text("지원하는 로그, 설정 또는 언어 파일을 찾지 못했습니다.")
                if (showAdvanced) it.inputs.forEach { path ->
                    Text(path)
                    if (path.endsWith(".properties", true)) {
                        TextButton(enabled = !sessionRunning, onClick = { prefill = ""; studio = path }) { Text("한글 패치 제작") }
                    } else {
                        if (path.substringAfterLast('.').lowercase() in LanguageTable.formats) TextButton(onClick = { studio = path }) { Text("언어 표 검토") }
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
        if (!general) {
            Text("작업 기록", style = MaterialTheme.typography.titleSmall)
            history.asReversed().forEach { (role, body) ->
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text("$role · $body", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        }
        if (showAdvanced && general) settingsContent()
        else if (showAdvanced) AlertDialog(
            containerColor = MaterialTheme.colorScheme.surface,
            onDismissRequest = { showAdvanced = false },
            title = { Text("AI 설정") },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) { settingsContent() }
            },
            dismissButton = { SecondaryButton(text = "닫기", onClick = { showAdvanced = false }) },
            confirmButton = {
                TextButton(modifier = Modifier.testTag("settings_chat_open"), onClick = {
                    showAdvanced = false
                    expandedChat = true
                }) { Text("게임 대화 열기") }
            }
        )
    }
    }
    recovery?.let { paths -> GameRecoveryDialog(root, paths, sessionRunning, undoTarget?.copy, { path ->
        undoTarget?.let { record("복원 완료 ${it.id}",path) }
    }) { dismissGameReview(); recovery = null; undoTarget=null } }
    local?.let { GamePatchDialog(root, it, initialCommand = prefill) { local = null } }
    cloud?.let { AiFileAdvisorDialog(File(root, it), root, initialQuestion = prefill.ifBlank { "오류 원인을 분석하고 안전한 해결 방법을 알려줘." }) { cloud = null } }
    resources?.let { (tool,q) -> key(store,tool) { ContentStudio(root,steamId,tool,q,undoTarget?.copy,{ message,folder,restored ->
        val id=if (restored) history.lastOrNull { it.first.startsWith("리소스 적용 ") && it.second.substringBefore('\n')==folder }?.first?.substringAfterLast(' ')
            else java.util.UUID.randomUUID().toString().take(8)
        record(if (restored) "복원 완료 ${id.orEmpty()}" else "리소스 적용 $id","$folder\n$message")
    }, discovered, localKorean, resourceIo) { dismissGameReview(); discovered=emptyList(); resources=null; undoTarget=null } } }
    modStudio?.let { ModStudioDialog(root, it, initialRequest = prefill) { modStudio = null } }
}

@Composable
private fun ChatFrame(expanded: Boolean, close: () -> Unit, content: @Composable () -> Unit) {
    if (!expanded) {
        content()
        return
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false
    )) {
        Surface(Modifier.fillMaxSize().testTag("game_chat_screen")) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("게임 대화", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = close, modifier = Modifier.testTag("game_chat_close")) { Text("닫기") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
            }
        }
    }
}

@Composable
internal fun GeneralChatButton(onOpen: () -> Unit) {
    TextButton(onClick = onOpen, modifier = Modifier.testTag("general_chat_open")) { Text("AI 대화", maxLines = 1) }
}

@Composable
internal fun GeneralChatScreen(modifier: Modifier = Modifier, localChat: ((String,String) -> String)? = null, onDismiss: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    Surface(
        modifier = modifier.fillMaxSize().testTag("general_chat_screen"),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("general_chat_close")) { Text("닫기") }
            GameAiPanel("DroidDeck AI", File(LocalContext.current.noBackupFilesDir, "general-chat"),
                SessionState.running, "general", general = true, localChat = localChat)
        }
    }
}
