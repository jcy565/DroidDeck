package com.droiddeck.launcher.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droiddeck.launcher.R
import com.droiddeck.launcher.session.AiTabCrash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun AppErrorLogRow(refresh: Int) {
    val context = LocalContext.current
    var summary by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(context, refresh) {
        summary = withContext(Dispatchers.IO) { AiTabCrash.read(context) }
    }
    ActionRow(
        stringResource(R.string.setup_app_error_log),
        stringResource(if (summary == null) R.string.setup_app_error_empty else R.string.setup_app_error_hint),
        stringResource(R.string.setup_app_error_open),
        onClick = { open = true }, sideBySide = true,
    )
    if (open) {
        val report = summary
        val title = stringResource(R.string.setup_app_error_log)
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    Text(report ?: stringResource(R.string.setup_app_error_empty))
                }
            },
            confirmButton = {
                if (report != null) TextButton(onClick = {
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText(title, report))
                    open = false
                }) { Text(stringResource(R.string.setup_app_error_copy)) }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) { Text(stringResource(R.string.common_close)) }
            },
        )
    }
}
