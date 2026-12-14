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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import kotlinx.coroutines.*
import java.io.File

@Composable
internal fun KoreanPatchDialog(root: File, path: String, close: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { AiCredentials(ctx.applicationContext) }
    val projectFile = remember(root, path) { File(ctx.filesDir, "ko-" + KoreanProperties.digest(root.absolutePath + "/" + path)) }
    val backups = File(ctx.filesDir, "game-patch-backups")
    var project by remember { mutableStateOf(KoreanProperties.Project(path, emptyMap())) }
    var entries by remember { mutableStateOf(emptyList<KoreanProperties.Entry>()) }
    var source by remember { mutableStateOf("") }
    var index by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var consent by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<String?>(null) }
    var backup by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(true) }
    val entry = entries.getOrNull(index)
    fun edit(i: Int) {
        index = i
        val current = entries[i]
        draft = project.rows[current.key]?.takeIf { it.fingerprint == KoreanProperties.digest(current.source) }?.value.orEmpty()
        consent = false
        preview = null
    }
    fun act(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = e.localizedMessage ?: "작업에 실패했습니다." }
            finally { busy = false }
        }
    }
    suspend fun persist(next: KoreanProperties.Project) {
        withContext(Dispatchers.IO) { KoreanProperties.save(projectFile, next) }
        project = next
        preview = null
    }
    fun stopped() = check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE, SessionPhase.FAILED)) { "게임 세션을 종료하세요." }
    suspend fun refresh() {
        val text = withContext(Dispatchers.IO) { LocalGameAdvisor.decode(GamePatchStore.readTarget(GamePatchStore.source(root, path))) }
        source = text
        entries = KoreanProperties.parse(text)
        backup = withContext(Dispatchers.IO) { GamePatchStore.findMatchingBackup(root, path, backups) }
        edit(0)
    }
    LaunchedEffect(root, path) {
        try {
            project = withContext(Dispatchers.IO) {
                if (projectFile.exists()) projectFile.inputStream().use { KoreanProperties.decode(it, path) } else project
            }
            key = withContext(Dispatchers.IO) { runCatching { store.load() }.getOrDefault("") }
            refresh()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { message = e.localizedMessage ?: "프로젝트를 열 수 없습니다." }
        finally { busy = false }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) act {
            withContext(Dispatchers.IO) {
                val bytes = KoreanProperties.encode(project)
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
            val merged = project.rows.toMutableMap()
            for (e in entries) {
                val row = incoming.rows[e.key] ?: continue
                if (row.fingerprint != KoreanProperties.digest(e.source)) continue
                KoreanProperties.validate(e.source, row.value)
                require(merged[e.key]?.let { it.fingerprint == row.fingerprint && it != row } != true) { "저장된 번역과 충돌합니다: ${e.key}" }
                merged[e.key] = row
            }
            val changed = merged.count { (k,v) -> project.rows[k] != v }
            persist(project.copy(rows = merged))
            edit(index)
            message = "현재 원문과 일치하는 번역 ${changed}개를 가져왔습니다."
        }
    }
    OutlinedAlertDialog(onDismissRequest = close, title = { Text("한글 패치 제작") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(path)
            if (busy) LinearProgressIndicator()
            if (entry != null && backup == null) {
                val completed = remember(project, entries) { entries.count { project.rows[it.key]?.fingerprint == KoreanProperties.digest(it.source) } }
                Text("번역 완료 $completed / ${entries.size} · 현재 ${index + 1}번째")
                Text(entry.key)
                Text(entry.source)
                OutlinedTextField(draft, { draft = it.take(4096); preview = null }, enabled = !busy, label = { Text("한국어 번역") })
                val saved = project.rows[entry.key]?.takeIf { it.fingerprint == KoreanProperties.digest(entry.source) }?.value.orEmpty()
                val dirty = draft != saved
                TextButton(enabled = !busy && dirty, onClick = { act {
                    KoreanProperties.validate(entry.source, draft)
                    persist(project.copy(rows = project.rows + (entry.key to KoreanProperties.Translation(KoreanProperties.digest(entry.source), draft))))
                    message = "번역을 저장했습니다."
                } }) { Text("번역 저장") }
                if (dirty) TextButton(enabled = !busy, onClick = { edit(index) }) { Text("편집 취소") }
                TextButton(enabled = !busy && !dirty && index > 0, onClick = { edit(index - 1) }) { Text("이전 항목") }
                TextButton(enabled = !busy && !dirty && index < entries.lastIndex, onClick = { edit(index + 1) }) { Text("다음 항목") }
                Text("OpenAI · gpt-4o-mini · 현재 원문 한 항목 ${entry.source.length}자 전송 · API 별도 과금, 예상 금액 미확인")
                OutlinedTextField(key, { key = it.take(512); consent = false }, enabled = !busy, singleLine = true, visualTransformation = PasswordVisualTransformation(), label = { Text("OpenAI API 키") })
                Text("표시된 원문 한 항목 전송에 동의")
                Checkbox(consent, { consent = it }, enabled = !busy && key.isNotBlank())
                TextButton(enabled = !busy && consent && !dirty, onClick = { act {
                    consent = false
                    val translation = withContext(Dispatchers.IO) { requestAi(key.trim(), "gpt-4o-mini", "다음 게임 문구를 한국어로 번역하세요. 태그와 변수를 그대로 유지하고 번역문 한 줄만 출력하세요.", entry.source) }.trim()
                    KoreanProperties.validate(entry.source, translation)
                    draft = translation
                    preview = null
                    message = "번역문을 확인한 뒤 저장하세요."
                } }) { Text("이 항목 AI 번역") }
                TextButton(enabled = !busy && !dirty, onClick = { import.launch(arrayOf("*/*")) }) { Text("패치 가져오기") }
                TextButton(enabled = !busy && !dirty && completed > 0, onClick = { export.launch("translation.ddko") }) { Text("패치 내보내기") }
                TextButton(enabled = !busy && !dirty && completed > 0, onClick = { act {
                    preview = KoreanProperties.render(source, project)
                    message = "원문이 일치하는 번역 ${completed}개를 적용합니다. 예시: " +
                        entries.first { project.rows[it.key]?.fingerprint == KoreanProperties.digest(it.source) }.let { it.source + " → " + project.rows.getValue(it.key).value } +
                        "\n게임 내 한글 폰트 표시는 미검증입니다."
                } }) { Text("설치 미리보기") }
                preview?.takeIf { it != source }?.let { proposed ->
                    TextButton(enabled = !busy, onClick = { act {
                        withContext(Dispatchers.IO) { stopped(); GamePatchStore.apply(root, path, source.toByteArray(), proposed.toByteArray(), backups) }
                        refresh()
                        message = "패치를 적용했습니다. 게임에서 표시를 확인하세요."
                    } }) { Text("백업 후 설치") }
                }
            }
            backup?.let { saved ->
                TextButton(enabled = !busy, onClick = { act {
                    withContext(Dispatchers.IO) { stopped(); GamePatchStore.restore(root, saved, path) }
                    refresh()
                    message = "원본으로 복원했습니다."
                } }) { Text("패치 제거 · 원본 복원") }
            }
            Text(message)
        }
    }, confirmButton = { TextButton(onClick = close, enabled = !busy) { Text("닫기") } })
}
