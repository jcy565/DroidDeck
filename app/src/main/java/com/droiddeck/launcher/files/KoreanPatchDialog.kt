package com.droiddeck.launcher.files

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.droiddeck.launcher.ui.GlideDialog
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import com.droiddeck.launcher.session.AppEventLog
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

@Composable
internal fun KoreanPatchDialog(root: File, path: String, localKorean: (String) -> String,
                               localReady: () -> Boolean = { true },
                               coverage: String? = null,
                               inspection: String? = null,
                               expectedScan: KoreanBuild.Scan? = null,
                               onVerified: (Boolean) -> Unit = {},
                               observedLocal: ((String, (WorkStage, Long?) -> Unit) -> String)? = null,
                               close: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { AiCredentials(ctx.applicationContext) }
    val plan = remember { ChatGptPlanAi(ctx.applicationContext) }
    var account by remember { mutableStateOf(ChatGptPlanAi.Account("", false, false)) }
    var showDetails by remember(root, path) { mutableStateOf(false) }
    var showExternal by remember(root, path) { mutableStateOf(false) }
    var usePlan by remember { mutableStateOf(false) }
    var useFree by remember { mutableStateOf(false) }
    val projectFile = remember(root, path) { KoreanBuild.projectFile(ctx.filesDir,root,path) }
    val backups = File(ctx.filesDir, "game-patch-backups")
    val referencePath = remember(path) { LanguageTable.koreanCompanion(path) }
    var hasReference by remember(root, path) { mutableStateOf(false) }
    var project by remember { mutableStateOf(KoreanProperties.Project(path, emptyMap())) }
    var entries by remember { mutableStateOf(emptyList<KoreanProperties.Entry>()) }
    var source by remember { mutableStateOf("") }
    var index by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var consent by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<KoreanDrafts.Preview?>(null) }
    var backup by remember { mutableStateOf<File?>(null) }
    var batching by remember { mutableStateOf(false) }
    var stopBatch by remember { mutableStateOf(false) }
    var nextBatch by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    // Native callbacks run on the worker/IO thread, never mutate Compose state there.
    val nativeLog = remember(root,path) { MutableStateFlow<WorkLog?>(null) }
    val observedLog by nativeLog.collectAsState(context = Dispatchers.Main.immediate)
    val entry = entries.getOrNull(index)
    val review by remember { derivedStateOf { KoreanDrafts.review(entries, project) } }
    fun edit(i: Int) {
        index = i
        val current = entries[i]
        draft = project.rows[current.key]?.takeIf { it.fingerprint == KoreanProperties.digest(current.source) }?.value.orEmpty()
        consent = false
        preview = null
    }
    fun resumeReview(fallback: Int) {
        val missing = review.untranslated.singleOrNull()
        edit(if (missing != null && review.ready.size == entries.lastIndex) missing else fallback)
    }
    fun act(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        nativeLog.value = null
        // Return to Android's main thread after file I/O before changing dialog state.
        scope.launch(Dispatchers.Main.immediate) {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: ChatGptPlanAi.LoginFailure) { message = e.label }
            catch (e: Exception) { message = e.localizedMessage ?: "작업에 실패했습니다." }
            finally { busy = false; batching = false }
        }
    }
    suspend fun persist(next: KoreanProperties.Project) {
        withContext(Dispatchers.IO) { KoreanProperties.saveCurrent(projectFile, project, next) }
        project = next
        preview = null
    }
    fun stopped() = check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE, SessionPhase.FAILED)) { "게임 세션을 종료하세요." }
    suspend fun readSource() = withContext(Dispatchers.IO) {
        LocalGameAdvisor.decode(GamePatchStore.readTarget(GamePatchStore.source(root, path)))
    }
    suspend fun refresh(current: String? = null) {
        preview = null
        val text = current ?: readSource()
        val parsed = LanguageTable.parse(path, text)
        val matching = withContext(Dispatchers.IO) { GamePatchStore.findMatchingBackup(root, path, backups) }
        val referenceAvailable = withContext(Dispatchers.IO) {
            referencePath?.let {
                runCatching { GamePatchStore.source(root, it).isFile }.getOrDefault(false)
            } ?: false
        }
        // Publish a coherent review only after the source and recovery checks have finished.
        entries = parsed
        source = text
        backup = matching
        hasReference = referenceAvailable
        if (entries.isNotEmpty()) resumeReview(0)
    }
    suspend fun checkPreviewSource(expected: String) {
        val current = readSource()
        if (current != expected) {
            nextBatch = 0
            refresh(current)
            error("게임 언어 파일이 바뀌었습니다. 원문을 확인한 뒤 다시 미리보세요.")
        }
    }
    // A separate review or background producer may have saved newer corrections.
    // Refresh the displayed project instead of exporting or installing an old snapshot.
    suspend fun checkProjectSnapshot(expected: KoreanProperties.Project) {
        val current = withContext(Dispatchers.IO) {
            if (projectFile.exists()) projectFile.inputStream().use { KoreanProperties.decode(it,path) }
            else KoreanProperties.Project(path,emptyMap())
        }
        if (current != expected) {
            project = current
            nextBatch = 0
            refresh()
            error("다른 화면에서 초안이 변경됐어요. 최신 초안을 확인하고 다시 시도하세요.")
        }
    }
    LaunchedEffect(root, path) {
        withContext(Dispatchers.Main.immediate) {
            try {
                project = withContext(Dispatchers.IO) {
                    if (projectFile.exists()) projectFile.inputStream().use { KoreanProperties.decode(it, path) } else project
                }
                key = withContext(Dispatchers.IO) { runCatching { store.load() }.getOrDefault("") }
                account = withContext(Dispatchers.IO) { runCatching { plan.account() }.getOrDefault(ChatGptPlanAi.Account("", false, false)) }
                val reviewed = expectedScan?.let { scan ->
                    withContext(Dispatchers.IO) { KoreanBuild.reviewedText(root,scan,path) }
                }
                refresh(reviewed)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = e.localizedMessage ?: "프로젝트를 열 수 없습니다." }
            finally { busy = false }
        }
    }
    suspend fun translate(e: KoreanProperties.Entry, approvedPlan: Boolean, approvedFree: Boolean, freeKey: String): KoreanAiTranslator.Draft =
        withContext(Dispatchers.IO) {
            KoreanAiTranslator.translateLocal(e.source,
                local = { part ->
                    val observed = observedLocal
                    if (observed == null) localKorean(part) else {
                        // Each actual native invocation (including long-text segments)
                        // has its own observer and a clearly separated phase sequence.
                        nativeLog.update {
                            (it ?: WorkLog(java.util.UUID.randomUUID().toString())).record(WorkStage.PREPARE)
                        }
                        val observer = HanpaInferenceObserver { stage, count ->
                            nativeLog.update { it?.record(stage,count) }
                        }
                        try {
                            observed(part,observer::report)
                        } finally {
                            observer.close()
                            nativeLog.update { it?.record(WorkStage.ENDED) }
                        }
                    }
                },
                plan = if (approvedPlan && runCatching { plan.account().let { it.connected && !it.paused } }.getOrDefault(false)) ({
                    plan.analyze(KoreanAiTranslator.QUESTION, e.source, translation = true)
                }) else null,
                free = if (approvedFree && freeKey.isNotBlank()) ({
                    requestAi(freeKey, HybridAi.FREE_MODEL, KoreanAiTranslator.QUESTION, e.source, translation = true)
                }) else null)
        }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) act {
            // The platform document picker can outlive the source snapshot we displayed.
            // Re-read it after selection and again before creating/writing export contents.
            val expected = source
            val saved = project
            checkPreviewSource(expected)
            checkProjectSnapshot(saved)
            val ready = review.ready
            require(ready.isNotEmpty()) { "현재 버전에 맞는 번역이 없습니다." }
            val exported = saved.copy(rows = ready)
            val bytes = withContext(Dispatchers.IO) { KoreanProperties.encode(exported) }
            checkProjectSnapshot(saved)
            checkPreviewSource(expected)
            withContext(Dispatchers.IO) {
                requireNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
            }
            message = "패치를 내보냈습니다."
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) act {
            val incoming = withContext(Dispatchers.IO) {
                requireNotNull(ctx.contentResolver.openInputStream(uri)).use { KoreanProperties.decode(it, path) }
            }
            val expected = source
            val saved = project
            checkPreviewSource(expected)
            checkProjectSnapshot(saved)
            val result = KoreanDrafts.mergeImport(entries, saved, incoming)
            if (result.added > 0) {
                checkPreviewSource(expected)
                persist(result.project)
                if (entries.isNotEmpty()) resumeReview(index)
            }
            message = result.describe()
        }
    }
    val scroll = rememberScrollState()
    PatchReviewWindow(busy, close) {
        Column(Modifier.fillMaxWidth().verticalScroll(scroll)) {
            Text(if (coverage == null) path.substringAfterLast('/') else path, style = MaterialTheme.typography.titleMedium)
            coverage?.let { Text(it) }
            inspection?.let { Text(it) }
            TextButton(onClick = { showDetails = !showDetails }) {
                Text(if (showDetails) "파일 세부 정보 접기" else "파일 세부 정보")
            }
            if (showDetails) Text(path, style = MaterialTheme.typography.bodySmall)
            if (busy) LinearProgressIndicator()
            observedLog?.let { WorkLogView(it,busy) }
            if (batching) {
                Text(message)
                TextButton(enabled = !stopBatch, onClick = { stopBatch = true }) {
                    Text(if (stopBatch) "중단 요청됨" else "현재 항목 저장 후 중단")
                }
            }
            if (entry != null && backup == null) {
                val fillsKorean = remember(path,source) { LanguageTable.fillsKorean(path,source) }
                if (fillsKorean)
                    Text("빈 한국어 셀만 채웁니다. 영어 원문과 기존 번역은 유지합니다.")
                val completed = review.ready.size
                val saved = project.rows[entry.key]?.takeIf { it.fingerprint == KoreanProperties.digest(entry.source) }?.value.orEmpty()
                val dirty = draft != saved
                Text("현재 버전에 맞는 번역 $completed / ${entries.size} · 현재 ${index + 1}번째")
                if (completed == entries.size && !dirty && review.englishNotes.isEmpty() && review.translationHeadings.isEmpty())
                    Text("이 파일의 초안이 모두 준비됐어요. 게임 전체 번역 여부는 확인되지 않았어요.")
                if (showDetails) Text("원문 변경 ${review.changed.size}개 · 신규 또는 미번역 ${review.untranslated.size}개 · 남은 분량 ${review.characters}자")
                if (review.removed.isNotEmpty()) {
                    Text("현재 파일에서 사라진 항목 ${review.removed.size}개는 프로젝트에 보관하고 패치에서 제외합니다.")
                }
                if (!localReady()) Text("내장 모델을 설치하면 AI가 번역해요. 직접 입력하거나 기존 번역도 가져올 수 있어요.")
                val pending = remember(entries, project, nextBatch) {
                    KoreanDrafts.pending(entries, project, nextBatch, automatic = true)
                }
                if (pending.isEmpty() && completed < entries.size)
                    Text("남은 항목은 한국어가 포함됐거나 글자가 없어 자동 번역에서 제외했어요. 직접 검토할 수 있어요.")
                Button(enabled = !busy && !dirty && pending.isNotEmpty(), onClick = { act {
                    // Batch processing is strictly offline. External transfer requires per-item approval.
                    val epoch = AiGameGate.epoch()
                    AiGameGate.check(epoch)
                    val expected = source
                    checkPreviewSource(expected)
                    batching = true
                    stopBatch = false
                    preview = null
                    var success = 0
                    var failed = 0
                    var firstFailure: AppEventLog.Hint? = null
                    var blockedRemaining: AppEventLog.Hint? = null
                    var generated = 0
                    fun failedRow(hint: AppEventLog.Hint, position: Int, hasMore: Boolean): Boolean {
                        if (firstFailure == null) firstFailure = hint
                        failed++
                        if (!KoreanAiTranslator.blocksBatch(hint)) return false
                        // Keep the failed row at the head of the next retry. Previously
                        // the review dialog could launch the broken worker up to 10 times.
                        nextBatch = position
                        if (hasMore) blockedRemaining = hint
                        return true
                    }
                    fun counts(): String {
                        val saved = review.ready.size
                        return "이번 작업 · AI 생성 ${generated}개 · 새로 저장 ${success}개 · 실패 ${failed}개\n이 파일 · 유효한 저장본 ${saved}개 · 검토 필요 ${entries.size - saved}개"
                    }
                    for ((i, position) in pending.withIndex()) {
                        if (stopBatch) break
                        AiGameGate.check(epoch)
                        val item = entries[position]
                        nextBatch = (position + 1) % entries.size
                        currentCoroutineContext().ensureActive()
                        // A changed source invalidates this batch's positions and text.
                        // Keep already saved rows, refresh the review and stop the old batch.
                        if (i > 0) checkPreviewSource(expected)
                        message = "오프라인 번역 ${i + 1} / ${pending.size}\n${counts()}"
                        val translated = try {
                            val suggestion = KoreanDrafts.suggest(entries, position, project)
                            val candidate = suggestion?.let { KoreanAiTranslator.Draft(it, "번역 메모리 · 용어집") }
                                ?: if (localReady()) translate(item, false, false, "") else throw AppEventLog.ModelFailure(AppEventLog.Hint.NO_MODEL)
                            LanguageTable.validateReplacement(path, item.source, candidate.text)
                            if (suggestion == null) generated++
                            candidate
                        }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) {
                            val hint = AppEventLog.hint(e).takeUnless { it == AppEventLog.Hint.UNKNOWN }
                                ?: AppEventLog.Hint.NO_DRAFT
                            if (failedRow(hint, position, i < pending.lastIndex)) break
                            continue
                        }
                        catch (_: OutOfMemoryError) {
                            failedRow(AppEventLog.Hint.MEMORY, position, i < pending.lastIndex)
                            break
                        }
                        AiGameGate.check(epoch)
                        checkPreviewSource(expected)
                        persist(project.copy(rows = project.rows + (item.key to KoreanProperties.Translation(KoreanProperties.digest(item.source), translated.text))))
                        success++
                    }
                    resumeReview(index)
                    val result = when {
                        stopBatch -> AppEventLog.Result.STOPPED
                        failed == 0 -> AppEventLog.Result.DONE
                        success > 0 -> AppEventLog.Result.PARTIAL
                        else -> AppEventLog.Result.FAILED
                    }
                    val hint = when {
                        failed == 0 -> AppEventLog.Hint.NONE
                        else -> firstFailure ?: AppEventLog.Hint.NO_DRAFT
                    }
                    AppEventLog.record(ctx, AppEventLog.Work.PATCH, AppEventLog.Step.TRANSLATE, result, hint)
                    val failureCode = AppEventLog.errorCode(AppEventLog.Work.PATCH, AppEventLog.Step.TRANSLATE, result, hint)
                    val blocked = blockedRemaining
                    val blockedCode = blocked?.let {
                        if (it != hint) AppEventLog.record(ctx, AppEventLog.Work.PATCH, AppEventLog.Step.TRANSLATE, result, it)
                        AppEventLog.errorCode(AppEventLog.Work.PATCH, AppEventLog.Step.TRANSLATE, result, it)
                    }
                    message = counts() + (failureCode?.let { "\n번역 첫 실패 [$it] · ${hint.title}" } ?: "") + "\n" + when {
                        stopBatch -> "중단했어요. 다음 작업에서 저장되지 않은 항목을 이어갈 수 있어요."
                        blocked != null -> "AI 작업 중단 [$blockedCode] · 저장된 초안은 유지돼요. 이후 남은 항목을 이어갈 수 있어요."
                        failed > 0 && !localReady() -> "내장 모델을 설치하거나 직접 입력하세요."
                        failed > 0 -> "실패한 항목은 다시 시도하거나 직접 편집하세요."
                        else -> "설치 전에 번역 품질을 확인하세요."
                    }
                } }) { Text("AI 초안 만들기 · 최대 10개") }
                if (hasReference && referencePath != null) {
                    Text("기존 한국어 파일은 읽기만 하고 그대로 둡니다.")
                    TextButton(enabled = !busy && !dirty, onClick = { act {
                        val expected = source
                        checkPreviewSource(expected)
                        val existing = project
                        val next = withContext(Dispatchers.IO) {
                            val korean = LocalGameAdvisor.decode(
                                GamePatchStore.readTarget(GamePatchStore.source(root, referencePath))
                            )
                            KoreanDrafts.fillReference(expected, existing, referencePath, korean)
                        }
                        checkPreviewSource(expected)
                        val count = next.rows.size - existing.rows.size
                        if (count > 0) {
                            persist(next)
                            resumeReview(index)
                        }
                        message = if (count == 0) "새로 채울 수 있는 번역이 없습니다. 기존 번역은 유지했습니다."
                            else "기존 한국어에서 빈 초안 ${count}개를 채웠습니다. 게임에는 아직 적용하지 않았습니다."
                    } }) { Text("기존 한국어로 빈 초안 채우기") }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("번역 확인·편집", style = MaterialTheme.typography.titleSmall)
                if (showDetails) Text(entry.key, style = MaterialTheme.typography.bodySmall)
                Text(entry.source)
                OutlinedTextField(draft, { draft = it.take(4096); preview = null }, enabled = !busy, label = { Text("한국어 번역") })
                remember(entry.source, draft) { KoreanProperties.nextPlaceholder(entry.source, draft) }?.let { next ->
                    TextButton(enabled = !busy, onClick = {
                        draft += next
                        preview = null
                        consent = false
                    }) { Text("끝에 추가 · $next") }
                }
                if (KoreanDrafts.hasEnglishNote(entry.source, draft)) {
                    Text("괄호 안에 영문 설명이 남았을 수 있습니다. 원문과 비교해 주세요.", color = MaterialTheme.colorScheme.tertiary)
                }
                if (KoreanDrafts.hasTranslationHeading(entry.source, draft)) {
                    Text("번역 안내 문구만 남았을 수 있습니다. 원문과 비교해 주세요.", color = MaterialTheme.colorScheme.tertiary)
                }
                if (!dirty) {
                    ReviewJump("영문 설명 확인", review.englishNotes, index, !busy, ::edit)
                    ReviewJump("번역문 누락 확인", review.translationHeadings, index, !busy, ::edit)
                }
                if (index in review.changed) {
                    Text("이전 버전 번역 · " + project.rows.getValue(entry.key).value)
                }
                if (index in review.invalid) Text("이전 번역이 파일 형식에 맞지 않아 설치에서 제외됩니다. 내용을 수정한 뒤 저장하세요.")
                if (review.invalid.isNotEmpty()) Text("형식 오류 ${review.invalid.size}개는 설치와 내보내기에서 제외합니다.")
                val pendingRows = review.changed + review.untranslated + review.invalid
                if (pendingRows.singleOrNull() == index) {
                    if (!dirty && index in review.untranslated) {
                        Text("미번역 항목이 1개 남았습니다. 직접 입력하거나 ‘이 항목 AI 번역’을 누르세요.")
                    }
                } else if (pendingRows.isNotEmpty()) {
                    TextButton(enabled = !busy && !dirty, onClick = {
                        val position = pendingRows.indexOf(index)
                        edit(pendingRows[(position + 1) % pendingRows.size])
                    }) { Text("다음 번역 대상") }
                }
                fun saveEntry(advance: Boolean) = act {
                    // Both manual and AI drafts refer to the source displayed in this review.
                    // Do not save a newly stale row as though it were current.
                    checkPreviewSource(source)
                    LanguageTable.validateReplacement(path, entry.source, draft)
                    val row = KoreanProperties.Translation(KoreanProperties.digest(entry.source), draft)
                    val next = project.copy(rows = project.rows + (entry.key to row))
                    persist(next)
                    if (advance) KoreanDrafts.pending(entries, next, index + 1).firstOrNull()?.let(::edit)
                    message = "번역을 저장했습니다."
                }
                TextButton(enabled = !busy && dirty, onClick = { saveEntry(false) }) { Text("번역 저장") }
                if (dirty && pendingRows.any { it != index }) {
                    TextButton(enabled = !busy, onClick = { saveEntry(true) }) { Text("저장 후 다음 미완료 항목") }
                }
                if (dirty) TextButton(enabled = !busy, onClick = { edit(index) }) { Text("편집 취소") }
                TextButton(enabled = !busy && !dirty && index > 0, onClick = { edit(index - 1) }) { Text("이전 항목") }
                TextButton(enabled = !busy && !dirty && index < entries.lastIndex, onClick = { edit(index + 1) }) { Text("다음 항목") }
                val suggestion = remember(entries, index, project) { KoreanDrafts.suggest(entries, index, project) }
                if (suggestion != null && !dirty && suggestion != saved) {
                    TextButton(enabled = !busy, onClick = {
                        draft = suggestion
                        preview = null
                        consent = false
                        message = "기존 번역 또는 용어집에서 찾은 초안입니다. 확인 후 저장하세요."
                    }) { Text("오프라인 추천 · $suggestion") }
                }
                TextButton(onClick = {
                    showExternal = !showExternal
                    consent = false
                    if (!showExternal) { usePlan = false; useFree = false }
                }) { Text(if (showExternal) "외부 AI 설정 접기" else "외부 AI 설정") }
                if (showExternal) {
                Text("내장 AI로 먼저 번역 · 필요시 ChatGPT 구독 또는 무료 모델 이용")
                Text(if (account.connected && !account.paused) "ChatGPT 구독 연결됨" else "ChatGPT 구독 미연결 또는 사용 중지")
                if (!account.connected) TextButton(enabled = !busy, onClick = { act {
                    account = plan.signIn()
                    message = account.signInLabel + " 추가 크레딧 사용은 ChatGPT 설정에서 제한하세요."
                } }) { Text("Continue with ChatGPT") }
                Text("ChatGPT 도움 허용 (추가 크레딧 사용은 계정에서 제한)")
                Switch(usePlan, { usePlan = it; consent = false }, enabled = !busy && account.connected && !account.paused)
                Text("무료 OpenRouter 도움 허용")
                Switch(useFree, { useFree = it; consent = false }, enabled = !busy)
                if (useFree) OutlinedTextField(key, { key = it.take(512); consent = false }, enabled = !busy, singleLine = true, visualTransformation = PasswordVisualTransformation(), label = { Text("무료 OpenRouter API 키") })
                if (usePlan || useFree) {
                    Text("현재 표시된 원문 한 항목을 허용한 외부 AI로 전송하는 데 동의")
                    Checkbox(consent, { consent = it }, enabled = !busy)
                }
                }
                TextButton(enabled = !busy && !dirty, onClick = { act {
                    val approvedPlan = usePlan && consent
                    val approvedFree = useFree && consent
                    consent = false
                    // A reviewed row may have changed while the dialog was open.
                    // Do not send stale source text to any provider, even with consent.
                    val expected = source
                    checkPreviewSource(expected)
                    fun reportFailure(hint: AppEventLog.Hint) {
                        val result = AppEventLog.Result.FAILED
                        AppEventLog.record(ctx, AppEventLog.Work.PATCH, AppEventLog.Step.TRANSLATE, result, hint)
                        message = "번역 실패 [${AppEventLog.errorCode(AppEventLog.Work.PATCH, AppEventLog.Step.TRANSLATE, result, hint)}] · ${hint.title}"
                    }
                    val translation = try {
                        val value = translate(entry, approvedPlan, approvedFree, key.trim())
                        AppEventLog.modelCheck(AppEventLog.Hint.NO_DRAFT) {
                            LanguageTable.validateReplacement(path, entry.source, value.text)
                        }
                        value
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) {
                        val hint = AppEventLog.hint(e).takeUnless { it == AppEventLog.Hint.UNKNOWN } ?: AppEventLog.Hint.NO_DRAFT
                        reportFailure(hint)
                        return@act
                    } catch (_: OutOfMemoryError) {
                        // The route wrapper handles Exceptions, but allocation failure is an Error.
                        // Preserve the previously saved project and permit an explicit retry.
                        reportFailure(AppEventLog.Hint.MEMORY)
                        return@act
                    }
                    checkPreviewSource(expected)
                    draft = translation.text
                    preview = null
                    account = withContext(Dispatchers.IO) { runCatching { plan.account() }.getOrDefault(account) }
                    message = translation.provider + " 초안 · 번역문을 확인한 뒤 저장하세요."
                } }) { Text("이 항목 AI 번역") }
                TextButton(enabled = !busy && !dirty, onClick = { import.launch(arrayOf("*/*")) }) { Text("패치 가져오기") }
                TextButton(enabled = !busy && !dirty && completed > 0, onClick = { export.launch("translation.ddko") }) { Text("패치 내보내기") }
                TextButton(enabled = !busy && !dirty && completed > 0, onClick = { act {
                    preview = null
                    message = ""
                    val original = source
                    val savedProject = project
                    checkPreviewSource(original)
                    checkProjectSnapshot(savedProject)
                    val proposed = withContext(Dispatchers.Default) { KoreanDrafts.preview(original, savedProject) }
                    checkProjectSnapshot(savedProject)
                    checkPreviewSource(original)
                    preview = proposed
                } }) { Text("설치 미리보기") }
                preview?.takeUnless { dirty }?.let { proposed ->
                    var page by remember(proposed) { mutableIntStateOf(0) }
                    val changed = proposed.changes
                    if (changed.isNotEmpty()) Text("실제 변경 ${changed.size}개 · ${page+1}쪽")
                    changed.drop(page*5).take(5).forEach { item ->
                        Text(item.key)
                        Text((if (fillsKorean) "영어 유지 · " else "− ") + item.source)
                        val value = proposed.review.ready.getValue(item.key).value
                        Text("+ " + value)
                        if (KoreanDrafts.hasEnglishNote(item.source, value)) {
                            Text("괄호 안에 영문 설명이 있을 수 있습니다.", color = MaterialTheme.colorScheme.tertiary)
                        }
                        if (KoreanDrafts.hasTranslationHeading(item.source, value)) {
                            Text("번역 안내 문구만 남았을 수 있습니다.", color = MaterialTheme.colorScheme.tertiary)
                        }
                    }
                    Row {
                        if (page > 0) TextButton(onClick = { page-- }) { Text("이전 변경") }
                        if ((page+1)*5 < changed.size) TextButton(onClick = { page++ }) { Text("다음 변경") }
                    }
                    val total = changed.size + proposed.retained
                    if (fillsKorean) Text("번역 대상 한국어 빈칸 ${total}개 중 ${changed.size}개를 채웁니다.")
                    else if (proposed.retained == 0) Text("이 파일의 ${total}개 항목이 모두 바뀝니다.")
                    else Text("이 파일의 전체 ${total}개 중 ${changed.size}개가 바뀌고 ${proposed.retained}개는 원문으로 남습니다.")
                    proposed.firstRetained?.let { position ->
                        Text(proposed.reasons)
                        TextButton(enabled = !busy, onClick = {
                            edit(position)
                            scope.launch { scroll.scrollTo(0) }
                        }) { Text("원문으로 남는 항목 검토") }
                    }
                    if (proposed.rendered != proposed.source) {
                        TextButton(enabled = !busy && !dirty, onClick = { act {
                            preview = null
                            val saved = project
                            checkPreviewSource(proposed.source)
                            checkProjectSnapshot(saved)
                            withContext(Dispatchers.IO) { synchronized(SessionState.startLock) {
                                stopped()
                                // In-process draft writers use the same lock. A new correction
                                // must not arrive between this final comparison and installation.
                                synchronized(KoreanProperties) {
                                    val current = if (projectFile.exists())
                                        projectFile.inputStream().use { KoreanProperties.decode(it,path) }
                                    else KoreanProperties.Project(path,emptyMap())
                                    check(current == saved) { "다른 화면에서 초안이 변경됐어요. 파일을 다시 열어 주세요." }
                                    GamePatchStore.apply(root, path, proposed.source.toByteArray(), proposed.rendered.toByteArray(), backups)
                                }
                            } }
                            onVerified(true)
                            refresh()
                            message = "패치를 적용했습니다. 게임에서 표시를 확인하세요."
                        } }) { Text("백업 후 설치") }
                        Text("게임 내 한글 폰트 표시는 미검증입니다.")
                    }
                }
            }
            backup?.let { saved ->
                TextButton(enabled = !busy, onClick = { act {
                    withContext(Dispatchers.IO) { synchronized(SessionState.startLock) { stopped(); GamePatchStore.restore(root, saved, path) } }
                    onVerified(false)
                    refresh()
                    message = "원본으로 복원했습니다."
                } }) { Text("패치 제거 · 원본 복원") }
            }
            if (!batching) Text(message)
        }
    }
}

@Composable
private fun PatchReviewWindow(busy: Boolean, close: () -> Unit, content: @Composable () -> Unit) {
    GlideDialog(
        onDismissRequest = { if (!busy) close() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("한글 패치 제작", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = close, enabled = !busy) { Text("닫기") }
                }
                Box(Modifier.weight(1f)) { content() }
            }
        }
    }
}

@Composable
private fun ReviewJump(label: String, rows: List<Int>, index: Int, enabled: Boolean, edit: (Int) -> Unit) {
    if (rows.any { it != index }) {
        TextButton(enabled = enabled, onClick = { edit(rows.firstOrNull { it > index } ?: rows.first()) }) {
            Text("$label · ${rows.size}개")
        }
    }
}
