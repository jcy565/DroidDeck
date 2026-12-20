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
internal fun HanpaToolCard(root: File, title: String, guide: UnityToolGuide) {
    val browser = LocalUriHandler.current
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val release = guide.runtime.release
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var zip by remember { mutableStateOf<ByteArray?>(null) }
    var plan by remember { mutableStateOf<UnitySetup.Plan?>(null) }
    var installed by remember { mutableStateOf(false) }
    var google by remember { mutableStateOf(false) }
    var source by remember { mutableStateOf(UnitySetup.Source.en) }
    fun open(link: HanpaTools.Link) {
        if (runCatching { browser.openUri(link.url) }.isFailure) message = "브라우저를 열 수 없어요. ${link.url}"
    }
    fun action(error: String, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block() }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { message = error }
            finally { busy = false }
        }
    }
    LaunchedEffect(root) {
        installed = withContext(Dispatchers.IO) { runCatching { UnitySetup.installed(root, ctx.filesDir) != null }.getOrDefault(false) }
    }
    Card {
        Column(Modifier.padding(12.dp)) {
            Text("선택 사항 · Unity 외부 번역 도구", style = MaterialTheme.typography.titleMedium)
            Text("XUnity.AutoTranslator · 게임 실행 중 텍스트 번역용 플러그인입니다. Android·Proton에서의 작동은 확인되지 않았어요.")
            if (guide.demoLayout) Text("Demo 폴더 기준이에요. 정식판의 실행 방식은 확인되지 않았어요.")
            if (installed) Text("DroidDeck에서 추가한 파일을 확인한 뒤 제거할 수 있어요.")
            else if (release == null) Text("Mono와 IL2CPP를 구분할 수 없어요. 자동 선택·설치 없이 공식 안내를 확인하세요.")
            else {
                Text(if (release == UnityRelease.MONO) "Mono · Windows BepInEx 5 필요 · 자동 설정은 64비트만 지원" else
                    "IL2CPP · BepInEx 6 IL2CPP 필요 · ZIP 저장 및 수동 안내만 지원")
                Text(release.filename)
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
            if (installed || (release == UnityRelease.MONO && zip != null && !guide.demoLayout)) {
                if (!installed) {
                    Text("선택 설치 · 기존 BepInEx 5.4.23.6 x64와 정상 시작 기록이 필요해요.")
                    Text("기본값은 한국어 번역 파일만 사용하는 오프라인 설정이에요.")
                    Text("선택 · GoogleTranslateV2 사용 시 게임 실행 중 대사와 화면 문구가 Google로 전송돼요. 서비스가 불안정할 수 있어요.")
                    Switch(checked = google, onCheckedChange = { google = it }, enabled = !busy)
                    TextButton(enabled = !busy, onClick = {
                        source = if (source == UnitySetup.Source.en) UnitySetup.Source.ja else UnitySetup.Source.en
                    }) { Text("원문 언어 변경 · ${source.title} → 한국어") }
                }
                TextButton(enabled = !busy, onClick = {
                    action(if (installed) "설치 파일이 달라 자동 제거할 수 없어요. 원본을 확인하세요."
                        else "로더·실행 기록·안전 조건 또는 파일 충돌 확인 실패. 자동 설치하지 않아요. 공식 안내를 확인하세요.") {
                        plan = withContext(Dispatchers.IO) { UnitySetup.review(root, ctx.filesDir, source, google) }
                    }
                }) { Text(if (installed) "설치 파일 제거 검토" else "한국어 설정 검토") }
            }
            if (message.isNotEmpty()) Text(message)
            TextButton(onClick = { open(HanpaTools.Link.RELEASES) }) { Text("공식 GitHub 릴리스") }
            TextButton(onClick = { open(HanpaTools.Link.GUIDE) }) { Text("공식 설치 안내") }
            TextButton(onClick = { open(HanpaTools.Link.LOADER) }) { Text("BepInEx 공식 안내") }
        }
    }
    plan?.let { reviewed ->
        var transfer by remember(reviewed) { mutableStateOf(false) }
        var confirmed by remember(reviewed) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!busy) plan = null },
            title = { Text(if (reviewed.removing) "설치 파일 제거" else "XUnity 한국어 설정") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(title)
                    Text(reviewed.game.path)
                    Text(if (reviewed.removing) "설치 당시와 일치하는 아래 파일만 제거해요." else
                        "새 파일만 추가합니다. 기존 파일이 있으면 중단해요. 다음 실행부터 외부 플러그인이 로드될 수 있어요.")
                    Text("${reviewed.source.title} → 한국어")
                    if (reviewed.google) {
                        Text("GoogleTranslateV2 · 게임 실행 중 대사와 화면 문구의 Google 전송을 허용합니다.")
                        if (!reviewed.removing) Checkbox(transfer, { transfer = it }, enabled = !busy)
                    } else Text("외부 전송 꺼짐 · 한국어 번역 자료가 따로 필요해요.")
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
                        withContext(Dispatchers.IO) { UnitySetup.approve(root, ctx.filesDir, reviewed, zip, confirmed, transfer) }
                        installed = !reviewed.removing
                        message = if (installed) "설치 파일을 검증했어요. 직접 실행해 작동을 확인하세요." else "설치한 파일을 제거했어요."
                    }
                }) { Text(if (reviewed.removing) "제거 승인" else "설치 승인") }
            },
        )
    }
}
