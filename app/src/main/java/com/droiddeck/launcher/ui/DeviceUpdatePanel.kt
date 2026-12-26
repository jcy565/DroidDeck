package com.droiddeck.launcher.ui

import android.app.AlertDialog
import android.content.Context
import android.net.Uri
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.droiddeck.launcher.update.DeviceKey
import com.droiddeck.launcher.update.GitHubPreviewLogin
import com.droiddeck.launcher.session.AppEventLog
import com.droiddeck.launcher.update.PreviewSource
import com.droiddeck.launcher.update.PreviewPublicCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun passwordDialog(context: Context, accept: (CharArray) -> Unit): AlertDialog {
    val field = EditText(context).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        isSaveEnabled = false
        setSingleLine()
        hint = "기존 P12 암호"
    }
    return AlertDialog.Builder(context)
        .setTitle("개인 서명키 등록")
        .setMessage("기존 droiddeck-ai 인증서를 확인하고 Android Keystore에 등록합니다. 암호와 원본 파일은 앱에 저장하지 않습니다. Termux 원본은 계속 보관하세요.")
        .setView(field)
        .setNegativeButton("취소",null)
        .setPositiveButton("등록") { _, _ ->
            val password = CharArray(field.length())
            field.text.getChars(0,password.size,password,0)
            field.text.clear()
            accept(password)
        }.create().also {
            it.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            it.setOnDismissListener { field.text.clear() }
            it.show()
        }
}

@Composable
internal fun PreviewOverview(version: Int, registered: Boolean, enabled: Boolean, checking: Boolean,
                             refresh: () -> Unit, login: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, LocalPalette.current.line)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("설치된 버전 · $version", style = MaterialTheme.typography.titleMedium)
            if (registered) {
                Text("개인키 등록됨 · Android Keystore", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                PrimaryButton(text = if (checking) "Preview 확인 중" else "Preview 확인",
                    enabled = enabled && !checking, onClick = refresh)
                login()
            }
        }
    }
}

@Composable
internal fun DeviceUpdatePanel(u: UpdatesState, actions: UpdatesActions, running: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var manageKey by remember { mutableStateOf(false) }
    var registered by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var connectionStatusVersion by remember { mutableIntStateOf(0) }
    var candidate by remember { mutableStateOf<PreviewSource.Offer?>(null) }
    var dialog by remember { mutableStateOf<AlertDialog?>(null) }
    DisposableEffect(Unit) { onDispose { dialog?.dismiss() } }
    fun refresh() {
        if (busy) return
        busy = true
        checking = true
        message = "공개 Preview 업데이트 목록을 확인하고 있어요."
        scope.launch {
            try {
                candidate = withContext(Dispatchers.IO) { PreviewSource.latest(context) }
                message = if (candidate == null) "더 높은 버전의 Preview가 없습니다." else ""
            } catch (failure: PreviewPublicCatalog.Unavailable) {
                candidate = withContext(Dispatchers.IO) { PreviewSource.recentVerified(context) }
                message = "공개 업데이트 목록 확인 실패 [${failure.label}] · " +
                    if (candidate != null) "최근 검증한 Preview는 다운로드할 수 있어요." else "잠시 후 다시 확인하세요."
            } catch (_: PreviewPublicCatalog.NotPublished) {
                candidate = withContext(Dispatchers.IO) { PreviewSource.recentVerified(context) }
                message = "공개 업데이트 목록을 찾지 못했어요. 잠시 후 다시 확인하세요."
            } catch (_: PreviewSource.AuthorizationExpired) {
                candidate = withContext(Dispatchers.IO) { PreviewSource.recentVerified(context) }
                connectionStatusVersion++
                message = "GitHub 연결이 만료됐어요. 다시 연결하거나 Preview를 로그인 없이 확인하세요."
            } catch (limited: PreviewSource.RateLimited) {
                withContext(Dispatchers.IO) {
                    AppEventLog.record(context, AppEventLog.Work.UPDATE, AppEventLog.Step.LOOKUP, AppEventLog.Result.WAIT, AppEventLog.Hint.LIMIT)
                }
                val minutes = (limited.waitSeconds + 59L) / 60L
                candidate = withContext(Dispatchers.IO) { PreviewSource.recentVerified(context) }
                message = if (candidate != null) "GitHub 조회 한도에 도달했어요. 최근 검증한 Preview의 다운로드 또는 동일 ZIP 선택은 가능해요. 새 버전 확인은 약 ${minutes}분 뒤 다시 시도하세요."
                    else "GitHub 조회 한도에 도달했어요. 약 ${minutes}분 뒤 다시 확인하거나 GitHub를 연결하세요. 개인키는 다시 등록하지 않아도 돼요."
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                candidate = withContext(Dispatchers.IO) { PreviewSource.recentVerified(context) }
                withContext(Dispatchers.IO) {
                    AppEventLog.record(context, AppEventLog.Work.UPDATE, AppEventLog.Step.LOOKUP, AppEventLog.Result.FAILED, AppEventLog.hint(failure))
                }
                message = "Preview 확인 실패 · 설정의 앱 로그에서 확인할 수 있어요."
            } finally { checking = false; busy = false }
        }
    }
    LaunchedEffect(Unit) {
        registered = withContext(Dispatchers.IO) { runCatching { DeviceKey.present() }.getOrDefault(false) }
        if (registered) candidate = withContext(Dispatchers.IO) { PreviewSource.recentVerified(context) }
    }
    val keyPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) dialog = passwordDialog(context) { password ->
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { DeviceKey.register(context,uri,password) }
                    registered = true
                    message = "기기 등록 완료 · 다음 업데이트부터 화면 잠금 또는 지문으로 서명하세요."
                } catch (_: Exception) {
                    message = "등록 실패 · 기존 P12 파일, 인증서, 암호와 기기 화면 잠금을 확인하세요."
                } finally {
                    password.fill('\u0000')
                    busy = false
                }
            }
        }
    }
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy && !running && u.stage == null && registered) {
            busy = true
            checking = true
            message = "선택한 ZIP을 확인할 검증 정보를 찾고 있어요."
            scope.launch {
                try {
                    val offer = withContext(Dispatchers.IO) { PreviewSource.forLocalSelection(context) }
                    candidate = offer
                    if (offer == null) {
                        message = "설치된 버전보다 높은 검증된 Preview가 없어요."
                    } else {
                        message = ""
                        actions.onLocalPreview(offer.artifact, uri)
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    message = "ZIP을 선택했지만 신뢰할 수 있는 업데이트 목록을 확인하지 못했어요. 검증 없이 설치하지 않아요. 네트워크를 확인하고 다시 선택하세요."
                } finally {
                    checking = false
                    busy = false
                }
            }
        }
    }
    val enabled = !running && !busy && u.stage == null
    ReadablePanel {
    Column(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        PreviewOverview(com.droiddeck.launcher.BuildConfig.VERSION_CODE, registered, enabled, checking, ::refresh) {
            if (GitHubPreviewLogin.available) GitHubPreviewLoginPanel(enabled, connectionStatusVersion)
        }
        if (!registered) {
            Text("Termux 홈에서 DroidDeck-AI-release.p12를 한 번 선택하세요. 등록하면 이 앱에서 기기 인증 후 키를 사용할 수 있습니다. Preview 알림은 자동 확인 설정을 따릅니다.")
            Button(enabled=enabled,onClick={ keyPicker.launch(arrayOf("*/*")) }) { Text("기존 개인키 등록") }
        } else {
            candidate?.let { offer ->
                Text("Preview ${offer.code} · ${offer.size / 1048576} MiB · ${offer.sha.take(10)}")
                Text("검증된 Preview · GitHub 로그인은 선택 사항이에요. 다운로드가 끝나면 기기 인증과 서명을 시작하세요.")
                PreviewDownloadButton(enabled, offer.artifact, actions)
            }
            PreviewLocalImportButton(enabled, candidate?.run) { zipPicker.launch(arrayOf("*/*")) }
            if (candidate == null) Text("ZIP 선택 후 공개 검증 정보를 확인합니다. 검증 정보가 없으면 설치하지 않아요.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(enabled = enabled, onClick = { manageKey = !manageKey }) {
                Text(if (manageKey) "서명 설정 접기" else "서명 설정")
            }
            if (manageKey) TextButton(enabled=enabled,onClick={
                dialog = AlertDialog.Builder(context).setTitle("기기 등록을 해제할까요?")
                    .setMessage("앱의 키만 삭제합니다. 다시 등록하려면 Termux 원본과 암호가 필요합니다.")
                    .setNegativeButton("취소",null).setPositiveButton("등록 해제") { _, _ ->
                        busy = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { DeviceKey.forget() }
                                registered = false
                                manageKey = false
                                candidate = null
                                message = "기기 등록을 해제했습니다."
                            } catch (_: Exception) { message = "등록 해제 실패" }
                            finally { busy = false }
                        }
                    }.show()
            }) { Text("기기 등록 해제") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        u.stage?.let { Text(it + if (u.percent >= 0) " ${u.percent}%" else "") }
    }
}
}

@Composable
internal fun PreviewDownloadButton(enabled: Boolean, artifact: Long, actions: UpdatesActions) {
    Button(enabled = enabled, onClick = { actions.onLocalPreview(artifact, null) }) {
        Text("백그라운드 다운로드")
    }
}

@Composable
internal fun PreviewLocalImportButton(enabled: Boolean, run: Long?, choose: () -> Unit) {
    TextButton(enabled = enabled, onClick = choose) {
        Text(if (run == null) "직접 받은 ZIP 선택" else "직접 받은 ZIP 선택 · 빌드 $run")
    }
}
