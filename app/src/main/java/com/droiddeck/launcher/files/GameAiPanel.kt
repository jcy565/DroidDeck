package com.droiddeck.launcher.files

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun GameAiPanel(title: String, root: File, sessionRunning: Boolean) {
    var scan by remember { mutableIntStateOf(1) }
    var report by remember { mutableStateOf<FolderUsage.Report?>(null) }
    var message by remember { mutableStateOf("") }
    var local by remember { mutableStateOf<String?>(null) }
    var cloud by remember { mutableStateOf<String?>(null) }
    var studio by remember { mutableStateOf<String?>(null) }
    var modStudio by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(root, scan) {
        if (scan == 0) return@LaunchedEffect
        report = null
        message = ""
        try {
            report = withContext(Dispatchers.IO) { FolderUsage.inspect(root) { ensureActive() } }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { message = "설치 폴더를 읽을 수 없습니다. 게임 설치 상태와 저장소 권한을 확인하세요." }
    }
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(if (sessionRunning) "DroidDeck 게임 세션 실행 중" else "DroidDeck 게임 세션 중지됨")
        AiModelPanel(sessionRunning)
        val data = report
        if (data == null && message.isEmpty() && scan != 0) {
            Text("설정과 로그를 찾는 중…")
            TextButton(onClick = { scan = 0 }) { Text("검색 취소") }
        } else {
            if (message.isNotEmpty()) Text(message)
            data?.let {
                Text("확인한 파일 ${it.files}개 · ${it.bytes / 1048576} MiB" + if (it.partial) " · 일부만 확인" else "")
                if (it.inputs.isEmpty()) Text("지원하는 로그, 설정 또는 strings.properties 언어 파일을 찾지 못했습니다.")
                it.inputs.forEach { path ->
                    Text(path)
                    if (path.endsWith(".properties", true)) {
                        TextButton(onClick = { studio = path }) { Text("한글 패치 제작") }
                    } else {
                        TextButton(onClick = { local = path }) {
                            Text(if (path.endsWith(".log", true)) "오류 진단" else "최적화 · 변경 복원")
                        }
                        TextButton(onClick = { cloud = path }) { Text("AI에 질문하기") }
                        if (ModStudio.supports(path)) TextButton(enabled = !sessionRunning, onClick = { modStudio = path }) { Text("AI 모드 제작") }
                    }
                }
            }
            TextButton(onClick = { scan++ }) { Text("다시 검색") }
        }
    }
    local?.let { GamePatchDialog(root, it) { local = null } }
    cloud?.let { AiFileAdvisorDialog(File(root, it), root) { cloud = null } }
    studio?.let { KoreanPatchDialog(root, it) { studio = null } }
    modStudio?.let { ModStudioDialog(root, it) { modStudio = null } }
}
