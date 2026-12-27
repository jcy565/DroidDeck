package com.droiddeck.launcher.files

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.*

@Composable
internal fun HanpaToolCard(root: File, title: String, guide: UnityToolGuide?, epic: UnitySetup.Epic? = null, loaderScope: String? = null) {
    // A reopened panel may not have a local scan. Never start a second scan
    // to recover an existing service job, or show another registered profile.
    val states by UnityJobs.states.collectAsState()
    val previous = states.keys.lastOrNull { it.root == root && it.epic == epic && it.scope == loaderScope }
    val target = when {
        previous != null && (states[previous]?.id != null || states[previous]?.result?.review == true) -> previous
        guide != null -> UnityTarget(root,guide,epic,loaderScope)
        previous != null -> previous
        else -> {
            val context = LocalContext.current.applicationContext
            val identity = UnityTarget(root,UnityToolGuide(UnityToolGuide.Runtime.UNKNOWN,false),epic,loaderScope)
            key(identity) {
                val interrupted by produceState(false,identity) {
                    value = withContext(Dispatchers.IO) { UnityJobs.interrupted(context,identity) }
                }
                if (interrupted) Text("번역 도구 작업이 중단됐어요. 자동으로 다시 실행하지 않아요. 한패 만들기에서 설치 상태와 복구 기록을 확인하세요.")
            }
            return
        }
    }
    key(target) { UnityActions(target,title) }
}

@Composable
private fun UnityActions(target: UnityTarget, title: String) {
    val (root,guide,_,loaderScope) = target
    val browser = LocalUriHandler.current
    val ctx = LocalContext.current.applicationContext
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    val release = guide.runtime.release
    val states by UnityJobs.states.collectAsState()
    val state = states[target]
    val result = state?.result
    val busy = state?.id != null
    var notice by remember { mutableStateOf("") }
    var installation by remember { mutableStateOf<UnitySetup.InstallRecordInspection?>(null) }
    var refreshInstallation by remember { mutableIntStateOf(0) }
    val installed = installation?.state in setOf(UnitySetup.InstallRecordState.PRESENT,UnitySetup.InstallRecordState.RECOVERING)
    val recovering = installation?.state == UnitySetup.InstallRecordState.RECOVERING
    val absent = installation?.state == UnitySetup.InstallRecordState.ABSENT
    var loaderOwned by remember { mutableStateOf(false) }
    var google by remember { mutableStateOf(false) }
    var source by remember { mutableStateOf(UnitySetup.Source.en) }
    var online by remember { mutableStateOf(UnitySetup.OnlineStatus.UNKNOWN) }
    LaunchedEffect(state?.log?.id,busy,result,refreshInstallation) {
        if (busy) return@LaunchedEffect
        installation = null
        val (record,status,owned) = withContext(Dispatchers.IO) {
            val record = UnitySetup.inspectInstallRecord(root,ctx.filesDir)
            val present = record.state == UnitySetup.InstallRecordState.PRESENT
            val status = if (present) UnitySetup.onlineStatus(root,ctx.filesDir) else UnitySetup.OnlineStatus.UNKNOWN
            val owned = record.state in setOf(UnitySetup.InstallRecordState.PRESENT,UnitySetup.InstallRecordState.RECOVERING) &&
                loaderScope != null && runCatching { UnityLoaderProfile.owned(ctx,root,loaderScope) }.getOrDefault(false)
            Triple(record,status,owned)
        }
        installation = record
        online = status
        loaderOwned = owned
        if (state == null && UnityJobs.interrupted(ctx,target))
            notice = "이전 작업이 중단됐어요. 자동으로 다시 실행하지 않아요. 설치 상태를 확인하고 복구 또는 제거를 검토하세요."
    }
    fun open(link: HanpaTools.Link) {
        if (runCatching { browser.openUri(link.url) }.isFailure) notice = "브라우저를 열 수 없어요. ${link.url}"
    }
    fun start(request: UnityRequest) {
        notice = UnityJobs.start(ctx,target,request,
            lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)).orEmpty()
    }
    fun dismiss() {
        result?.let { UnityJobs.dismiss(target,it) }
        notice = ""
    }
    Card {
        Column(Modifier.padding(12.dp)) {
            Text("선택 사항 · Unity 외부 번역 도구", style = MaterialTheme.typography.titleMedium)
            Text("XUnity.AutoTranslator · 게임 실행 중 텍스트 번역용 플러그인입니다. Android·Proton에서의 작동은 확인되지 않았어요.")
            if (guide.demoLayout) Text("Demo 폴더 기준이에요. 정식판의 실행 방식은 확인되지 않았어요.")
            if (installation == null) Text("번역 도구 설치 기록 확인 중")
            else if (installation?.state == UnitySetup.InstallRecordState.UNREADABLE) {
                Text("설치 기록을 확인할 수 없어 설치와 실행 설정 변경을 보류했어요.")
                Text(installation?.error.orEmpty())
                TextButton(enabled = !busy, onClick = { installation = null; refreshInstallation++ }) {
                    Text("설치 상태 다시 확인")
                }
            } else if (recovering) {
                Text("중단된 설치 기록이 있어요. 남은 파일의 복구부터 검토하세요.")
            } else if (installed) {
                Text("DroidDeck에서 추가한 파일을 확인한 뒤 제거할 수 있어요.")
                TextButton(enabled = !busy, onClick = {
                    start(UnityRequest(UnityAction.LAUNCH))
                }) { Text("번역 도구 실행 기록 확인") }
                result?.launch?.let { Text(it.label) }
                Text(online.label)
                if(online in setOf(UnitySetup.OnlineStatus.ON,UnitySetup.OnlineStatus.OFF)) {
                    val turnOn=online==UnitySetup.OnlineStatus.OFF
                    TextButton(enabled=!busy,onClick={
                        start(UnityRequest(UnityAction.ONLINE,google = turnOn))
                    }) { Text(if(turnOn) "Google 온라인 번역 켜기" else "Google 온라인 번역 끄기") }
                } else if(online==UnitySetup.OnlineStatus.PENDING) {
                    TextButton(enabled=!busy,onClick={
                        start(UnityRequest(UnityAction.RECOVERY))
                    }) { Text("중단된 온라인 번역 설정 복구 검토") }
                } else {
                    TextButton(enabled=!busy,onClick={
                        start(UnityRequest(UnityAction.CHECK))
                    }) { Text("온라인 번역 설정 다시 확인") }
                }
                if (loaderScope != null) {
                    Text(if (loaderOwned) "이 게임의 Proton 로더 설정을 DroidDeck이 추가했어요. 기존 설정을 복원할 수 있어요."
                        else "Proton에서 BepInEx가 시작되려면 이 게임의 winhttp DLL 설정이 필요할 수 있어요. 기존 DLL 설정은 보존하고 호환되는 경우에만 실행 중 로더를 추가해요.")
                    TextButton(enabled = !busy, onClick = {
                        start(UnityRequest(UnityAction.PROFILE,restoring = loaderOwned))
                    }) { Text(if (loaderOwned) "이 게임의 Proton 로더 설정 복원" else "이 게임의 Proton 로더 활성화") }
                }
            }
            else if (release == null) Text("Mono와 IL2CPP를 구분할 수 없어요. 자동 선택·설치 없이 공식 안내를 확인하세요.")
            else {
                Text(if (release == UnityRelease.MONO) "Mono · Windows BepInEx 5 필요 · 함께 설치는 64비트만 지원" else
                    "IL2CPP · BepInEx 6 IL2CPP 필요 · ZIP 저장 및 수동 안내만 지원")
                Text(release.filename)
                if (release == UnityRelease.IL2CPP) Text("자동 설치는 이 게임에서 지원하지 않아요. [DD-XUNITY-IL2CPP]")
                else Text("‘Unity 번역 도구 받기’는 ZIP만 저장해요. 게임에 넣으려면 아래 ‘이 게임에 번역 도구 설치’를 선택하세요.")
                if (Build.VERSION.SDK_INT >= 29) TextButton(enabled = !busy, onClick = {
                    start(UnityRequest(UnityAction.SAVE))
                }) { Text("Unity 번역 도구 받기") }
            }
            if (installed || (absent && release == UnityRelease.MONO && !guide.demoLayout)) {
                if (!installed) {
                    Text("지원되는 Windows x64 Mono 게임은 승인 후 공식 ZIP을 받아 설치해요. 로더가 없으면 BepInEx 5.4.23.6도 함께 준비해요.")
                    Text("설치 검토 후 승인하면 공식 ZIP을 받아 한국어로 설정해요. 기존 파일은 덮어쓰지 않아요.")
                    Text("기본값은 외부 전송 없음 · 자동으로 번역문을 만들지 않으므로 한국어 자료가 따로 필요해요.")
                    Text("오프라인 싱글플레이 게임이고 파일 변경 권한이 있는 경우에만 설치를 선택하세요. Proton에서 플러그인이 로드되는지는 실제 실행 후 확인해야 해요.")
                    Text("선택 · GoogleTranslateV2 사용 시 게임 실행 중 대사와 화면 문구가 Google로 전송돼요. 서비스가 불안정할 수 있어요.")
                    Switch(checked = google, onCheckedChange = { google = it }, enabled = !busy)
                    TextButton(enabled = !busy, onClick = {
                        source = if (source == UnitySetup.Source.en) UnitySetup.Source.ja else UnitySetup.Source.en
                    }) { Text("원문 언어 변경 · ${source.title} → 한국어") }
                }
                TextButton(enabled = !busy, onClick = {
                    start(UnityRequest(UnityAction.REVIEW,source = source,google = google))
                }) { Text(when {
                    recovering -> "중단된 설치 복구 검토"
                    installed -> "설치 파일 제거 검토"
                    google -> "온라인 번역 설치 및 전송 검토"
                    else -> "이 게임에 번역 도구 설치"
                }) }
            }
            if (busy) {
                Text("다른 앱을 사용해도 계속 진행해요. 이 게임의 번역 도구에서 결과를 확인하세요.")
                if (!GraphicsAnalysisService.notificationsVisible(ctx)) Text("알림이 꺼져 있어요. 이 화면에서 취소할 수 있어요.")
                TextButton(enabled = state?.stopping == false && state.message != UnityJobs.COMMIT,
                    onClick = { UnityJobs.cancel(state?.id) }) { Text("번역 도구 작업 취소") }
            }
            state?.log?.let { WorkLogView(it,busy) }
            val message = notice.ifBlank { state?.message.orEmpty() }
            if (message.isNotEmpty()) Text(message)
            TextButton(onClick = { open(HanpaTools.Link.RELEASES) }) { Text("공식 GitHub 릴리스") }
            TextButton(onClick = { open(HanpaTools.Link.GUIDE) }) { Text("공식 설치 안내") }
            TextButton(onClick = { open(HanpaTools.Link.LOADER) }) { Text("BepInEx 공식 안내") }
        }
    }
    result?.recovery?.let { reviewed ->
        var transfer by remember(result) { mutableStateOf(false) }
        var offlineConfirmed by remember(result) { mutableStateOf(false) }
        AlertDialog(onDismissRequest={ dismiss() },
            title={ Text("중단된 설정 복구 검토") },
            text={ Column {
                if (notice.isNotBlank()) Text(notice)
                Text(if(reviewed.restoreEnabled) "이전 설정으로 돌아가면 게임 실행 중 문구가 Google로 다시 전송돼요."
                    else "이전 설정으로 돌아가면 온라인 번역이 꺼져요.")
                if(reviewed.restoreEnabled) {
                    Text("게임 문구를 Google로 전송하는 데 동의합니다.")
                    Checkbox(transfer,{ transfer=it })
                    Text("보호 기능이나 온라인 플레이가 없는 오프라인 싱글플레이 게임이에요.")
                    Checkbox(offlineConfirmed,{ offlineConfirmed=it })
                }
                if(reviewed.removePlugin) Text("중단된 변경에서 추가한 공식 Google 플러그인만 제거해요.")
                Text("번역 캐시와 다른 설정은 보존해요. 검토 후 파일이 바뀌면 중단해요.")
            } },
            dismissButton={ TextButton(onClick={ dismiss() }) { Text("취소") } },
            confirmButton={ Button(enabled=!busy && (!reviewed.restoreEnabled || (offlineConfirmed && transfer)),onClick={
                start(UnityRequest(UnityAction.RESTORE,result,offline = offlineConfirmed,transfer = transfer))
            }) { Text(if(reviewed.restoreEnabled) "전송 동의 후 복구" else "이전 설정 복구") } })
    }
    result?.online?.let { reviewed ->
        var consent by remember(result) { mutableStateOf(false) }
        var offline by remember(result) { mutableStateOf(false) }
        AlertDialog(onDismissRequest={ if(!busy) dismiss() },
            title={ Text(if(reviewed.enable) "Google 온라인 번역 켜기" else "Google 온라인 번역 끄기") },
            text={
                Column {
                    if (notice.isNotBlank()) Text(notice)
                    Text(if(reviewed.enable) "게임 실행 중 새 대사와 화면 문구가 Google로 전송돼요. 번역 서비스가 불안정할 수 있어요. 기존 번역 파일과 Proton 로더는 보존해요."
                        else "온라인 번역 요청을 끄고 이미 번역한 문구와 설치 파일은 그대로 보존해요.")
                    if(reviewed.needsPlugin) Text("승인하면 GitHub에서 공식 ZIP을 받아 Google 플러그인만 추가해요.")
                    if(reviewed.enable) {
                        Text("게임 문구를 Google로 전송하는 데 동의합니다.")
                        Checkbox(consent,{ consent=it },enabled=!busy)
                        Text("보호 기능이나 온라인 플레이가 없는 오프라인 싱글플레이 게임이며 파일 변경 권한이 있어요.")
                        Checkbox(offline,{ offline=it },enabled=!busy)
                    }
                }
            },
            dismissButton={ TextButton(enabled=!busy,onClick={ dismiss() }) { Text("취소") } },
            confirmButton={
                Button(enabled=!busy && (!reviewed.enable || consent&&offline),onClick={
                    start(UnityRequest(UnityAction.CHANGE,result,offline = offline,transfer = consent))
                }) { Text(if(reviewed.enable) "전송 동의 후 켜기" else "끄기") }
            })
    }
    result?.plan?.let { reviewed ->
        var transfer by remember(result) { mutableStateOf(false) }
        var confirmed by remember(result) { mutableStateOf(false) }
        var enableLoader by remember(result, loaderScope) { mutableStateOf(loaderScope != null && reviewed.clean && !reviewed.removing) }
        AlertDialog(
            onDismissRequest = { if (!busy) dismiss() },
            title = { Text(if (reviewed.removing) "설치 파일 제거" else "XUnity 한국어 설정") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (notice.isNotBlank()) Text(notice)
                    Text(title)
                    Text(reviewed.game.path)
                    if (reviewed.executable.isNotBlank()) Text("선택된 게임 실행 파일: ${reviewed.executable}")
                    if (reviewed.storeServicePresent) Text("상점 서비스 SDK가 확인됐어요. 실제 온라인 플레이나 보호 기능이 없는 게임에서만 설치하세요.")
                    Text(if (reviewed.clean) "BepInEx 5.4.23.6 x64 + XUnity 5.6.4" else "기존 BepInEx 유지 · XUnity 5.6.4")
                    if (reviewed.recovering) Text("중단된 작업에서 남은 파일만 확인 후 제거해요.")
                    if (!reviewed.removing) {
                        Text("승인하면 GitHub에서 필요한 공식 ZIP을 받아 검증해요. 게임은 실행하지 않아요.")
                        if (reviewed.clean && loaderScope != null) {
                            Text("이 게임의 Proton 로더 활성화 · 기존 DLL 목록을 보존하고 호환되는 경우에만 실행 시 winhttp.dll=n,b를 추가합니다.")
                            Checkbox(enableLoader, { enableLoader = it }, enabled = !busy)
                        } else if (reviewed.clean) Text("게임별 실행 프로필을 확인할 수 없어 Proton 실행 설정은 변경하지 않아요.")
                    }
                    Text(if (reviewed.removing) "설치 당시와 일치하는 아래 파일만 제거해요." else
                        "새 파일만 추가합니다. 기존 파일이 있으면 중단해요. 다음 실행부터 외부 플러그인이 로드될 수 있어요.")
                    Text("${reviewed.source.title} → 한국어")
                    if (reviewed.google) {
                        Text("GoogleTranslateV2 · 게임 실행 중 대사와 화면 문구의 Google 전송을 허용합니다.")
                        if (!reviewed.removing) Checkbox(transfer, { transfer = it }, enabled = !busy)
                    } else Text("외부 전송 꺼짐 · 한국어 번역 자료가 따로 필요해요.")
                    if (reviewed.removing && result.loaderOwned) Text("DroidDeck이 추가한 이 게임의 Proton 로더 설정도 복원해요.")
                    Text("실행 후 변경된 파일은 자동 제거할 수 없어요.")
                    reviewed.files.forEach { Text(it) }
                    if (!reviewed.removing) {
                        Text("보호 기능이나 온라인 플레이가 없는 오프라인 싱글플레이 게임이며 파일 변경 권한이 있어요.")
                        Checkbox(confirmed, { confirmed = it }, enabled = !busy)
                    }
                }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { dismiss() }) { Text("취소") } },
            confirmButton = {
                Button(enabled = !busy && (reviewed.removing || (confirmed && (!reviewed.google || transfer))), onClick = {
                    start(UnityRequest(UnityAction.INSTALL,result,offline = confirmed,
                        transfer = transfer,loader = enableLoader))
                }) { Text(if (reviewed.removing) "제거 승인" else "설치 승인") }
            },
        )
    }
}
