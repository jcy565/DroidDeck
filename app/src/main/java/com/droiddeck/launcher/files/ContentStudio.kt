package com.droiddeck.launcher.files

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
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
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.*

private class StudioState(val ctx:Context,val root:File,val tool:StudioTool,val scope:CoroutineScope,
                          val discovered:List<String>,val localKorean:((String)->String)?,val io:CoroutineDispatcher,
                          val target:String?,val done:(String,String,Boolean)->Unit,val close:()->Unit) {
    val storage=ctx.applicationContext.noBackupFilesDir
    var job by mutableStateOf<Job?>(null)
    var writing by mutableStateOf(false)
    var status by mutableStateOf("")
    var query by mutableStateOf("")
    var request by mutableStateOf("")
    var paths by mutableStateOf(emptyList<String>())
    var selected by mutableStateOf(emptyList<String>())
    var bytes by mutableStateOf(ByteArray(0))
    var image by mutableStateOf<Bitmap?>(null)
    var lines by mutableStateOf(emptyList<PosterPatch.Line>())
    var sources by mutableStateOf(emptyList<PackedLanguage.Source>())
    var review by mutableStateOf<ResourceReview?>(null)
    var records by mutableStateOf(emptyList<Pair<File,String>>())
    var items by mutableStateOf(emptyList<SteamBridge.Item>())
    var slots by mutableStateOf(emptyList<String>())
    var slot by mutableStateOf("")
    var copies by mutableStateOf(emptyList<File>())
    var current by mutableStateOf("")
    var confirm by mutableStateOf<Pair<String,()->Unit>?>(null)
    val path get()=selected.single()
    fun run(label:String,write:Boolean=false,work:(()->Unit)->Unit) {
        if (job!=null) return
        status=label
        writing=write
        val epoch=AiGameGate.epoch()
        job=scope.launch(start=CoroutineStart.LAZY) {
            try {
                val task=coroutineContext[Job]!!
                val check={ task.ensureActive(); AiGameGate.check(epoch) }
                withContext(io) {
                    if (write) StudioTool.locked { check(); work(check) }
                    else AiGameGate.work { check(); work(check) }
                }
                if (status==label) status=""
            } catch (e:CancellationException) { status="중단했습니다." }
            catch (e:Exception) { status="작업 중단 · "+(e.message ?: e.javaClass.simpleName).take(180) }
            finally { writing=false; job=null }
        }
        job?.start()
    }
    fun finish(message:String,folder:File,restored:Boolean) { scope.launch { done(message,folder.name,restored); close() } }
    fun ask(message:String,action:()->Unit) { confirm=message to action }
    fun open(p:String) {
        if (tool==StudioTool.MOD) {
            if (p in selected) selected-=p else if (selected.size<12) selected+=p
            return
        }
        image=null; sources=emptyList(); lines=emptyList(); selected=emptyList()
        val original=ContentTransactions.read(ContentTransactions.target(root,p))
        if (tool==StudioTool.IMAGE) image=PosterPatch.decode(original)
        else {
            if (p in discovered) {
                sources=PackedLanguage.discovered(root,p,original)
                require(sources.isNotEmpty()) { "언어 표가 변경됐어요. 다시 검사하세요." }
                status=if(p.endsWith(".mo",true)) "GNU MO · 언어 표 ${sources.size}개" else "Unity · 언어 표 ${sources.size}개"
            } else {
                UnityBundle.checkIfBundle(root,p,original)
                val pack=EnginePack.read(original)
                sources=PackedLanguage.sources(pack)
                require(sources.isNotEmpty()) { "편집 가능한 언어 표가 없습니다." }
                status="${pack.kind} · 언어 표 ${sources.size}개"
            }
        }
        bytes=original
        selected=listOf(p)
    }
    fun scan(query:String,question:String,app:Int?) = run("게임 리소스 확인 중") { check ->
        when (tool) {
            StudioTool.STEAM -> if (app!=null) {
                items=SteamBridge.workshop(root,app)
                slots=SteamBridge.slots(root,app)
            }
            StudioTool.HISTORY -> records=ContentTransactions.records(storage,root).filter { target==null || it.name==target }.map { folder ->
                val entry=ContentTransactions.record(storage,root,folder)
                val files=entry.getJSONArray("files")
                folder to (entry.getString("title")+"\n"+List(files.length()) { files.getJSONObject(it).getString("path") }.joinToString("\n"))
            }
            else -> {
                if (tool == StudioTool.PACK && discovered.isNotEmpty()) {
                    paths = discovered.filter { it.contains(query,true) }
                    check()
                    if (paths.size == 1 && query.isEmpty()) open(paths.single())
                    else status = "검사한 Unity 파일 중 번역할 대상을 선택하세요."
                    return@run
                }
                paths=tool.scan(root,query,check)
                val named=ResourceSelection.named(paths,question,tool.extensions)
                if (named != null) {
                    when (named.size) {
                        0 -> status="요청한 파일을 후보에서 찾지 못했습니다. 목록에서 직접 선택하세요."
                        1 -> { check(); open(named.single()) }
                        else -> {
                            paths=named
                            status="같은 이름의 파일이 있거나 여러 파일이 지정됐습니다. 목록에서 직접 선택하세요."
                        }
                    }
                } else if (question.isNotBlank() && paths.isNotEmpty() && OfflineAi.available(ctx)) {
                    status="내장 AI가 후보 검토 중"
                    val picked=tool.choose(paths) {
                        OfflineAi.analyze(ctx,question,it,resourceSelection=true)
                    }
                    check()
                    if (picked == null) {
                        status="AI가 파일을 특정하지 못했습니다. 목록에서 직접 선택하세요."
                    } else {
                        open(picked)
                        status="AI 선택 · $picked"
                    }
                }
            }
        }
    }
    fun previewBitmap(next:Bitmap) {
        val source=requireNotNull(image)
        require(source.width==next.width && source.height==next.height) { "원본과 동일한 픽셀 크기가 필요합니다." }
        require(!source.sameAs(next)) { "변경된 픽셀이 없습니다." }
        review=ResourceReview("이미지 한패",listOf(ContentTransactions.Edit(path,bytes,PosterPatch.encode(next))),listOf(path),next)
    }
    fun read(uri:Uri,max:Int):ByteArray {
        val out=ByteArrayOutputStream()
        requireNotNull(ctx.contentResolver.openInputStream(uri)).use { input ->
            val buffer=ByteArray(8192)
            while (true) {
                val n=input.read(buffer)
                if (n<0) break
                require(out.size()+n<=max)
                out.write(buffer,0,n)
            }
        }
        return out.toByteArray()
    }
    fun export(uri:Uri,data:ByteArray)=run("내보내는 중") {
        requireNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).use { it.write(data) }
        status="내보내기 완료"
    }
    fun loadSlot(id:Int,p:String) {
        val fingerprint=SteamBridge.fingerprint(root,id,p)
        copies=SteamBridge.backups(storage,root,id,p)
        current=fingerprint
        slot=p
    }
}

@Composable private fun <T> Pages(rows:List<T>,content:@Composable (T)->Unit) {
    var start by remember(rows) { mutableIntStateOf(0) }
    if (rows.size>6) Row {
        TextButton(onClick={start-=6},enabled=start>0) { Text("이전") }
        Text("${start+1}–${minOf(start+6,rows.size)} / ${rows.size}")
        TextButton(onClick={start+=6},enabled=start+6<rows.size) { Text("다음") }
    }
    rows.drop(start).take(6).forEach { content(it) }
}

@Composable private fun Picture(bitmap:Bitmap,label:String) {
    Text(label)
    Image(bitmap.asImageBitmap(),label,Modifier.fillMaxWidth().heightIn(max=260.dp))
}

@Composable private fun StudioState.imageEditor(bitmap:Bitmap) {
    val export=rememberLauncherForActivityResult(CreateDocument("image/png")) { uri -> if (uri!=null) export(uri,bytes) }
    val import=rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri!=null) run("PNG 확인 중") { previewBitmap(PosterPatch.decode(read(uri,ContentTransactions.maxSize))) }
    }
    Picture(bitmap,"원본 · $path")
    Button(onClick={ run("영문 인식 중") { check ->
        val found=PosterPatch.recognize(bitmap)
        require(found.isNotEmpty()) { "영문을 찾지 못했습니다. 외부 편집본을 가져올 수 있습니다." }
        lines=found
        for ((i,line) in found.withIndex()) {
            check()
            status="한국어 초안 · ${i+1} / ${found.size}"
            val text=try { StudioTool.translate(ctx,line.source) } catch (e:CancellationException) { throw e } catch (_:Exception) { "" }
            check()
            lines=lines.toMutableList().apply { set(i,line.copy(korean=text)) }
        }
        status="번역이 빈 영역은 원본을 유지합니다."
    } }) { Text("기기에서 영문 인식·한국어 초안") }
    if (lines.isNotEmpty()) {
        lines.forEachIndexed { i,line ->
            OutlinedTextField(line.korean,{ value ->
                lines=lines.toMutableList().apply { set(i,line.copy(korean=value.take(200))) }
            },label={Text(line.source)},singleLine=true)
        }
        Button(onClick={ run("문자 배치 중") { previewBitmap(PosterPatch.render(bitmap,lines)) } }) { Text("결과 미리 보기") }
    }
    Text("복잡한 배경은 직접 편집한 뒤 같은 크기의 PNG로 불러오세요.")
    TextButton(onClick={ ask("이 PNG 한 장을 ChatGPT 앱과 공유할까요? 대화 전송과 결과 저장은 직접 진행하세요.") {
        run("공유 준비 중") {
            val intent=StudioTool.share(ctx,PosterPatch.encode(bitmap))
            scope.launch { if (runCatching { ctx.startActivity(intent) }.isFailure) status="ChatGPT를 열지 못했습니다. PNG로 내보내세요." }
        }
    } }) { Text("ChatGPT에 편집 요청") }
    TextButton(onClick={ export.launch("original.png") }) { Text("원본 PNG 내보내기") }
    TextButton(onClick={ import.launch(arrayOf("image/png")) }) { Text("편집 PNG 가져오기") }
}

@Composable private fun StudioState.steam(id:Int?) {
    fun browse(url:String) {
        if (runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url))) }.isFailure) status="브라우저를 열 수 없습니다."
    }
    if (id==null || id<=0) { Text("Steam 클라이언트에서 설치한 게임을 선택하세요. 별도 포팅본의 계정과 경로는 추측하지 않습니다."); return }
    TextButton(onClick={ browse("https://steamcommunity.com/app/$id/workshop/") }) { Text("공식 창작마당에서 구독 관리") }
    Text("로컬 항목 ${items.size}개 · JAR은 실행하지 않습니다. 구독과 다운로드는 Steam에서 진행하세요.")
    Pages(items) { item ->
        TextButton(onClick={ browse("https://steamcommunity.com/sharedfiles/filedetails/?id=${item.id}") }) { Text("#${item.id} · ${item.name}") }
        val missing=item.deps.filter { dep -> items.none { it.mod==dep } }
        if (missing.isNotEmpty()) Text("로컬에서 확인되지 않은 의존 모드 · "+missing.joinToString())
        if (item.data!=null) TextButton(onClick={ run("모드 검증 중") { review=ResourceReview.mods(SteamBridge.readMod(root,id,item)) } }) { Text("DDMOD 변경 검토") }
    }
    if (id!=646570) return
    Text("Slay the Spire · 기존 로컬 슬롯 ${slots.size}개 · Steam Cloud와 동기화하지 않습니다. 게임과 동기화를 멈춘 뒤 작업하세요.")
    Pages(slots) { p -> TextButton(onClick={ run("저장 파일 확인") { loadSlot(id,p) } }) { Text(p) } }
    if (slot.isNotEmpty()) {
        Text("선택 · $slot · ${current.take(10)}")
        Button(onClick={ run("백업 중",true) {
            SteamBridge.backup(storage,root,id,slot); loadSlot(id,slot); status="앱 내부 백업 검증 완료"
        } }) { Text("이 파일 백업") }
        Pages(copies) { copy ->
            val label="${java.util.Date(copy.lastModified())} · ${copy.name.take(10)}"
            TextButton(enabled=copy.name!=current,onClick={ ask("$slot 현재 파일을 먼저 백업하고 $label 사본으로 교체할까요?") {
                run("복원 중",true) { SteamBridge.restore(storage,root,id,slot,copy,current); loadSlot(id,slot); status="복원 검증 완료" }
            } }) { Text("복원 · $label") }
        }
    }
}

@Composable private fun StudioState.editor(id:Int?) {
    val picker=rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri!=null) run("모드 검증 중") {
            review=ResourceReview.mods(ModSet.parse(root,LocalGameAdvisor.decode(read(uri,524288))))
        }
    }
    if (tool==StudioTool.STEAM) { steam(id); return }
    if (tool==StudioTool.HISTORY) {
        if (records.isEmpty()) Text("복원할 리소스 변경이 없습니다.")
        Pages(records) { (folder,label) ->
            Text(label)
            TextButton(onClick={ ask("$label\n백업으로 되돌릴까요? 적용 뒤 수정된 파일은 덮어쓰지 않습니다.") {
                run("복원 중",true) { ContentTransactions.restore(storage,root,folder); finish("원본 복원 검증 완료 · $label",folder,true) }
            } }) { Text("이 백업으로 복원") }
        }
        return
    }
    if (tool==StudioTool.MOD) {
        TextButton(onClick={ picker.launch(arrayOf("application/json","text/plain","application/octet-stream")) }) { Text("DDMOD1 파일 가져오기") }
        OutlinedTextField(request,{ request=it.take(1000) },label={Text("싱글플레이 설정 변경 요청")})
        Text("기존 숫자·참거짓 설정만 변경합니다. 내장 AI는 파일당 2,200자까지 처리합니다.")
        Text(selected.joinToString("\n"))
        Button(enabled=request.isNotBlank() && selected.isNotEmpty(),onClick={
            run("모드 제작 중") { check ->
                review=ResourceReview.mods(ModSet.create(root,selected) { p,original ->
                    check()
                    status="내장 AI 검토 · $p"
                    ModStudio.generate(ctx,root,p,request,original).proposal
                })
                status=""
            }
        }) { Text("선택한 ${selected.size}개로 모드 제작") }
    }
    if (tool!=StudioTool.MOD && selected.isNotEmpty()) {
        TextButton(onClick={ image=null; sources=emptyList(); selected=emptyList(); bytes=ByteArray(0); status="" }) { Text("다른 파일 선택") }
        image?.let { imageEditor(it) }
        if (sources.isNotEmpty()) {
            Text("$path · 원문을 선택하면 오프라인 한글 패치를 만듭니다.")
            Pages(sources) { source ->
                TextButton(onClick={ run("재패킹 준비 중") { check ->
                    val dir=File(storage,"packed-"+KoreanProperties.digest(root.canonicalPath))
                    val result=PackedLanguage.generate(dir,path,bytes,source,check,{ status=it }) {
                        localKorean?.invoke(it) ?: OfflineAi.analyze(ctx,KoreanAiTranslator.QUESTION,it,translation=true)
                    }
                    status=""
                    review=ResourceReview((if (path.endsWith(".mo",true)) "GNU MO 한패 · " else "압축 한패 · ")+source.name,listOf(result.edit),result.lines)
                } }) { Text(source.name) }
            }
        }
        return
    }
    OutlinedTextField(query,{query=it.take(128)},singleLine=true,label={ Text("파일명 검색") })
    TextButton(onClick={ scan(query,"",id) }) { Text("다시 검색") }
    Text("후보 ${paths.size}개 · 최대 2만 경로 중 16 MiB 이하 256개까지 표시")
    Pages(paths) { p ->
        TextButton(onClick={ run("확인 중") { open(p) } }) { Text(if (p in selected) "✓ $p" else p) }
    }
}

@Composable private fun StudioState.preview(r:ResourceReview) {
    val export=rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri!=null) export(uri,requireNotNull(r.manifest).toByteArray())
    }
    val bundles = r.edits.filter { it.path in discovered && UnityBundle.candidate(it.path) }
    if (r.edits.any { UnityBundle.isBundle(it.original) }) Text("선택한 표만 번역하고 UnityFS 번들 전체를 비압축으로 다시 저장해요. 용량이 늘어날 수 있어요.")
    Text(r.title,style=MaterialTheme.typography.titleMedium)
    Text(r.edits.joinToString("\n") { "${it.path} · ${it.original.size} → ${it.next.size} B" })
    r.output?.let { Picture(requireNotNull(image),"원본"); Picture(it,"한글 패치") }
    Pages(r.lines) { Text(it) }
    if (r.manifest!=null) TextButton(onClick={ export.launch("game.ddmod.json") }) { Text("모드 세트 내보내기") }
    Text("게임의 리소스 무결성 검사가 실패할 수 있습니다. 오프라인 싱글플레이에서만 사용하세요.")
    Button(onClick={ ask("위 ${r.edits.size}개 파일을 백업한 뒤 교체할까요?") {
        run("백업·적용·재검증 중",true) {
            bundles.forEach { UnityBundle.checkLayout(root,it.path) }
            r.edits.filter { it.path.endsWith(".mo",true) }.forEach { GettextMo.checkLayout(root,it.path) }
            val folder=ContentTransactions.install(storage,root,r.edits,r.title)
            finish("${r.title} · ${r.edits.size}개 파일 적용 검증 완료 · 변경 복원에서 되돌릴 수 있습니다.",folder,false)
        }
    } }) { Text("백업 후 적용") }
    TextButton(onClick={ review=null; status="" }) { Text("편집으로 돌아가기") }
}

@Composable internal fun ContentStudio(root:File,steamId:Int?,initial:StudioTool,question:String,target:String?,done:(String,String,Boolean)->Unit,
    discovered:List<String>,localKorean:((String)->String)?,io:CoroutineDispatcher=Dispatchers.IO,close:()->Unit) {
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(initial) }
    val state=remember(activeTab) { StudioState(ctx,root,activeTab,scope,discovered,localKorean,io,target,done,close).apply { request=if (activeTab==initial) question else "" } }
    LaunchedEffect(state) { state.scan("",if (activeTab==initial) question else "",steamId) }
    with(state) {
        AlertDialog(onDismissRequest={ if (job==null) { if (confirm!=null) confirm=null else close() } },
            title={ Text(activeTab.label) },
            text={
                key(state,review,selected.isNotEmpty(),confirm) {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        if (status.isNotEmpty()) Text(status)
                        val dialog=confirm
                        val plan=review
                        when {
                            job!=null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                            dialog!=null -> {
                                Text(dialog.first)
                                Button(onClick={ confirm=null; dialog.second() }) { Text("확인") }
                                TextButton(onClick={confirm=null}) { Text("취소") }
                            }
                            plan!=null -> preview(plan)
                            else -> {
                                Row { StudioTool.values().take(3).forEach { t ->
                                    TextButton(modifier=Modifier.weight(1f),enabled=t!=activeTab,onClick={ activeTab=t }) { Text(t.label) }
                                } }
                                Row { StudioTool.values().drop(3).forEach { t ->
                                    TextButton(enabled=t!=activeTab,onClick={ activeTab=t }) { Text(t.label) }
                                } }
                                editor(steamId)
                            }
                        }
                    }
                }
            },
            confirmButton={
                if (job==null) TextButton(onClick=close) { Text("닫기") }
                else if (!writing) TextButton(onClick={ job?.cancel(); OfflineAi.cancelForGame() }) { Text("중단") }
            })
    }
}
