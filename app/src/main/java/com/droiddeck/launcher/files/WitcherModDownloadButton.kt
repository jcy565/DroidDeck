package com.droiddeck.launcher.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.droiddeck.launcher.ui.SecondaryButton

@Composable
internal fun WitcherModDownloadButton(enabled: Boolean) {
    val uriHandler = LocalUriHandler.current
    var open by rememberSaveable { mutableStateOf(false) }
    var launchError by remember { mutableStateOf(false) }

    SecondaryButton(text = "위쳐 3 모드 받기", enabled = enabled, onClick = {
        launchError = false
        open = true
    })
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Leveling Gear · 장비 레벨 보정") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("위쳐 3 차세대 4.04 이상 또는 리마스터 5.x용이에요. 클래식 1.32에는 설치하지 마세요.")
                Text("Nexus에 로그인하고 Files → Manual Download → Slow Download를 선택하세요.")
                Text("이 버튼은 제작자의 다운로드 화면만 열어요. 결제하거나 게임 파일을 변경하지 않아요.")
                if (launchError) Text("브라우저를 열지 못했어요. Nexus Mods에서 ‘Leveling Gear’를 검색하세요.")
            }
        },
        confirmButton = {
            Button(onClick = {
                try {
                    uriHandler.openUri(WitcherModDownload.OFFICIAL_FILES)
                    open = false
                } catch (_: Exception) {
                    launchError = true
                }
            }) { Text("공식 다운로드 열기") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("닫기") } },
    )
}
