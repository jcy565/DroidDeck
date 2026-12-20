package com.droiddeck.launcher.files

import java.io.File
import java.util.concurrent.CancellationException

/** Generates review projects only. GamePatchStore writes require separate, explicit approval. */
internal object KoreanBuild {
    private val request = Regex("""(한글화|한글\s*패치|한국어\s*패치|한패|한국어로\s*번역)""")
    private val action = Regex("""만들|만들어|제작|생성|진행|시작|해\s*(줘|주|봐)|이어""")
    private val skip = Regex("""하지|만들지|말고|말아|취소|제거|오류|복원|삭제|방법|가능|설명|어떻게|알려|없는|하지마|안\s*해""")
    private val korean = Regex("""(?i)(^|[/_.-])(ko|kor|korean|koKR)([/_.-]|$)""")
    private val english = Regex("""(?i)(^|[/_.-])(en|eng|english|enUS)([/_.-]|$)""")
    private val namedFile = Regex("""(?i)[^\s/]+\.(properties|json|xml|csv|tsv|ini)""")
    fun requested(question: String) = request.containsMatchIn(question) &&
        action.containsMatchIn(question) && !skip.containsMatchIn(question)

    fun projectFile(dir: File, root: File, path: String) =
        File(dir,"ko-" + KoreanProperties.digest(root.absolutePath + "/" + path))

    data class Table(val path: String, val count: Int, val applied: Boolean = false)
    data class Scan(
        val tables: List<Table>, val existing: List<String>, val details: String,
        val requiresSelection: Boolean = false,
        val koreanTextFound: Boolean = false,
        val incomplete: Boolean = false,
    )
    fun scan(root: File, question: String, backups: File? = null, check: () -> Unit): Scan {
        val result = FolderUsage.inspect(root,20000,check)
        val candidates = result.languages.filter(GameAgent::safe)
        fun mentions(name: String) = Regex(
            "(?<![A-Za-z0-9_./-])(?:\\./)?" + Regex.escape(name) + "(?![A-Za-z0-9_/-]|\\.[A-Za-z0-9_])",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(question)
        val specified = candidates.filter { '/' in it && mentions(it) }.ifEmpty {
            candidates.filter { mentions(it.substringAfterLast('/')) }
        }
        val named = namedFile.containsMatchIn(question) || specified.isNotEmpty()
        val existing = mutableListOf<String>()
        val tables = mutableListOf<Table>()
        var rejected = 0
        var koreanTextFound = false
        val files = (if (named) specified else candidates).sortedByDescending { english.containsMatchIn(it) }
        for (path in files.take(64)) {
            check()
            try {
                val file = GamePatchStore.source(root,path)
                require(file.length() in 1L..1048576L)
                val rows = LanguageTable.parse(path,LocalGameAdvisor.decode(GamePatchStore.readTarget(file)))
                if (backups != null && GamePatchStore.findMatchingBackup(root, path, backups) != null) {
                    tables += Table(path, rows.size, applied = true)
                } else if (korean.containsMatchIn(path) || rows.all { r -> r.source.any { it in '가'..'힣' } }) {
                    existing += path
                    if (rows.isNotEmpty() && rows.all { r -> r.source.any { it in '가'..'힣' } })
                        koreanTextFound = true
                }
                else tables += Table(path,rows.size)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { rejected++ }
        }
        val hints = result.engines.joinToString().ifEmpty { "식별 근거 부족" }
        val detail = "엔진 단서 · $hints\n검사한 파일 ${result.files}개 · 언어 표 ${tables.size}개 · 읽기 또는 형식 오류 ${rejected}개" +
            (if (result.partial || files.size > 64) " · 일부만 검색" else "") +
            (if (existing.isEmpty()) "" else "\n한국어 후보 · ${existing.take(3).joinToString()} · 게임 내 언어 설정을 먼저 확인하세요.")
        // Do not guess between paths with the same explicitly requested filename,
        // even if only one could be parsed. The caller can show the valid options.
        return Scan(tables, existing, detail, requiresSelection = named && specified.size > 1,
            koreanTextFound = koreanTextFound, incomplete = result.partial || files.size > 64)
    }

    // A bounded group of English tables from the same locale directory. Never merge projects.
    fun automaticSources(scan: Scan): List<Table> {
        if (scan.requiresSelection || scan.incomplete || scan.existing.isNotEmpty() ||
            scan.tables.any { it.applied }) return emptyList()
        val sources = scan.tables.filter { english.containsMatchIn(it.path) }
        if (sources.size == 1) return sources
        if (scan.tables.size == 1) return scan.tables
        if (sources.size !in 2..8 || sources.sumOf { it.count } > 512) return emptyList()
        val directory = sources.first().path.substringBeforeLast('/', "")
        if (directory.substringAfterLast('/').lowercase() !in setOf("en", "english", "enus") ||
            sources.any { it.path.substringBeforeLast('/', "") != directory }) return emptyList()
        return sources.sortedBy { it.path }
    }

    fun select(scan: Scan, infer: (String) -> String): Table? {
        if (scan.requiresSelection) return null
        val options = scan.tables.filterNot { it.applied }.take(12)
        if (options.isEmpty()) return null
        val ids = options.mapIndexed { i,t -> "${i+1}=${t.path} (${t.count})" }.joinToString("\n")
        val response = infer("Validated language files. Select one source using propose_translation.\n$ids")
        // The model may wrap a single object in a Markdown code fence. Never extract
        // a JSON substring from prose or accept more than one object.
        val body = response.trim().replace("\r\n","\n")
        val raw = if (body.startsWith("```json\n") && body.endsWith("\n```"))
            body.removePrefix("```json\n").removeSuffix("\n```") else body
        val call = runCatching { GameAgent.parse(raw,options.size) }.getOrNull()
        if (call?.tool != "propose_translation") return null
        return options[call.id-1]
    }

    data class Summary(val path: String, val total: Int, val ready: Int, val added: Int, val failed: Int, val reused: Int) {
        fun describe() = "$path · 검토할 초안 $ready / $total · 신규 $added (용어집·재사용 $reused) · 실패 $failed · 게임 파일 변경 없음"
    }

    fun draft(root: File, dir: File, path: String, check: () -> Unit,
                            trace: (String) -> Unit, translate: (String) -> String): Summary =
        draftWithContext(root, dir, path, check, trace) { source, _ -> translate(source) }

    @Synchronized fun draftWithContext(root: File, dir: File, path: String, check: () -> Unit,
                                       trace: (String) -> Unit, translate: (String, String) -> String): Summary {
        require(GameAgent.safe(path) && LanguageTable.candidate(path))
        val source = GamePatchStore.source(root,path)
        val original = GamePatchStore.readTarget(source)
        val text = LocalGameAdvisor.decode(original)
        val entries = LanguageTable.parse(path,text)
        val file = projectFile(dir,root,path)
        var project = if (file.exists()) file.inputStream().use { KoreanProperties.decode(it,path) }
            else KoreanProperties.Project(path,emptyMap())
        val review = KoreanDrafts.review(entries,project)
        val memory = KoreanDrafts.Memory(path)
        for (entry in entries) {
            review.ready[entry.key]?.let {
                memory.remember(entry.source, it.value)
                memory.term(entry, it.value)
            }
        }
        var failed = 0
        var consecutive = 0
        var added = 0
        var reused = 0
        for (pos in review.untranslated + review.changed + review.invalid) {
            check()
            val item = entries[pos]
            if (item.source.any { it in '가'..'힣' } || item.source.none { it.isLetter() }) continue
            val hash = KoreanProperties.digest(item.source)
            val hint = memory.suggest(item.source)
            trace("$path · 초안 ${review.ready.size + added} / ${entries.size} · ${item.key}")
            val value = try {
                val v = hint ?: KoreanAiTranslator.translate(item.source, {
                    val line = memory.line(entries, pos)
                    val output = translate(line.input, line.notes)
                    require(line.required.all { output.contains(it) })
                    if (line.required.isNotEmpty() && line.input.any { it in 'A'..'Z' || it in 'a'..'z' }) {
                        require(output.trim() != line.input)
                    }
                    output
                }).text
                LanguageTable.validateReplacement(path,item.source,v)
                require(v.any { it in '가'..'힣' })
                v
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                failed++
                if (++consecutive >= 3) break
                continue
            }
            check()
            require(GamePatchStore.readTarget(GamePatchStore.source(root,path)).contentEquals(original)) {
                "제작 중 원문이 변경됐습니다. 이전 초안은 보관했습니다."
            }
            val next = project.copy(rows = project.rows + (item.key to KoreanProperties.Translation(hash,value)))
            KoreanProperties.save(file,next)
            project = next
            memory.remember(item.source, value)
            consecutive = 0
            if (hint != null) reused++
            added++
        }
        check()
        if (added > 0) LanguageTable.render(text,project.copy(rows = KoreanDrafts.review(entries,project).ready))
        return Summary(path,entries.size,review.ready.size+added,added,failed,reused)
    }
}
