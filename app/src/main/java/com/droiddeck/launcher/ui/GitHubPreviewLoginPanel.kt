package com.droiddeck.launcher.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.droiddeck.launcher.update.GitHubPreviewLogin
import com.droiddeck.launcher.update.PreviewSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun GitHubPreviewLoginPanel(enabled: Boolean, statusVersion: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var manage by remember { mutableStateOf(false) }
    var connected by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var code by remember { mutableStateOf<GitHubPreviewLogin.Code?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var message by remember { mutableStateOf("") }

    fun open(url: String): Boolean = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
    }.isSuccess

    LaunchedEffect(statusVersion) {
        connected = withContext(Dispatchers.IO) { GitHubPreviewLogin.token(context) != null }
        loading = false
    }
    if (connected) {
        Text("GitHub 연결됨 · 공개 정보 조회 전용", style = MaterialTheme.typography.bodySmall)
        if (manage) TextButton(enabled = enabled && !loading, onClick = {
            loading = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        GitHubPreviewLogin.disconnect(context)
                        PreviewSource.clearAuthorizationCache()
                    }
                    connected = false
                    message = "이 기기에서 연결을 지웠어요. GitHub에서도 접근 권한을 취소할 수 있어요."
                } catch (failure: CancellationException) { throw failure }
                catch (_: Exception) { message = "기기의 연결을 완전히 지우지 못했어요." }
                finally { loading = false }
            }
        }) { Text("이 기기에서 GitHub 연결 해제") }
    } else if (code == null) {
        TextButton(enabled = enabled && !loading, onClick = {
            loading = true
            message = ""
            scope.launch {
                try { code = withContext(Dispatchers.IO) { GitHubPreviewLogin.begin() } }
                catch (failure: CancellationException) { throw failure }
                catch (failure: GitHubPreviewLogin.Failure) { message = failure.notice }
                catch (_: Exception) { message = "GitHub 연결을 시작하지 못했어요. 연결 없이도 Preview를 확인할 수 있어요." }
                finally { loading = false }
            }
        }) { Text("GitHub 연결 · 선택 사항") }
    }
    code?.let { challenge ->
        Text("방금 이 앱에서 받은 코드만 github.com에 입력하세요. 다른 사람이 보낸 코드는 입력하거나 승인하지 마세요.")
        Text(challenge.user, style = MaterialTheme.typography.titleMedium)
        TextButton(enabled = enabled && job == null, onClick = {
            if (open(GitHubPreviewLogin.authorizeUrl)) {
                message = "GitHub에서 승인하면 연결돼요."
                job = scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            val credential = GitHubPreviewLogin.finish(challenge) { reason ->
                                withContext(Dispatchers.Main.immediate) {
                                    if (code === challenge) message = if (reason == null)
                                        "GitHub에서 승인하면 연결돼요."
                                    else "GitHub [POLL/${reason.name}] 같은 코드로 다시 확인하고 있어요. 승인 후 앱으로 돌아오세요."
                                }
                            }
                            ensureActive()
                            GitHubPreviewLogin.save(context, credential)
                            PreviewSource.clearAuthorizationCache()
                        }
                        connected = true
                        message = "GitHub에 연결했어요. Preview 확인을 누르세요."
                    } catch (failure: CancellationException) { throw failure }
                    catch (failure: GitHubPreviewLogin.Failure) { message = failure.notice }
                    catch (_: Exception) { message = "GitHub 연결 상태를 확인하지 못했어요. Preview 화면을 다시 여세요." }
                    finally { if (code === challenge) { job = null; code = null } }
                }
            } else message = "브라우저를 열지 못했어요."
        }) { Text("github.com에서 직접 승인") }
        TextButton(onClick = {
            job?.cancel()
            job = null
            code = null
            message = "GitHub 연결을 취소했어요."
        }) { Text("GitHub 연결 취소") }
    }
    if (code == null) TextButton(enabled = enabled, onClick = { manage = !manage }) {
        Text(if (manage) "GitHub 설정 접기" else "GitHub 설정", color = MaterialTheme.colorScheme.onSurface)
    }
    if (code == null && manage) TextButton(enabled = enabled, onClick = {
        if (!open(GitHubPreviewLogin.reviewAuthorization())) message = "GitHub 설정을 열지 못했어요."
    }) { Text("GitHub에서 연결 확인·권한 취소") }
    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
