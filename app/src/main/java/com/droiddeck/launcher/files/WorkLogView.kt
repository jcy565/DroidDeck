package com.droiddeck.launcher.files

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.delay

@Composable
internal fun WorkLogView(log: WorkLog, active: Boolean) {
    if (log.entries.isEmpty()) return
    val context = LocalContext.current
    var expanded by remember(log.id) { mutableStateOf(false) }
    var now by remember(log.id) { mutableStateOf(System.nanoTime()) }
    LaunchedEffect(log.id,active) {
        while (active) {
            now = System.nanoTime()
            delay(1000)
        }
    }
    Text(log.display(now,active,expanded), style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.testTag("work_log"))
    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("work_log_toggle")) {
        Text(if (expanded) "작업 기록 접기" else "작업 기록 보기")
    }
    if (expanded) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        TextButton(enabled = clipboard != null, onClick = {
            // Only the closed stage labels, measured counts and timestamps; no job ID or game paths.
            clipboard?.setPrimaryClip(ClipData.newPlainText("DroidDeck 작업 기록",
                log.display(System.nanoTime(),active,true)))
        }, modifier = Modifier.testTag("work_log_copy")) { Text("작업 기록 복사") }
    }
}
