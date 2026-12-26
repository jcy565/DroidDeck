package com.droiddeck.launcher.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.droiddeck.launcher.update.GitHubPreviewLogin
import com.droiddeck.launcher.update.GitHubPreviewLogin.SavedState
import com.droiddeck.launcher.update.GitHubPreviewLoginSession
import com.droiddeck.launcher.update.PreviewSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun GitHubPreviewLoginPanel(enabled: Boolean, statusVersion: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authorization = remember(context.applicationContext) { GitHubPreviewLoginSession.get(context) }
    val attempt by authorization.state.collectAsState()
    var manage by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(SavedState.MISSING) }
    var loading by remember { mutableStateOf(true) }
    var recheck by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }

    fun open(url: String): Boolean = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
    }.isSuccess

    LaunchedEffect(statusVersion, attempt.revision, recheck) {
        loading = true
        try {
            saved = withContext(Dispatchers.IO) { GitHubPreviewLogin.connectionStatus(context.applicationContext) }
        } catch (failure: CancellationException) { throw failure }
        catch (_: Exception) { saved = SavedState.UNAVAILABLE }
        finally { loading = false }
    }

    fun disconnect() {
        loading = true
        authorization.clearNotice()
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    GitHubPreviewLogin.disconnect(context.applicationContext)
                    PreviewSource.clearAuthorizationCache()
                }
                saved = SavedState.MISSING
                message = "이 기기에서 연결을 지웠어요. GitHub에서도 접근 권한을 취소할 수 있어요."
            } catch (failure: CancellationException) { throw failure }
            catch (_: Exception) { message = "기기의 연결을 완전히 지우지 못했어요." }
            finally { loading = false; recheck++ }
        }
    }

    if (saved == SavedState.CONNECTED && !attempt.busy) {
        Text("GitHub 연결됨 · 공개 정보 조회 전용", style = MaterialTheme.typography.bodySmall)
        if (manage) TextButton(enabled = enabled && !loading, onClick = ::disconnect) {
            Text("이 기기에서 GitHub 연결 해제")
        }
    } else if (!attempt.busy) {
        when (saved) {
            SavedState.UNAVAILABLE -> {
                Text("기기의 저장된 GitHub 연결을 확인하지 못했어요. 기존 연결을 지우지 않았어요.")
                TextButton(enabled = enabled && !loading, onClick = { recheck++ }) { Text("저장된 연결 다시 확인") }
            }
            SavedState.EXPIRED -> Text("GitHub 연결 유효 기간이 끝났어요. 새 연결을 승인하세요.")
            SavedState.REJECTED -> Text("GitHub에서 기존 연결을 거부했어요. 새 연결을 승인하세요.")
            SavedState.INVALID -> Text("기기 연결 정보 형식을 확인하지 못했어요. 기존 파일은 보존했어요.")
            SavedState.DISABLED -> Text("이 빌드는 GitHub 계정 연결을 지원하지 않아요.")
            else -> Unit
        }
        if (saved != SavedState.DISABLED && (saved != SavedState.UNAVAILABLE || manage)) {
            TextButton(enabled = enabled && !loading, onClick = {
                message = ""
                authorization.start()
            }) {
                Text(if (saved == SavedState.MISSING) "GitHub 연결 · 선택 사항" else "GitHub 다시 연결")
            }
        }
        if (manage && saved in setOf(SavedState.UNAVAILABLE, SavedState.EXPIRED, SavedState.INVALID, SavedState.REJECTED)) {
            TextButton(enabled = enabled && !loading, onClick = ::disconnect) {
                Text("이 기기에서 GitHub 연결 해제")
            }
        }
    }

    attempt.userCode?.let { code ->
        Text("방금 이 앱에서 받은 코드만 github.com에 입력하세요. 다른 사람이 보낸 코드는 입력하거나 승인하지 마세요.")
        Text(code, style = MaterialTheme.typography.titleMedium)
        TextButton(enabled = enabled && !attempt.saving, onClick = {
            if (!open(GitHubPreviewLogin.authorizeUrl)) message = "브라우저를 열지 못했어요."
        }) { Text("github.com에서 직접 승인") }
    }
    if (attempt.busy && !attempt.saving) TextButton(onClick = {
        authorization.cancel()
        message = ""
    }) { Text("GitHub 연결 취소") }
    if (attempt.busy && attempt.userCode == null && !attempt.saving) {
        Text("GitHub 연결 코드를 준비하고 있어요.")
    }
    if (!attempt.busy) TextButton(enabled = enabled, onClick = { manage = !manage }) {
        Text(if (manage) "GitHub 설정 접기" else "GitHub 설정", color = MaterialTheme.colorScheme.onSurface)
    }
    if (!attempt.busy && manage) TextButton(enabled = enabled, onClick = {
        if (!open(GitHubPreviewLogin.reviewAuthorization())) message = "GitHub 설정을 열지 못했어요."
    }) { Text("GitHub에서 연결 확인·권한 취소") }
    if (attempt.message.isNotBlank()) Text(attempt.message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
