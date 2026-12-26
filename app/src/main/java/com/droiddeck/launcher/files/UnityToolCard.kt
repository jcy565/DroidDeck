package com.droiddeck.launcher.files

import android.os.Build
import com.droiddeck.launcher.session.AppEventLog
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
internal fun HanpaToolCard(root: File, title: String, guide: UnityToolGuide, epic: UnitySetup.Epic? = null, loaderScope: String? = null) {
    val browser = LocalUriHandler.current
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val release = guide.runtime.release
    var message by remember(root, guide) { mutableStateOf("") }
    var launchStatus by remember(root, guide) { mutableStateOf<UnityLaunchStatus.Result?>(null) }
    var busy by remember(root, guide) { mutableStateOf(false) }
    var zip by remember(root, guide) { mutableStateOf<ByteArray?>(null) }
    var plan by remember(root, guide) { mutableStateOf<UnitySetup.Plan?>(null) }
    var installed by remember(root, guide) { mutableStateOf(false) }
    var loaderOwned by remember(root, guide, loaderScope) { mutableStateOf(false) }
    var google by remember(root, guide) { mutableStateOf(false) }
    var source by remember(root, guide) { mutableStateOf(UnitySetup.Source.en) }
    var online by remember(root,guide) { mutableStateOf(UnitySetup.OnlineStatus.UNKNOWN) }
    var recovery by remember(root,guide) { mutableStateOf<UnitySetup.RecoveryReview?>(null) }
    var onlineReview by remember(root,guide) { mutableStateOf<UnitySetup.OnlineReview?>(null) }
    LaunchedEffect(root,installed) {
        if(installed) online=withContext(Dispatchers.IO) { UnitySetup.onlineStatus(root,ctx.filesDir) }
    }
    fun open(link: HanpaTools.Link) {
        if (runCatching { browser.openUri(link.url) }.isFailure) message = "브라우저를 열 수 없어요. ${link.url}"
    }
    fun action(error: String, onlineStep: AppEventLog.Step? = null, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            fun record(result: AppEventLog.Result, failure: Throwable? = null) {
                onlineStep?.let { UnityOnlineEvents.record(ctx, it, result, failure) }
            }
            try { block(); record(AppEventLog.Result.DONE) }
            catch (cancel: CancellationException) { record(AppEventLog.Result.STOPPED); throw cancel }
            catch (blocked: UnityLoaderProfile.Blocked) {
                android.util.Log.w("UnityLoaderProfile", blocked.message.orEmpty())
                message = blocked.userText
                record(AppEventLog.Result.FAILED, blocked)
            }
            catch (blocked: UnitySetup.Blocked) {
                android.util.Log.w("UnitySetup", "DD-XUNITY-${blocked.reason.name}")
                message = blocked.userText
                record(AppEventLog.Result.FAILED, blocked)
            }
            catch (failure: OnlineFailure) { message = failure.message.orEmpty(); record(AppEventLog.Result.FAILED, failure) }
            catch (failure: UnityRelease.Failure) { message = failure.message.orEmpty(); record(AppEventLog.Result.FAILED, failure) }
            catch (failure: Exception) { message = error; record(AppEventLog.Result.FAILED, failure) }
            finally { busy = false }
        }
    }
    LaunchedEffect(root, guide) {
        installed = withContext(Dispatchers.IO) { runCatching { UnitySetup.installed(root, ctx.filesDir) != null }.getOrDefault(false) }
    }
    LaunchedEffect(root, installed, loaderScope) {
        loaderOwned = withContext(Dispatchers.IO) {
            loaderScope?.let { runCatching { UnityLoaderProfile.owned(ctx, root, it) }.getOrDefault(false) } == true
        }
    }
    Card {
        Column(Modifier.padding(12.dp)) {
            Text("선택 사항 · Unity 외부 번역 도구", style = MaterialTheme.typography.titleMedium)
            Text("XUnity.AutoTranslator · 게임 실행 중 텍스트 번역용 플러그인입니다. Android·Proton에서의 작동은 확인되지 않았어요.")
            if (guide.demoLayout) Text("Demo 폴더 기준이에요. 정식판의 실행 방식은 확인되지 않았어요.")
            if (installed) {
                Text("DroidDeck에서 추가한 파일을 확인한 뒤 제거할 수 있어요.")
                TextButton(enabled = !busy, onClick = {
                    action("로더 실행 기록을 확인하지 못했어요. [DD-XUNITY-LOG]") {
                        launchStatus = withContext(Dispatchers.IO) {
                            UnitySetup.inspectLaunch(root, ctx.filesDir)
                        }
                    }
                }) { Text("번역 도구 실행 기록 확인") }
                launchStatus?.let { Text(it.label) }
                Text(online.label)
                if(online in setOf(UnitySetup.OnlineStatus.ON,UnitySetup.OnlineStatus.OFF)) {
                    val turnOn=online==UnitySetup.OnlineStatus.OFF
                    TextButton(enabled=!busy,onClick={
                        action("온라인 번역 설정을 확인하지 못했어요. 기존 파일은 보존했어요. [DD-XUNITY-ON-CONFIG]", AppEventLog.Step.ONLINE_REVIEW) {
                            onlineReview=withContext(Dispatchers.IO) { UnitySetup.reviewOnline(root,ctx.filesDir,turnOn) }
                        }
                    }) { Text(if(turnOn) "Google 온라인 번역 켜기" else "Google 온라인 번역 끄기") }
                } else if(online==UnitySetup.OnlineStatus.PENDING) {
                    TextButton(enabled=!busy,onClick={
                        action("복구 기록을 확인하지 못했어요. [DD-XUNITY-ON-RECOVERY]", AppEventLog.Step.ONLINE_REVIEW) {
                            recovery=withContext(Dispatchers.IO) { UnitySetup.reviewRecovery(root,ctx.filesDir) }
                        }
                    }) { Text("중단된 온라인 번역 설정 복구 검토") }
                } else {
                    TextButton(enabled=!busy,onClick={
                        action("번역 설정 형식과 설치 기록을 확인하세요. [DD-XUNITY-ON-CONFIG]", AppEventLog.Step.ONLINE_REVIEW) {
                            online=withContext(Dispatchers.IO) {
                                UnitySetup.inspectOnline(root,ctx.filesDir)
                            }
                        }
                    }) { Text("온라인 번역 설정 다시 확인") }
                }
                if (loaderScope != null) {
                    Text(if (loaderOwned) "이 게임의 Proton 로더 설정을 DroidDeck이 추가했어요. 기존 설정을 복원할 수 있어요."
                        else "Proton에서 BepInEx가 시작되려면 이 게임의 winhttp DLL 설정이 필요할 수 있어요. 기존 DLL 설정은 보존하고 호환되는 경우에만 실행 중 로더를 추가해요.")
                    TextButton(enabled = !busy, onClick = {
                        val restoring = loaderOwned
                        action("Proton 로더 설정 변경 실패 · 기존 DLL 설정 또는 설치 파일을 확인하세요. [DD-XUNITY-PROFILE]") {
                            withContext(Dispatchers.IO) {
                                UnityLoaderProfile.apply(ctx, root, loaderScope, restoring)
                            }
                            loaderOwned = !restoring
                            launchStatus = null
                            message = if (restoring) "이 게임의 로더 설정을 복원했어요."
                                else "이 게임의 Proton 로더 설정 적용 완료 · 실제 실행 기록을 확인하세요."
                        }
                    }) { Text(if (loaderOwned) "이 게임의 Proton 로더 설정 복원" else "이 게임의 Proton 로더 활성화") }
                }
            }
            else if (release == null) Text("Mono와 IL2CPP를 구분할 수 없어요. 자동 선택·설치 없이 공식 안내를 확인하세요.")
            else {
                Text(if (release == UnityRelease.MONO) "Mono · Windows BepInEx 5 필요 · 함께 설치는 64비트만 지원" else
                    "IL2CPP · BepInEx 6 IL2CPP 필요 · ZIP 저장 및 수동 안내만 지원")
                Text(release.filename)
                if (release == UnityRelease.IL2CPP) Text("자동 설치는 이 게임에서 지원하지 않아요. [DD-XUNITY-IL2CPP]")
                else Text("‘Unity 번역 도구 받기’는 ZIP만 저장해요. 게임에 넣으려면 아래 ‘자동 설치 검토’를 선택하세요.")
                if (Build.VERSION.SDK_INT >= 29) TextButton(enabled = !busy, onClick = {
                    action("다운로드 또는 검증 실패 · 공식 GitHub에서 확인하세요.") {
                        message = "공식 ZIP 확인 중"
                        val data = withContext(Dispatchers.IO) {
                            val job = currentCoroutineContext()
                            check(UnityToolGuide.detect(root) == guide)
                            release.fetch({ job.ensureActive() }) { percent ->
                                scope.launch { message = "GitHub 다운로드 $percent%" }
                            }.also {
                                job.ensureActive()
                                UnityDownloads.save(ctx, release, it)
                            }
                        }
                        zip = data
                        message = "다운로드 폴더에 검증한 ZIP을 저장했어요. 게임은 변경하지 않았어요."
                    }
                }) { Text("Unity 번역 도구 받기") }
            }
            if (installed || (release == UnityRelease.MONO && !guide.demoLayout)) {
                if (!installed) {
                    Text("지원되는 Windows x64 Mono 게임은 승인 후 공식 ZIP을 받아 설치해요. 로더가 없으면 BepInEx 5.4.23.6도 함께 준비해요.")
                    Text("버튼을 누르면 이 게임에 공식 ZIP을 받아 설치하고 한국어로 설정해요. 기존 파일은 덮어쓰지 않아요.")
                    Text("기본값은 외부 전송 없음 · 자동으로 번역문을 만들지 않으므로 한국어 자료가 따로 필요해요.")
                    Text("오프라인 싱글플레이 게임이고 파일 변경 권한이 있는 경우에만 설치를 선택하세요. Proton에서 플러그인이 로드되는지는 실제 실행 후 확인해야 해요.")
                    Text("선택 · GoogleTranslateV2 사용 시 게임 실행 중 대사와 화면 문구가 Google로 전송돼요. 서비스가 불안정할 수 있어요.")
                    Switch(checked = google, onCheckedChange = { google = it }, enabled = !busy)
                    TextButton(enabled = !busy, onClick = {
                        source = if (source == UnitySetup.Source.en) UnitySetup.Source.ja else UnitySetup.Source.en
                    }) { Text("원문 언어 변경 · ${source.title} → 한국어") }
                }
                TextButton(enabled = !busy, onClick = {
                    action(if (installed) "설치 파일이 달라 자동 제거할 수 없어요. 원본을 확인하세요."
                        else "게임 파일을 읽지 못해 자동 설치하지 않았어요. [DD-XUNITY-READ]") {
                        message = "설치 호환성 확인 중이에요."
                        val requestedSource = source
                        val requestedGoogle = google
                        val reviewed = withContext(Dispatchers.IO) {
                            UnitySetup.review(root, ctx.filesDir, requestedSource, requestedGoogle, epic)
                        }
                        if (installed || requestedGoogle || epic != null || reviewed.storeServicePresent || reviewed.game != root || loaderScope != null && reviewed.clean) {
                            plan = reviewed
                            message = ""
                        } else {
                            check(!reviewed.removing && !reviewed.google)
                            val cached = zip
                            withContext(Dispatchers.IO) {
                                val job = currentCoroutineContext()
                                fun fetch(asset: UnityRelease) = asset.fetch({ job.ensureActive() }) { percent ->
                                    scope.launch { message = "${asset.filename} · $percent%" }
                                }
                                UnitySetup.execute(root, ctx.filesDir, reviewed, cached,
                                    true, false, { job.ensureActive() }, ::fetch)
                            }
                            installed = true
                            message = "게임 폴더 설치와 한국어 설정 완료 · 실제 게임에서 번역이 표시되는지는 아직 확인되지 않았어요."
                        }
                    }
                }) { Text(when {
                    installed -> "설치 파일 제거 검토"
                    google -> "온라인 번역 설치 및 전송 검토"
                    else -> "이 게임에 번역 도구 설치"
                }) }
            }
            if (message.isNotEmpty()) Text(message)
            TextButton(onClick = { open(HanpaTools.Link.RELEASES) }) { Text("공식 GitHub 릴리스") }
            TextButton(onClick = { open(HanpaTools.Link.GUIDE) }) { Text("공식 설치 안내") }
            TextButton(onClick = { open(HanpaTools.Link.LOADER) }) { Text("BepInEx 공식 안내") }
        }
    }
    recovery?.let { reviewed ->
        var offlineConfirmed by remember(reviewed) { mutableStateOf(false) }
        AlertDialog(onDismissRequest={ recovery=null },
            title={ Text("중단된 설정 복구 검토") },
            text={ Column {
                Text(if(reviewed.restoreEnabled) "이전 설정으로 돌아가면 게임 실행 중 문구가 Google로 다시 전송돼요."
                    else "이전 설정으로 돌아가면 온라인 번역이 꺼져요.")
                if(reviewed.restoreEnabled) {
                    Text("보호 기능이나 온라인 플레이가 없는 오프라인 싱글플레이 게임이에요.")
                    Checkbox(offlineConfirmed,{ offlineConfirmed=it })
                }
                if(reviewed.removePlugin) Text("중단된 변경에서 추가한 공식 Google 플러그인만 제거해요.")
                Text("번역 캐시와 다른 설정은 보존해요. 검토 후 파일이 바뀌면 중단해요.")
            } },
            dismissButton={ TextButton(onClick={ recovery=null }) { Text("취소") } },
            confirmButton={ Button(enabled=!busy && (!reviewed.restoreEnabled || offlineConfirmed),onClick={
                recovery=null
                action("복구 기록을 확인하세요. [DD-XUNITY-ON-RECOVERY]", AppEventLog.Step.ONLINE_RECOVERY) {
                    withContext(Dispatchers.IO) { UnitySetup.recoverOnline(root,ctx.filesDir,reviewed) }
                    online=withContext(Dispatchers.IO) { UnitySetup.onlineStatus(root,ctx.filesDir) }
                    launchStatus=null
                    message="중단된 온라인 번역 설정을 원래대로 복구했어요."
                }
            }) { Text(if(reviewed.restoreEnabled) "전송 동의 후 복구" else "이전 설정 복구") } })
    }
    onlineReview?.let { reviewed ->
        var consent by remember(reviewed) { mutableStateOf(false) }
        var offline by remember(reviewed) { mutableStateOf(false) }
        AlertDialog(onDismissRequest={ if(!busy) onlineReview=null },
            title={ Text(if(reviewed.enable) "Google 온라인 번역 켜기" else "Google 온라인 번역 끄기") },
            text={
                Column {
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
            dismissButton={ TextButton(enabled=!busy,onClick={ onlineReview=null }) { Text("취소") } },
            confirmButton={
                Button(enabled=!busy && (!reviewed.enable || consent&&offline),onClick={
                    val allowed=consent
                    val confirmed=offline
                    onlineReview=null
                    action("설정을 다시 검토하세요. [DD-XUNITY-ON-STALE]", AppEventLog.Step.ONLINE_CHANGE) {
                        try {
                            withContext(Dispatchers.IO) {
                                val job=currentCoroutineContext()
                                UnitySetup.changeOnline(root,ctx.filesDir,reviewed,allowed,confirmed,{ job.ensureActive() }) { asset ->
                                    asset.fetch({ job.ensureActive() }) { percent ->
                                        scope.launch { if(busy) message="공식 번역 플러그인 다운로드 $percent%" }
                                    }
                                }
                            }
                            launchStatus=null
                            message=if(reviewed.enable) "온라인 번역 설정 완료 · 게임을 시작해 실제 번역을 확인하세요."
                                else "온라인 번역을 껐어요. 기존 번역 파일을 보존했어요."
                        } finally {
                            online=withContext(Dispatchers.IO) { UnitySetup.onlineStatus(root,ctx.filesDir) }
                        }
                    }
                }) { Text(if(reviewed.enable) "전송 동의 후 켜기" else "끄기") }
            })
    }
    plan?.let { reviewed ->
        var transfer by remember(reviewed) { mutableStateOf(false) }
        var confirmed by remember(reviewed) { mutableStateOf(false) }
        var enableLoader by remember(reviewed, loaderScope) { mutableStateOf(loaderScope != null && reviewed.clean && !reviewed.removing) }
        AlertDialog(
            onDismissRequest = { if (!busy) plan = null },
            title = { Text(if (reviewed.removing) "설치 파일 제거" else "XUnity 한국어 설정") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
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
                    if (reviewed.removing && loaderOwned) Text("DroidDeck이 추가한 이 게임의 Proton 로더 설정도 복원해요.")
                    Text("실행 후 변경된 파일은 자동 제거할 수 없어요.")
                    reviewed.files.forEach { Text(it) }
                    if (!reviewed.removing) {
                        Text("보호 기능이나 온라인 플레이가 없는 오프라인 싱글플레이 게임이며 파일 변경 권한이 있어요.")
                        Checkbox(confirmed, { confirmed = it }, enabled = !busy)
                    }
                }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { plan = null }) { Text("취소") } },
            confirmButton = {
                Button(enabled = !busy && (reviewed.removing || (confirmed && (!reviewed.google || transfer))), onClick = {
                    action("파일 작업 실패 · 게임 상태와 변경된 파일을 확인하세요.") {
                        plan = null
                        val cached = zip
                        val offline = confirmed
                        val allowTransfer = transfer
                        val configureLoader = enableLoader && loaderScope != null && reviewed.clean && !reviewed.removing
                        val loaderFailure = withContext(Dispatchers.IO) {
                            val job = currentCoroutineContext()
                            fun fetch(asset: UnityRelease) = asset.fetch({ job.ensureActive() }) { percent ->
                                scope.launch { message = "${asset.filename} · $percent%" }
                            }
                            if (reviewed.removing && loaderScope != null &&
                                UnityLoaderProfile.owned(ctx, root, loaderScope)) {
                                UnityLoaderProfile.apply(ctx, root, loaderScope, true)
                            }
                            UnitySetup.execute(root, ctx.filesDir, reviewed, cached, offline, allowTransfer,
                                { job.ensureActive() }, ::fetch)
                            if (configureLoader) {
                                try {
                                    UnityLoaderProfile.apply(ctx, root, requireNotNull(loaderScope), false)
                                    null
                                } catch (cancel: CancellationException) { throw cancel }
                                  catch (blocked: UnityLoaderProfile.Blocked) {
                                      android.util.Log.w("UnityLoaderProfile", blocked.message.orEmpty())
                                      blocked.userText
                                  } catch (blocked: UnitySetup.Blocked) { blocked.userText }
                                  catch (_: Exception) { "실행 프로필을 확인하지 못했어요. [DD-XUNITY-PROFILE]" }
                            } else null
                        }
                        installed = !reviewed.removing
                        loaderOwned = configureLoader && loaderFailure == null
                        launchStatus = null
                        message = when {
                            !installed -> "설치한 파일을 제거했어요."
                            configureLoader && loaderFailure == null -> "설치 파일과 이 게임의 Proton 로더 설정 완료 · 실제 게임 실행 확인 필요."
                            loaderFailure != null -> "설치 파일 검증 완료 · $loaderFailure"
                            else -> "설치 파일 검증 완료 · 게임 실행과 번역 작동은 아직 확인하지 않았어요."
                        }
                    }
                }) { Text(if (reviewed.removing) "제거 승인" else "설치 승인") }
            },
        )
    }
}
