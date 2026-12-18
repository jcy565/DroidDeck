package com.droiddeck.launcher.files

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import kotlinx.coroutines.*
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
internal fun GameRecoveryDialog(root: File, paths: List<String>, running: Boolean, expected: String? = null, restored: (String) -> Unit = {}, close: () -> Unit) {
    val directory = File(LocalContext.current.filesDir, "game-patch-backups")
    var records by remember { mutableStateOf<Map<String, GamePatchStore.History>?>(null) }
    var selected by remember { mutableStateOf<Pair<String, File>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf("") }
    var writing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(root, paths, refresh) {
        records = withContext(Dispatchers.IO) {
            paths.associateWith { path ->
                ensureActive()
                try {
                    val entry = GamePatchStore.history(root, path, directory)
                    if (expected!=null && entry.restorable?.name!=expected)
                        GamePatchStore.History(null,"지정한 작업의 적용본과 일치하지 않습니다. 더 최근 변경을 먼저 확인하세요.")
                    else entry
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    GamePatchStore.History(null, "파일을 읽지 못했습니다. 설치 상태를 확인하세요.")
                }
            }.filterValues { it.status.isNotBlank() }
        }
    }
    OutlinedAlertDialog(onDismissRequest = { if (!writing) close() }, title = { Text("변경 기록 · 복원") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (notice.isNotBlank()) Text(notice)
                if (records == null || writing) LinearProgressIndicator()
                if (records?.isEmpty() == true) Text("검색한 파일에 해당하는 백업이 없습니다.")
                if (running) Text("게임을 종료한 뒤 복원할 수 있습니다.")
                val choice = selected
                if (choice != null) {
                    Text(choice.first)
                    Text("현재 파일을 선택한 백업 시점의 내용으로 되돌릴까요?")
                } else records?.forEach { (path, history) ->
                    Text(path, style = MaterialTheme.typography.titleSmall)
                    Text(history.status)
                    history.restorable?.let { backup ->
                        val date = DateFormat.getDateTimeInstance().format(Date(backup.lastModified()))
                        TextButton(enabled = !running && !writing, onClick = { selected = path to backup }) {
                            Text("$date 백업 선택")
                        }
                    }
                }
            }
        },
        confirmButton = {
            selected?.let { (path, backup) ->
                TextButton(enabled = !running && !writing, onClick = {
                    writing = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                StudioTool.locked { GamePatchStore.restore(root, backup, path) }
                            }
                            notice = "$path 복원 완료"
                            restored(path)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            notice = "복원 실패 · 게임 실행 상태와 파일 변경 여부를 확인하세요."
                        } finally {
                            writing = false
                            selected = null
                            records = null
                            refresh++
                        }
                    }
                }) { Text("복원하기") }
            }
        },
        dismissButton = {
            TextButton(enabled = !writing, onClick = { if (selected == null) close() else selected = null }) {
                Text(if (selected == null) "닫기" else "취소")
            }
        })
}
