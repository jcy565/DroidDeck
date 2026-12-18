package com.droiddeck.launcher.files

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import com.droiddeck.launcher.session.SessionState
import com.droiddeck.launcher.session.SessionPhase

internal enum class StudioTool(val label:String, val extensions:Set<String>, val action:String="") {
    IMAGE("이미지 한패",setOf("png"),"propose_translation"),
    PACK("압축 언어 표",setOf("pak","bundle","unity3d","assets"),"inspect_archive_metadata"),
    MOD("모드 세트",setOf("json","ini","cfg"),"propose_data_mod"),
    STEAM("창작마당·저장",emptySet()),
    HISTORY("변경 복원",emptySet());

    companion object {
        fun route(q:String): StudioTool? = when {
            Regex("하지|말아|말고|금지|취소|어떻게|설명|가능|알려|방법|왜|오류").containsMatchIn(q) -> null
            Regex("창작마당|워크숍|workshop|스팀.*(세이브|저장)|슬더스.*세이브",RegexOption.IGNORE_CASE).containsMatchIn(q) -> STEAM
            Regex("(이미지|그림|png|텍스처|image).*(한패|번역|한글|패치)|(한패|한글|번역).*(이미지|그림|png)",RegexOption.IGNORE_CASE).containsMatchIn(q) -> IMAGE
            Regex("(압축|유니티|언리얼|unity|unreal|pak|bundle).*(한패|한글|번역|언어|패치)|(한패|한글|번역).*(압축|번들|pak)",RegexOption.IGNORE_CASE).containsMatchIn(q) -> PACK
            Regex("모드.*(세트|묶음|여러|패키지|충돌)|(여러|다중|묶음).*모드|ddmod",RegexOption.IGNORE_CASE).containsMatchIn(q) -> MOD
            else -> null
        }
        fun <T> locked(block:()->T):T = synchronized(SessionState.startLock) {
            check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE,SessionPhase.FAILED)) { "게임을 종료하세요." }
            block()
        }
        fun translate(ctx: Context,source:String):String =
            KoreanDrafts.suggest(source,KoreanProperties.Project("image",emptyMap())) ?:
                KoreanAiTranslator.translate(source,{ OfflineAi.analyze(ctx,KoreanAiTranslator.QUESTION,source,translation=true) }).text

        fun share(ctx:Context,bytes:ByteArray):Intent {
            val dir=File(ctx.cacheDir,"share/ko-images")
            require(dir.isDirectory || dir.mkdirs())
            dir.listFiles()?.filter { it.lastModified()<System.currentTimeMillis()-86400000L }?.forEach { it.delete() }
            val file=File.createTempFile("source-",".png",dir)
            file.writeBytes(bytes)
            val uri=FileProvider.getUriForFile(ctx,ctx.packageName+".logs",file)
            return Intent(Intent.ACTION_SEND).setType("image/png").setPackage("com.openai.chatgpt")
                .putExtra(Intent.EXTRA_STREAM,uri).putExtra(Intent.EXTRA_TEXT,"게임 한글 패치용 PNG입니다. 원본 크기·투명도·배경과 글자 스타일을 보존하고 문구만 자연스러운 한국어로 바꿔 주세요.")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun scan(root:File,filter:String,check:()->Unit):List<String> {
        val out=mutableListOf<String>()
        val base=root.toPath()
        Files.walk(base,32).use { stream ->
            for (p in stream.iterator().asSequence().take(20000)) {
                check()
                if (p.toFile().extension.lowercase() !in extensions || !Files.isRegularFile(p,NOFOLLOW_LINKS)) continue
                val path=base.relativize(p).toString()
                if (GameAgent.safe(path) && path.contains(filter,true) && Files.size(p) in 1L..ContentTransactions.maxSize.toLong()) out+=path
                if (out.size>=256) break
            }
        }
        return out.sorted()
    }
    fun choose(paths:List<String>, infer:(String)->String):String {
        val shown=paths.take(8)
        val inventory=shown.mapIndexed { index,path -> "${index+1} · $path" }.joinToString("\n")
        val call=GameAgent.parse(infer(inventory),shown.size)
        require(action.isNotBlank() && call.tool==action) { "파일을 직접 선택해 주세요." }
        return shown[call.id-1]
    }
}

internal data class ResourceReview(val title:String,val edits:List<ContentTransactions.Edit>,val lines:List<String>,
    val output: Bitmap?=null,val manifest:String?=null) {
    companion object {
        fun mods(plan: ModSet.Plan)=ResourceReview("모드 세트",plan.edits,plan.lines,manifest=plan.json)
    }
}
