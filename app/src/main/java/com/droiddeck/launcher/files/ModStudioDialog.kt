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
internal fun ModStudioDialog(root: File, path: String, close: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var request by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf<ModStudio.Draft?>(null) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun act(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = e.localizedMessage ?: "모드 제작 실패" }
            finally { busy = false }
        }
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
            Text("초기 지원: 싱글플레이 게임 INI/CFG의 기존 숫자·참/거짓 값 변경. 실행 코드나 게임 바이너리는 변경하지 않습니다.")
            OutlinedTextField(request, { request = it.take(1000); draft = null }, enabled = !busy,
                label = { Text("만들고 싶은 모드") })
            TextButton(enabled = !busy && request.isNotBlank(), onClick = { act {
                draft = null
                val command = request
                draft = withContext(Dispatchers.IO) { ModStudio.generate(ctx.applicationContext, root, path, command) }
                message = "제안만 생성했습니다. 값의 실제 효과와 게임 호환성은 직접 확인하세요."
            } }) { Text("AI 모드 초안 제작") }
            draft?.let { d ->
                d.preview.changes.forEach { Text(it.key + ": " + it.before + " → " + it.after) }
                TextButton(enabled = !busy, onClick = { export.launch("droiddeck-mod.zip") }) { Text("모드 ZIP 내보내기") }
                TextButton(enabled = !busy, onClick = { act {
                    withContext(Dispatchers.IO) { ModStudio.install(ctx.applicationContext, root, d) }
                    draft = null
                    message = "백업 후 적용했습니다. 기존 설정 변경·복원 메뉴에서 원본을 복원할 수 있습니다."
                } }) { Text("확인 · 백업 후 적용") }
            }
            if (busy) LinearProgressIndicator()
            Text(message)
        }
    }, confirmButton = { TextButton(onClick = close, enabled = !busy) { Text("닫기") } })
}
