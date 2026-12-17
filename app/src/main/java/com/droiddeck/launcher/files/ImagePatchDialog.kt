package com.droiddeck.launcher.files

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.droiddeck.launcher.session.SessionState
import kotlinx.coroutines.*
import java.io.File

@Composable
internal fun ImagePatchDialog(root: File, close: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var paths by remember(root) { mutableStateOf(emptyList<String>()) }
    var path by remember(root) { mutableStateOf<String?>(null) }
    var original by remember(root) { mutableStateOf<ByteArray?>(null) }
    var replacement by remember(root) { mutableStateOf<ByteArray?>(null) }
    var info by remember(root) { mutableStateOf<ImagePatchBridge.Info?>(null) }
    var message by remember(root) { mutableStateOf("") }
    var busy by remember(root) { mutableStateOf(false) }
    var backup by remember(root) { mutableStateOf<File?>(null) }
    val backups = File(ctx.filesDir, "game-patch-backups")
    fun stopped() { check(!SessionState.running) { "게임을 종료하고 다시 시도하세요." } }
    fun work(block: suspend () -> Unit) {
        if (busy || SessionState.running) return
        busy = true
        scope.launch {
            try { stopped(); block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = e.message ?: "이미지 작업 실패" }
            finally { busy = false }
        }
    }
    LaunchedEffect(root) {
        busy = true
        try {
            val owner = coroutineContext
            paths = withContext(Dispatchers.IO) {
                ImagePatchBridge.candidates(root) { owner.ensureActive(); stopped() }
            }
            message = if (paths.isEmpty()) "지원되는 PNG 후보 없음" else "이미지 후보 최대 50개 · 직접 선택"
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { message = e.message ?: "이미지 검색 실패" }
        finally { busy = false }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work {
            val a = requireNotNull(original)
            val bytes = withContext(Dispatchers.IO) {
                val b = requireNotNull(ctx.contentResolver.openInputStream(uri)).use { GamePatchStore.readLimited(it) }
                ImagePatchBridge.validate(a,b)
                b
            }
            replacement = bytes
            message = "크기·PNG 무결성·투명 배경 검증 완료. 번역과 그림은 직접 확인하세요."
        }
    }
    AlertDialog(onDismissRequest = { if (!busy) close() }, title = { Text("이미지 한글 패치 · ChatGPT") },
        text = {
            Column(Modifier.heightIn(max = 510.dp).verticalScroll(rememberScrollState())) {
                Text("게임을 종료한 상태에서만 작업합니다. 실시간 번역 없음.")
                Text("PNG 1 MiB 이하 · 최대 약 419만 픽셀 · 원본과 같은 크기의 번역본만 적용")
                if (busy) LinearProgressIndicator()
                if (path == null) {
                    paths.forEach { candidate ->
                        TextButton(enabled = !busy, onClick = { work {
                            val result = withContext(Dispatchers.IO) {
                                val bytes = GamePatchStore.readTarget(GamePatchStore.source(root,candidate))
                                val details = ImagePatchBridge.inspect(bytes)
                                Triple(bytes,details,GamePatchStore.findMatchingBackup(root,candidate,backups))
                            }
                            path = candidate; original = result.first; info = result.second; backup = result.third
                            replacement = null; message = ""
                        } }) { Text(candidate) }
                    }
                } else {
                    Text(path.orEmpty())
                    info?.let { Text("${it.width} × ${it.height} · " + if (it.alpha) "투명 영역 있음" else "불투명") }
                    original?.let { StaticPatchPreview("원본",it) }
                    replacement?.let { StaticPatchPreview("번역 후보",it) }
                    TextButton(enabled = !busy, onClick = { work {
                        val a = requireNotNull(original)
                        val text = ImagePatchBridge.prompt(requireNotNull(info))
                        val file = withContext(Dispatchers.IO) {
                            val dir = File(ctx.cacheDir,"ai-image-share")
                            check(dir.isDirectory || dir.mkdirs())
                            File(dir,java.util.UUID.randomUUID().toString()+".png").apply { writeBytes(a) }
                        }
                        stopped()
                        val uri = FileProvider.getUriForFile(ctx,ctx.packageName+".aiimages",file)
                        ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("이미지 번역 요청",text))
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM,uri)
                            putExtra(Intent.EXTRA_TEXT,text)
                            clipData = ClipData.newRawUri("게임 이미지",uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(Intent.createChooser(send,"ChatGPT에 선택한 이미지 보내기"))
                        message = "공유 화면에서 ChatGPT를 선택하고 요청문을 확인하세요. 미지원 시 원본을 첨부하고 복사된 요청문을 붙여넣으세요."
                    } }) { Text("ChatGPT에 이미지와 요청문 공유") }
                    TextButton(enabled = !busy, onClick = { importer.launch(arrayOf("image/png")) }) { Text("번역 PNG 가져오기") }
                    Button(enabled = !busy && replacement != null && backup == null, onClick = { work {
                        val target = requireNotNull(path)
                        val before = requireNotNull(original)
                        val after = requireNotNull(replacement)
                        backup = withContext(Dispatchers.IO) {
                            synchronized(SessionState.startLock) { stopped(); GamePatchStore.apply(root,target,before,after,backups) }
                        }
                        message = "백업 및 이미지 교체 완료. 게임에서 표시를 확인하세요."
                    } }) { Text("미리보기 확인 · 백업 후 적용") }
                    if (backup != null) TextButton(enabled = !busy,onClick = { work {
                        val target = requireNotNull(path)
                        val saved = requireNotNull(backup)
                        withContext(Dispatchers.IO) {
                            synchronized(SessionState.startLock) { stopped(); GamePatchStore.restore(root,saved,target) }
                        }
                        backup = null; path = null; original = null; replacement = null; info = null
                        message = "원본 복원 완료"
                    } }) { Text("원본 복원") }
                    TextButton(enabled = !busy,onClick = {
                        path = null; original = null; replacement = null; info = null; backup = null
                    }) { Text("다른 이미지 선택") }
                }
                if (message.isNotBlank()) Text(message)
            }
        }, confirmButton = { TextButton(enabled = !busy,onClick = close) { Text("닫기") } })
}

@Composable
private fun StaticPatchPreview(label: String, data: ByteArray) {
    val bitmap = remember(data) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data,0,data.size,bounds)
        var sample = 1
        while (maxOf(bounds.outWidth,bounds.outHeight)/sample > 640) sample *= 2
        BitmapFactory.decodeByteArray(data,0,data.size,BitmapFactory.Options().apply { inSampleSize = sample })
    }
    DisposableEffect(bitmap) { onDispose { bitmap?.recycle() } }
    Text(label)
    bitmap?.let { Image(it.asImageBitmap(),contentDescription = label,modifier = Modifier.fillMaxWidth().heightIn(max=200.dp)) }
}
