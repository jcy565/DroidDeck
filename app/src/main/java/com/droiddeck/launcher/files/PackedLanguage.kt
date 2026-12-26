package com.droiddeck.launcher.files

import java.io.File
import java.nio.ByteBuffer

internal object PackedLanguage {
    data class Source(val name: String, val data: ByteArray, val pack: (ByteArray)->ByteArray)
    fun sources(pack: EnginePack.Pack, indexedOnly: Boolean = false): List<Source> {
        val out = mutableListOf<Source>()
        pack.entries.forEachIndexed { i,entry ->
            if (indexedOnly && (i !in pack.serialized || out.size >= 64)) return@forEachIndexed
            val name = entry.path
            if (!GameAgent.safe(name)) return@forEachIndexed
            fun add(label: String, bytes: ByteArray, verifiedTextAsset: Boolean, reassemble: (ByteArray)->ByteArray) {
                if (out.size >= 64 || bytes.size > 1048576) return
                val named = LanguageTable.candidate(label)
                if (!named && !(verifiedTextAsset && label.endsWith(".csv",true))) return
                // A verified TextAsset can have a neutral name. Require explicit
                // English and Korean columns before relaxing the filename filter.
                // Keep the BOM as U+FEFF in the UTF-8 draft and encode only the reviewed payload back.
                val charset = if (verifiedTextAsset) LanguageTable.textAssetCharset(bytes) else Charsets.UTF_8
                val draft = if (charset == Charsets.UTF_8) bytes else try {
                    charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().toByteArray()
                } catch (_: java.nio.charset.CharacterCodingException) {
                    return
                }
                if (draft.size > 1048576) return
                if (runCatching {
                    val text = LocalGameAdvisor.decode(draft)
                    (named || LanguageTable.fillsKorean(label,text)) && LanguageTable.parse(label,text).isNotEmpty()
                }.getOrDefault(false))
                    out += Source(label,draft) { replacement ->
                        val payload = if (charset == Charsets.UTF_8) replacement else {
                            val rendered = LocalGameAdvisor.decode(replacement)
                            require(rendered.startsWith('\uFEFF'))
                            rendered.toByteArray(charset)
                        }
                        pack.replace(i,reassemble(payload))
                    }
            }
            if (pack.kind.startsWith("Unity") && !name.endsWith(".resS",true))
                runCatching { UnityText.inspect(entry.bytes) }.getOrNull()?.forEach { text ->
                    add("$name/${text.name}",text.bytes,pack.kind == "Unity SerializedFile" || i in pack.serialized,text.replace)
                }
            if (!indexedOnly) add(name,entry.bytes,false) { it }
        }
        return out.filter { item -> out.count { it.name==item.name }==1 }
    }

    fun discovered(root: File, path: String, bytes: ByteArray): List<Source> {
        if (path.endsWith(".mo",true)) return GettextMo.source(root,path,bytes)
        if (!path.endsWith(".assets", true)) return sources(UnityBundle.read(root,path,bytes), indexedOnly = true)
        val pack = EnginePack.read(bytes)
        require(pack.kind == "Unity SerializedFile")
        return sources(pack)
    }

    fun unityTables(root: File, candidates: List<String>, check: () -> Unit): List<String> {
        val found = mutableListOf<String>()
        var remaining = ContentTransactions.maxSize.toLong()
        val (standalone, bundles) = candidates.distinct().partition { it.endsWith(".assets", true) }
        val groups = listOf(standalone.take(4), bundles.filter(UnityBundle::candidate).take(4))
            .filter { it.isNotEmpty() }
        val deferred = mutableListOf<String>()
        // A large unrelated serialized asset must not consume the entire scan
        // before a small dialogue bundle is inspected (or vice versa). Reserve a
        // share for each type, then spend unused budget on deferred candidates.
        fun scan(paths: List<String>, allowance: Long, mayDefer: Boolean) {
            var local = allowance
            for (path in paths) {
                check()
                try {
                    val file = ContentTransactions.target(root, path)
                    val size = file.length()
                    if (size !in 44L..remaining) continue
                    if (size > local) {
                        if (mayDefer) deferred += path
                        continue
                    }
                    // Charge the observed size even on parse/read failure; a
                    // growing file is still limited to these exact bytes.
                    local -= size
                    remaining -= size
                    val bytes = ContentTransactions.read(file, size.toInt())
                    if (discovered(root,path,bytes).isNotEmpty()) found += path
                } catch (cancel: java.util.concurrent.CancellationException) { throw cancel }
                catch (_: Exception) { continue }
            }
        }
        for ((index, group) in groups.withIndex()) {
            scan(group,remaining / (groups.size - index),true)
        }
        scan(deferred,remaining,false)
        return found
    }

    data class Preview(val edit: ContentTransactions.Edit, val lines: List<String>)
    fun generate(storage: File,path: String,original: ByteArray,source: Source,check: ()->Unit,
                 progress: (String)->Unit,translate: (String)->String): Preview {
        val text=LocalGameAdvisor.decode(source.data)
        val dir=File(storage,"packed-"+KoreanProperties.digest(path+"\u0000"+source.name+"\u0000"+ContentTransactions.hash(source.data)))
        require((dir.isDirectory || dir.mkdirs()) && !java.nio.file.Files.isSymbolicLink(dir.toPath()))
        val staging=File(dir,"table")
        require(staging.isDirectory || staging.mkdir())
        val filename = source.name.substringAfterLast('/')
        val leaf = if (LanguageTable.koreanCompanion(filename) != null) filename
            else "strings." + filename.substringAfterLast('.')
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
        val notice = if (LanguageTable.fillsKorean(leaf,text)) "한국어 빈칸만 채움 · 영어와 기존 번역 유지" else "미번역 행은 원문 유지"
        return Preview(ContentTransactions.Edit(path,original,packed),listOf("검토할 초안 ${result.ready} / ${result.total} · 실패 ${result.failed} · $notice")+changes)
    }
}
