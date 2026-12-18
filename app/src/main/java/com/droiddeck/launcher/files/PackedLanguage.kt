package com.droiddeck.launcher.files

import java.io.File

internal object PackedLanguage {
    data class Source(val name: String, val data: ByteArray, val pack: (ByteArray)->ByteArray)
    fun sources(pack: EnginePack.Pack): List<Source> {
        val out = mutableListOf<Source>()
        pack.entries.forEachIndexed { i,entry ->
            val name = entry.path
            if (!GameAgent.safe(name)) return@forEachIndexed
            fun add(label: String, bytes: ByteArray, reassemble: (ByteArray)->ByteArray) {
                if (out.size>=64 || bytes.size>1048576 || !LanguageTable.candidate(label)) return
                if (runCatching { LanguageTable.parse(label,LocalGameAdvisor.decode(bytes)) }.isSuccess)
                    out += Source(label,bytes) { pack.replace(i,reassemble(it)) }
            }
            if (pack.kind.startsWith("Unity") && !name.endsWith(".resS",true))
                runCatching { UnityText.inspect(entry.bytes) }.getOrNull()?.forEach { text ->
                    add("$name/${text.name}",text.bytes,text.replace)
                }
            add(name,entry.bytes) { it }
        }
        return out.filter { item -> out.count { it.name==item.name }==1 }
    }

    data class Preview(val edit: ContentTransactions.Edit, val lines: List<String>)
    fun generate(storage: File,path: String,original: ByteArray,source: Source,check: ()->Unit,
                 progress: (String)->Unit,translate: (String)->String): Preview {
        val text=LocalGameAdvisor.decode(source.data)
        val dir=File(storage,"packed-"+KoreanProperties.digest(path+"\u0000"+source.name+"\u0000"+ContentTransactions.hash(source.data)))
        require((dir.isDirectory || dir.mkdirs()) && !java.nio.file.Files.isSymbolicLink(dir.toPath()))
        val staging=File(dir,"table")
        require(staging.isDirectory || staging.mkdir())
        val leaf="strings."+source.name.substringAfterLast('.')
        File(staging,leaf).writeBytes(source.data)
        val result=KoreanBuild.draft(staging,dir,leaf,check,progress,translate)
        check()
        require(result.ready>0) { "유효한 번역이 없습니다. 내장 모델과 원문을 확인하세요." }
        val project=KoreanBuild.projectFile(dir,staging,leaf).inputStream().use { KoreanProperties.decode(it,leaf) }
        val proposed=LanguageTable.render(text,project)
        require(text!=proposed)
        val changes=LanguageTable.parse(leaf,text).mapNotNull { row ->
            project.rows[row.key]?.let { "${row.key} · ${row.source} → ${it.value}" }
        }
        val packed=source.pack(proposed.toByteArray())
        return Preview(ContentTransactions.Edit(path,original,packed),listOf("검토할 초안 ${result.ready} / ${result.total} · 실패 ${result.failed} · 미번역 행은 원문 유지")+changes)
    }
}
