package com.droiddeck.launcher.files

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The settings entry point is visible independently of the offline model. Sign-in and the
 * explicit connection test are separate; no game text is sent or automatic request started. */
@Composable
internal fun ChatGptConnectionPanel(
    sessionRunning: Boolean,
    signIn: suspend (ChatGptPlanAi, ChatGptPlanAi.LoginAttempt) -> ChatGptPlanAi.Account =
        { connection, attempt -> connection.signIn(attempt) }
) {
    val ctx = LocalContext.current.applicationContext
    val connection = remember(ctx) { ChatGptPlanAi(ctx) }
    val scope = rememberCoroutineScope()
    var account by remember { mutableStateOf<ChatGptPlanAi.Account?>(null) }
    var pendingLogin by remember { mutableStateOf<ChatGptPlanAi.LoginAttempt?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var creditOffConfirmed by remember { mutableStateOf(false) }

    suspend fun refresh() {
        account = withContext(Dispatchers.IO) { connection.account() }
    }
    fun act(block: suspend () -> Unit) {
        if (busy || sessionRunning) return
        busy = true
        status = ""
        scope.launch {
            try {
                block()
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (failure: ChatGptPlanAi.LoginFailure) {
                status = failure.label
                // An issued registration can have been securely saved before
                // the token exchange failed. Refresh without masking the failure.
                try { refresh() } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { }
            } catch (_: Exception) {
                status = "ChatGPT 작업 실패 · 네트워크·계정 권한을 확인하세요."
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(connection) {
        try {
            refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            status = "저장된 연결 상태를 읽지 못했습니다."
        }
    }
    val active = account
    val enabled = !busy && !sessionRunning
    Column {
        Text("ChatGPT 연결", style = MaterialTheme.typography.titleMedium)
        Text(when {
            active == null -> "연결 상태 확인 전"
            active.paused -> "구독 사용 중지 · 사용량 확인 필요"
            active.connected -> "로그인 및 ChatGPT 구독 사용 권한 확인"
            active.signedIn -> "로그인 완료 · 구독 사용 권한 없음"
            active.registrationRetained -> active.signInLabel
            else -> "ChatGPT 미연결"
        })
        Text("로그인 성공과 실제 응답 성공은 별개입니다. 내장 AI와 별도의 연결입니다.")
        if (active?.connected != true) {
            Button(enabled = enabled, modifier = Modifier.testTag("gpt_settings_connect"), onClick = {
                creditOffConfirmed = false
                act {
                    val login = ChatGptPlanAi.LoginAttempt(currentCoroutineContext())
                    pendingLogin = login
                    status = "브라우저에서 로그인한 뒤 앱으로 돌아오세요."
                    try {
                        status = signIn(connection, login).signInLabel
                    } catch (cancel: CancellationException) {
                        currentCoroutineContext().ensureActive()
                        status = if (login.cancelled) "연결을 취소했어요. 다시 연결하려면 브라우저에서 새로 승인하세요."
                            else "연결이 중단됐어요. 게임이 종료된 상태에서 다시 연결하세요."
                    } finally {
                        pendingLogin = null
                    }
                }
            }) { Text("ChatGPT 연결하기") }
        }
        pendingLogin?.let { login ->
            TextButton(modifier = Modifier.testTag("gpt_settings_cancel"), onClick = {
                pendingLogin = null
                status = if (login.cancel()) "연결 취소 중 · 브라우저의 인증 창을 닫아도 돼요."
                    else "인증 코드 전송을 시작해 취소할 수 없어요. 연결 결과를 기다려 주세요."
            }) { Text("전송 전 연결 취소") }
        }
        TextButton(enabled = !busy, modifier = Modifier.testTag("gpt_settings_usage"), onClick = {
            runCatching {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ChatGptPlanAi.USAGE_URL))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { status = "사용량 설정을 열지 못했습니다." }
        }) { Text("ChatGPT 사용량 설정 · 크레딧 사용 제한") }
        if (active?.connected == true && !active.paused) {
            Text("시험은 짧은 인사 요청 한 건만 전송하며 게임 파일이나 대화 기록을 보내지 않습니다.")
            Text("구독 한도를 사용합니다. 추가 결제를 원하지 않으면 ChatGPT 사용량에서 이 앱의 크레딧 사용을 끄세요.")
            Checkbox(creditOffConfirmed, { creditOffConfirmed = it }, enabled = enabled,
                modifier = Modifier.testTag("gpt_settings_credit_off"))
            Text("추가 크레딧 사용을 껐으며 시험 요청에 동의합니다.")
            Button(enabled = enabled && creditOffConfirmed, modifier = Modifier.testTag("gpt_settings_test"), onClick = {
                creditOffConfirmed = false
                act {
                    status = "ChatGPT 응답 확인 중"
                    val result = withContext(Dispatchers.IO) { connection.testConnection() }
                    status = result.label
                }
            }) { Text("실제 응답 연결 시험") }
        } else if (active?.paused == true) {
            TextButton(enabled = enabled, onClick = {
                creditOffConfirmed = false
                act {
                    withContext(Dispatchers.IO) { connection.resumePlan() }
                    status = "요청을 다시 허용했습니다. 실제 응답은 아직 확인하지 않았습니다."
                }
            }) { Text("한도 확인 후 수동 재활성화") }
        }
        if (active?.signedIn == true) {
            TextButton(enabled = enabled, modifier = Modifier.testTag("gpt_settings_disconnect"), onClick = {
                creditOffConfirmed = false
                act {
                    val revoked = withContext(Dispatchers.IO) { connection.signOut() }
                    status = if (revoked) "ChatGPT 연결 해제 완료"
                    else "기기에서 로그아웃했습니다. ChatGPT 설정에서 원격 연결 해제를 확인하세요."
                }
            }) { Text("ChatGPT 연결 해제") }
        }
        TextButton(enabled = enabled, onClick = { act { refresh() } }) { Text("연결 상태 다시 확인") }
        if (busy) LinearProgressIndicator()
        if (status.isNotBlank()) Text(status, modifier = Modifier.testTag("gpt_settings_status"))
    }
}
