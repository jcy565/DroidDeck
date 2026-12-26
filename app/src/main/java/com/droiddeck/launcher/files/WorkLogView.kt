package com.droiddeck.launcher.files

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.delay

@Composable
internal fun WorkLogView(log: WorkLog, active: Boolean) {
    if (log.entries.isEmpty()) return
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
}
