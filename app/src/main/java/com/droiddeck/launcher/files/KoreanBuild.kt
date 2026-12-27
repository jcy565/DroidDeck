package com.droiddeck.launcher.files

import java.io.File
import com.droiddeck.launcher.session.AppEventLog
import java.util.concurrent.CancellationException

/** Generates review projects only. GamePatchStore writes require separate, explicit approval. */
internal object KoreanBuild {
    private val request = Regex("""(한글화|한글\s*패치|한국어\s*패치|한패|한국어로\s*번역)""")
    private val action = Regex("""만들|만들어|제작|생성|진행|시작|해\s*(줘|주|봐)|이어""")
    private val skip = Regex("""하지|만들지|말고|말아|취소|제거|오류|복원|삭제|방법|가능|설명|어떻게|알려|없는|하지마|안\s*해""")
    private val korean = Regex("""(?i)(^|[/_.-])(ko|kor|korean|koKR)([/_.-]|$)""")
    private val english = Regex("""(?i)(^|[/_.-])(en|eng|english|enUS)([/_.-]|$)""")
    private val namedFile = Regex("""(?i)[^\s/]+\.(properties|json|xml|csv|tsv|ini|po|mo)""")
    fun requested(question: String) = request.containsMatchIn(question) &&
        action.containsMatchIn(question) && !skip.containsMatchIn(question)

    fun projectFile(dir: File, root: File, path: String) =
        File(dir,"ko-" + KoreanProperties.digest(root.absolutePath + "/" + path))

    private val sampleName = Regex("""(?i)(?:^|[/_.-])(?:demos?|samples?|examples?|tests?|fixtures?)(?:[/_.-]|$)""")
    private val gameText = Regex("""(?i)(?:^|[/_.-])(?:dialogues?|dialogs?|menus?|quests?|subtitles?|speech|hud|ui)(?:[/_.-]|$)""")

    data class Table(val path: String, val count: Int, val applied: Boolean = false, val reference: String? = null,
                     val gameplay: Boolean = false, val exampleKeys: Boolean = false, val matched: Int = 0) {
        val tinyExport get() = count in 1..4 && path.substringAfterLast('/').equals("localizedText_en.json", true)
        val covered get() = reference != null && matched == count && count > 0
        val sample get() = count <= 4 && (sampleName.containsMatchIn(path) || exampleKeys)
    }

    // Path alone is insufficient. Preserve a lone candidate and never demote a backed-up file.
    private fun largerDialogue(tables: List<Table>) = tables.filter {
        it.gameplay && !it.sample && !it.applied && !it.covered &&
            english.containsMatchIn(it.path) && it.count >= 16
    }.maxByOrNull { it.count }

    private fun preferred(tables: List<Table>): List<Table> {
        if (tables.none { !it.sample && it.gameplay }) return tables
        val larger = largerDialogue(tables)
        return tables.filterNot {
            !it.applied && it.reference == null &&
                (it.sample || (larger != null && it.tinyExport && !it.gameplay))
        }
    }

    data class Scan(
        val tables: List<Table>, val existing: List<String>, val details: String,
        val requiresSelection: Boolean = false,
        val koreanTextFound: Boolean = false,
        val incomplete: Boolean = false,
        val unityTables: List<String> = emptyList(),
        val tools: UnityToolGuide? = null,
        val rejected: Int = 0,
        val fingerprints: Map<String,String> = emptyMap(),
        val installation: String? = null,
        val mixedUnity: Boolean = false,
        val gettextTables: List<String> = emptyList(),
        val candidateFiles: Int = tables.size + existing.size + rejected,
        val selectedFiles: Int = candidateFiles,
        val attemptedFiles: Int = selectedFiles,
        val namedOnly: Boolean = false,
    ) {
        /** Counts only observed loose rows; packed assets and uninspected candidates are not included. */
        fun scopeSummary(): String {
            val rows = tables.sumOf { it.count.toLong() }
            val sampleRows = tables.filter { it.sample }.sumOf { it.count.toLong() }
            return "일반 언어 후보 ${candidateFiles}개 중 검사 ${attemptedFiles}개 · 원문 표 ${tables.size}개 · 원문 항목 합계 ${rows}개" +
                (if (sampleRows > 0) " · 예제 항목 ${sampleRows}개 포함" else "") +
                (if (existing.isNotEmpty()) "\n한국어 후보 ${existing.size}개 (원문 합계 제외)" else "") +
                (if (namedOnly) "\n지정한 파일만 검사했어요. 나머지 후보는 검사하지 않았어요." else "") +
                (if (selectedFiles > attemptedFiles) "\n검사 한도 밖 후보 ${selectedFiles-attemptedFiles}개" else "") +
                (if (rejected > 0) "\n읽기 또는 형식 오류 ${rejected}개 · 자동 제작 대신 직접 검토하세요." else "") +
                (if (incomplete) "\n검색 범위 제한으로 전체 후보를 확인하지 못했어요." else "") +
                (if (unityTables.isNotEmpty() || gettextTables.isNotEmpty()) "\n별도 리소스: Unity ${unityTables.size}개 · GNU MO ${gettextTables.size}개 (항목 수는 별도 검토)" else "") +
                "\n확인한 항목 수이며 게임 전체 대사 수나 번역 완료율이 아니에요."
        }
        fun inspection(path: String): String? {
            val table = tables.find { it.path == path } ?: return null
            if (table.applied) return null
            if (table.tinyExport) {
                val larger = largerDialogue(tables)
                return "이 파일에서 ${table.count}개만 읽었어요. 게임 전체 분량은 알 수 없어요." +
                    (if (mixedUnity) " 이 초안에는 Unity 에셋이 포함되지 않아요. 닫은 뒤 추가 검사 결과를 확인하세요." else "") +
                    (if (larger != null) " 대사·메뉴 후보 ${larger.path}에서 ${larger.count}개를 읽었어요." else "")
            }
            if (mixedUnity) return "이 파일에서 ${table.count}개를 읽었어요. 이 초안에는 Unity 에셋이 포함되지 않아요. 닫은 뒤 추가 검사 결과를 확인하세요."
            return if (table.gameplay && !table.sample)
                "경로나 항목 이름이 대사·메뉴와 관련돼요. 이 파일에서 ${table.count}개를 읽었어요."
            else null
        }

        fun coverage(opened: Set<String>): String {
            val candidates = tables.filterNot { it.sample || it.covered || it.applied }
            val remaining = candidates.count { it.path !in opened }
            return "검색한 원문 후보 ${tables.size}개 · 아직 안 연 일반 후보 ${remaining}개" +
                (if (tables.any { it.covered }) " · 한국어 일치 ${tables.count { it.covered }}개" else "") +
                (if (tables.any { it.sample }) " · 예제 후보 ${tables.count { it.sample }}개" else "") +
                (if (incomplete || rejected > 0) " · 일부만 확인" else "")
        }
    }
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
        val fingerprints = mutableMapOf<String,String>()
        var rejected = 0
        var rejectedCsv = false
        var koreanTextFound = false
        val files = (if (named) specified else candidates).sortedWith(
            compareBy<String> { sampleName.containsMatchIn(it) }
                .thenByDescending { english.containsMatchIn(it) }
                .thenByDescending { gameText.containsMatchIn(it) })
        for (path in files.take(64)) {
            check()
            try {
                val file = GamePatchStore.source(root,path)
                require(file.length() in 1L..1048576L)
                val text = LocalGameAdvisor.decode(GamePatchStore.readTarget(file))
                val rows = LanguageTable.parse(path,text)
                fingerprints[path] = KoreanProperties.digest(text)
                if (backups != null && GamePatchStore.findMatchingBackup(root, path, backups) != null) {
                    tables += Table(path, rows.size, applied = true)
                } else if ((korean.containsMatchIn(path) || rows.all { r -> r.source.any { it in '가'..'힣' } }) &&
                    !(LanguageTable.fillsKorean(path,text) && rows.isNotEmpty())) {
                    existing += path
                    if (rows.isNotEmpty() && rows.all { r -> r.source.any { it in '가'..'힣' } })
                        koreanTextFound = true
                }
                else tables += Table(path,rows.size, gameplay = gameText.containsMatchIn(path) ||
                    rows.take(32).count { gameText.containsMatchIn(it.key) } >= 2,
                    exampleKeys = rows.size in 1..4 && rows.all { sampleName.containsMatchIn(it.key) })
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                rejected++
                if (path.endsWith(".csv",true)) rejectedCsv = true
            }
        }
        tables.sortWith(compareBy<Table> { it.sample }.thenByDescending { it.gameplay })
        if (!named && !result.partial && files.size <= 64 && rejected == 0) {
            // An exact sibling is evidence for its own source only. Never pair by basename alone.
            for ((index, source) in tables.withIndex()) {
                if (source.applied) continue
                val sibling = LanguageTable.koreanCompanion(source.path) ?: continue
                if (sibling !in existing) continue
                check()
                val seeded = reference(root, source.path, sibling, KoreanProperties.Project(source.path, emptyMap()))
                if (seeded.rows.isNotEmpty())
                    tables[index] = source.copy(reference = sibling, matched = seeded.rows.size)
            }
            tables.sortByDescending { it.reference != null && !it.covered }
            if (tables.any { it.reference != null && !it.covered }) koreanTextFound = false
        }
        // A sizable loose UI table does not prove that the dialogue inside Unity
        // assets is translated. Scope additional discovery to one observed player
        // data root, with the same bounded packed parser and independent review.
        val mixedRoot = (tables.map { it.path } + existing).asSequence().filter {
            it.substringBefore('/') in result.unityAssetRoots &&
                it.substringAfter('/').startsWith("StreamingAssets/",true)
        }.map { it.substringBefore('/') }.distinct().toList().singleOrNull()
        val mixed = !named && !result.partial && files.size <= 64 && result.engines == setOf("Unity") &&
            mixedRoot != null
        val noLoose = !named && tables.isEmpty() && existing.isEmpty()
        val unity = when {
            mixed -> PackedLanguage.unityTables(root, result.assets.filter {
                it.substringBefore('/') == requireNotNull(mixedRoot)
            }, check)
            noLoose -> PackedLanguage.unityTables(root, result.assets, check)
            else -> emptyList()
        }
        val moCandidates = if (named) result.gettextAssets.filter { mentions(it) || mentions(it.substringAfterLast('/')) } else result.gettextAssets
        val gettext = GettextMo.find(root,moCandidates,check)
        val tools = if ((noLoose || mixed) && unity.isEmpty() && gettext.isEmpty() && files.size <= 64)
            try { HanpaTools.fallback(root, result) } catch (_: java.io.IOException) { null }
            catch (_: SecurityException) { null }
        else null
        val hints = result.engines.joinToString().ifEmpty { "식별 근거 부족" }
        val detail = "엔진 단서 · $hints\n검사한 파일 ${result.files}개 · 언어 표 ${tables.size}개 · 읽기 또는 형식 오류 ${rejected}개" +
            (if (result.partial || files.size > 64) " · 일부만 검색" else "") +
            (if (rejectedCsv) "\n" + LanguageTable.unityProblem else "") +
            (if (gettext.isNotEmpty()) "\nGNU MO 언어 카탈로그 ${gettext.size}개 · 실제 게임 내 표시 미확인" else "") +
            (if (tables.any { it.path.endsWith(".po",true) }) "\nPO는 기존 한국어 UTF-8 원본 카탈로그의 빈 단수 번역만 채워요. 게임이 PO를 직접 읽는지 또는 MO 변환이 필요한지는 미확인." else "") +
            (if (existing.isEmpty()) "" else "\n한국어 후보 · ${existing.take(3).joinToString()} · 게임 내 언어 설정을 먼저 확인하세요.")
        // Do not guess between paths with the same explicitly requested filename,
        // even if only one could be parsed. The caller can show the valid options.
        return Scan(tables, existing, detail, requiresSelection = named && specified.size > 1,
            koreanTextFound = koreanTextFound, incomplete = result.partial || files.size > 64, unityTables = unity, tools = tools, rejected = rejected, fingerprints = fingerprints, installation = root.canonicalPath, mixedUnity = mixed, gettextTables = gettext,
            candidateFiles = candidates.size, selectedFiles = files.size, attemptedFiles = minOf(files.size,64), namedOnly = named)
    }

    const val STALE = "원문 후보가 변경됐어요. 목록을 다시 확인하세요."

    // A retained result is not authority to review a replacement file at the same path.
    fun reviewedText(root: File, scan: Scan, path: String): String {
        require(scan.installation == root.canonicalPath) { STALE }
        val table = requireNotNull(scan.tables.singleOrNull { it.path == path }) { STALE }
        fun read(name: String): String {
            val text = LocalGameAdvisor.decode(GamePatchStore.readTarget(GamePatchStore.source(root,name)))
            require(scan.fingerprints[name] == KoreanProperties.digest(text)) { STALE }
            return text
        }
        table.reference?.let { read(it) }
        return read(path)
    }

    // A bounded group of English tables from the same locale directory. Never merge projects.
    fun automaticSources(scan: Scan): List<Table> {
        if (scan.requiresSelection || scan.incomplete || scan.rejected > 0 ||
            scan.tables.any { it.applied }) return emptyList()
        val sources = preferred(scan.tables).filter { !it.covered && english.containsMatchIn(it.path) }
        if (scan.existing.any { path -> scan.tables.none { it.reference == path } }) return emptyList()
        if (scan.tables.any { it.covered } && sources.isEmpty()) return emptyList()
        if (sources.size == 1) return sources
        if (scan.tables.size == 1) return scan.tables
        // Without a confirmed source locale, keep the ranked list for manual review.
        if (sources.size !in 2..8 || sources.sumOf { it.count } > 512) return emptyList()
        val directory = sources.first().path.substringBeforeLast('/', "")
        if (directory.substringAfterLast('/').lowercase() !in setOf("en", "english", "enus") ||
            sources.any { it.path.substringBeforeLast('/', "") != directory }) return emptyList()
        return sources.sortedBy { it.path }
    }

    fun select(scan: Scan, infer: (String) -> String): Table? {
        if (scan.requiresSelection) return null
        val options = preferred(scan.tables).filterNot { it.applied || it.covered }.take(12)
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

    data class Summary(val path: String, val total: Int, val ready: Int, val added: Int, val failed: Int, val reused: Int,
                       val firstFailure: AppEventLog.Hint? = null) {
        fun failureReport(): String? = firstFailure?.let { hint ->
            val result = if (ready > 0) AppEventLog.Result.PARTIAL else AppEventLog.Result.FAILED
            val code = AppEventLog.errorCode(AppEventLog.Work.PATCH, AppEventLog.Step.TRANSLATE, result, hint)
            "번역 첫 실패 [$code] · ${hint.title}"
        }
        fun describe() = "$path · 검토할 초안 $ready / $total · 신규 $added (용어집·재사용 $reused) · 실패 $failed · 게임 파일 변경 없음" +
            failureReport()?.let { "\n$it" }.orEmpty()
    }

    private fun reference(root: File, path: String, sibling: String, project: KoreanProperties.Project): KoreanProperties.Project {
        fun read(name: String) = LocalGameAdvisor.decode(GamePatchStore.readTarget(GamePatchStore.source(root, name)))
        return KoreanDrafts.fillReference(read(path), project, sibling, read(sibling))
    }

    fun draft(root: File, dir: File, path: String, check: () -> Unit,
              trace: (String) -> Unit, translate: (String) -> String) =
        draft(root, dir, Table(path, 0), check, trace, translate)

    fun draft(root: File, dir: File, table: Table, check: () -> Unit,
              trace: (String) -> Unit, translate: (String) -> String): Summary =
        draftFromScan(root,dir,null,table,check,trace,translate)

    fun draftFromScan(root: File, dir: File, scan: Scan?, table: Table, check: () -> Unit,
                      trace: (String) -> Unit, translate: ((String) -> String)?): Summary =
        draftWithCounts(root, dir, scan, table, check, trace, translate) { _, _ -> }

    fun draftWithCounts(root: File, dir: File, scan: Scan?, table: Table, check: () -> Unit,
                        trace: (String) -> Unit, translate: ((String) -> String)?,
                        counts: (ready: Int, failed: Int) -> Unit): Summary {
        if (scan != null) require(root.canonicalPath == scan.installation && table in scan.tables && !table.applied)
        val path = table.path
        require(GameAgent.safe(path) && LanguageTable.candidate(path))
        val source = GamePatchStore.source(root,path)
        val original = GamePatchStore.readTarget(source)
        val text = LocalGameAdvisor.decode(original)
        if (scan != null) require(scan.fingerprints[path] == KoreanProperties.digest(text))
        val entries = LanguageTable.parse(path,text)
        val file = projectFile(dir,root,path)
        var project = if (file.exists()) file.inputStream().use { KoreanProperties.decode(it,path) }
            else KoreanProperties.Project(path,emptyMap())
        val initial = project
        val prior = project.rows.size
        table.reference?.let { sibling ->
            check()
            val korean = LocalGameAdvisor.decode(GamePatchStore.readTarget(GamePatchStore.source(root,sibling)))
            if (scan != null) require(scan.fingerprints[sibling] == KoreanProperties.digest(korean))
            project = KoreanDrafts.fillReference(text,project,sibling,korean)
            if (project.rows.size > prior) {
                check()
                require(GamePatchStore.readTarget(GamePatchStore.source(root,path)).contentEquals(original))
                KoreanProperties.saveCurrent(file,initial,project)
            }
        }
        val imported = project.rows.size - prior
        val review = KoreanDrafts.review(entries,project)
        val memory = KoreanDrafts.Memory(path)
        for ((index, entry) in entries.withIndex()) {
            review.ready[entry.key]?.let {
                memory.remember(entry.source, it.value, memory.sense(entries,index))
                memory.term(entry, it.value)
            }
        }
        var failed = 0
        var firstFailure: AppEventLog.Hint? = null
        var consecutive = 0
        var added = 0
        var reused = 0
        counts(review.ready.size, 0)
        for (pos in review.untranslated + review.changed + review.invalid) {
            check()
            val item = entries[pos]
            if (!KoreanDrafts.automaticSource(item.source)) continue
            val hash = KoreanProperties.digest(item.source)
            val line = memory.line(entries, pos)
            val sense = memory.sense(entries,pos)
            val hint = memory.suggest(item.source,sense) ?: line.suggestion
            // Exact references and local glossary hits never require a loaded model.
            if (hint == null && translate == null) continue
            trace("$path · 초안 ${review.ready.size + added} / ${entries.size} · ${item.key}")
            val value = try {
                val v = hint ?: KoreanAiTranslator.translateLocal(item.source, { part ->
                    check()
                    val input = if (part == item.source) line.input else part
                    val output = requireNotNull(translate)(input)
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
            catch (e: Exception) {
                val hint = AppEventLog.hint(e).takeUnless { it == AppEventLog.Hint.UNKNOWN } ?: AppEventLog.Hint.NO_DRAFT
                if (firstFailure == null) firstFailure = hint
                failed++
                counts(review.ready.size + added, failed)
                if (KoreanAiTranslator.blocksBatch(hint) || ++consecutive >= 3) break
                continue
            } catch (_: OutOfMemoryError) {
                if (firstFailure == null) firstFailure = AppEventLog.Hint.MEMORY
                failed++
                counts(review.ready.size + added, failed)
                break
            }
            check()
            require(GamePatchStore.readTarget(GamePatchStore.source(root,path)).contentEquals(original)) {
                "제작 중 원문이 변경됐습니다. 이전 초안은 보관했습니다."
            }
            val next = project.copy(rows = project.rows + (item.key to KoreanProperties.Translation(hash,value)))
            KoreanProperties.saveCurrent(file,project,next)
            project = next
            if (line.suggestion == null) memory.remember(item.source, value, sense)
            // Learn terminology only after validation and durable save, so the same batch
            // uses the same bounded current-project vocabulary as a resumed batch.
            memory.term(item,value)
            consecutive = 0
            if (hint != null) reused++
            added++
            counts(review.ready.size + added, failed)
        }
        check()
        if (added > 0) LanguageTable.render(text,project.copy(rows = KoreanDrafts.review(entries,project).ready))
        return Summary(path,entries.size,review.ready.size+added,added+imported,failed,reused+imported,firstFailure)
    }
}
