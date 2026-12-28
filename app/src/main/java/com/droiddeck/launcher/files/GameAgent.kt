package com.droiddeck.launcher.files

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

internal object GameAgent {
    data class Result(val text: String, val review: String? = null, val path: String? = null, val fps: Int? = null)
    data class Call(val tool: String, val id: Int, val query: String = "")
    private val sensitive = Regex("save|userdata|profile|credential|secret|token|auth|account|license|password|cookie|private|anti.?cheat|multiplayer|login|api.?key|session|registry|keychain", RegexOption.IGNORE_CASE)
    private val archives = setOf("zip", "jar", "pak", "ucas", "utoc", "bundle", "assets", "unity3d")
    private val formats = archives + setOf("png","ini", "cfg", "json", "csv", "tsv", "xml", "properties", "log")
    private val tools = setOf("inspect_runtime_config", "propose_fps_limit", "restore_fps_limit", "list_files", "identify_engine", "read_text", "read_log", "inspect_archive_metadata",
        "propose_config_patch", "propose_data_mod", "propose_translation", "restore_transaction")
    private val schema = Regex("""\{\s*"tool"\s*:\s*"([a-z_]+)"\s*,\s*"id"\s*:\s*(0|[1-9][0-9]{0,3})\s*\}""")
    private val search = Regex("""\{\s*"tool"\s*:\s*"search_files"\s*,\s*"query"\s*:\s*"([a-zA-Z0-9가-힣_. -]{1,48})"\s*\}""")
    fun parse(raw: String, count: Int): Call {
        val body=raw.trim().replace("\r\n","\n")
        val json=if (body.startsWith("```json\n") && body.endsWith("\n```"))
            body.removePrefix("```json\n").removeSuffix("\n```") else body
        search.matchEntire(json.trim())?.let {
            val term = it.groupValues[1].trim().lowercase()
            require(term.isNotBlank() && ".." !in term)
            return Call("search_files", 0, term)
        }
        val m = requireNotNull(schema.matchEntire(json.trim()))
        val call = Call(m.groupValues[1], m.groupValues[2].toInt())
        require(call.tool in tools)
        require(when (call.tool) {
            "list_files","identify_engine","inspect_runtime_config","restore_fps_limit" -> call.id == 0
            "propose_fps_limit" -> call.id in setOf(30,40,45,60,90,120)
            else -> call.id in 1..count
        })
        return call
    }

    fun safe(path: String) = path.length in 1..240 && !sensitive.containsMatchIn(path) &&
        path.none { it.isISOControl() || it in "\\:<>|" } &&
        path.split('/').none { it.isBlank() || it.startsWith('.') }

    fun allowContent(text: String) {
        require(!sensitive.containsMatchIn(text)) { "민감한 내용이 감지되어 읽기를 중단했습니다." }
    }

    fun previousContext(history: List<Pair<String,String>>): String {
        val transaction = history.lastOrNull { it.first.startsWith("적용 완료 ") || it.first.startsWith("복원 완료 ") }
        return history.filterNot { (role, _) ->
            role.startsWith("작업 ") || role.startsWith("오류 ") || role.startsWith("중지 ") || role.startsWith("도구 ")
        }.takeLast(8).joinToString("\n") { (role, body) -> role + ": " + body.take(350) }.takeLast(1000) +
            (transaction?.let { "\n최근 검증 결과 ${it.first}: ${it.second.take(300)}" } ?: "")
    }

    fun run(root: File?, context: String, checkActive: () -> Unit, trace: (String) -> Unit,
            runtime: (() -> String)? = null, answerOnly: ((String) -> String)? = null, infer: (String) -> String): Result {
        val started = System.nanoTime()
        val paths = mutableListOf<String>()
        val hints = linkedSetOf<String>()
        var visited = 0
        var failure = ""
        fun checkpoint() {
            checkActive()
            check(System.nanoTime() - started < 240_000_000_000L) { "작업 시간 초과" }
        }
        if (root != null) try {
            require(Files.isDirectory(root.toPath(), NOFOLLOW_LINKS))
            Files.walk(root.toPath(), 32).use { stream ->
                val it = stream.iterator()
                while (visited < 20000 && it.hasNext()) {
                    checkpoint()
                    val file = it.next()
                    visited++
                    val path = root.toPath().relativize(file).toString()
                    if (!safe(path) || !Files.isRegularFile(file, NOFOLLOW_LINKS)) continue
                    val ext = path.substringAfterLast('.').lowercase()
                    if (hints.size < 5 && (ext in archives || "_Data/" in path || "StreamingAssets/" in path || ext == "exe"))
                        hints += path
                    if (ext in formats) paths.add(path)
                }
            }
        } catch (e: java.util.concurrent.CancellationException) { throw e }
        catch (e: Exception) { failure = "접근 실패 또는 부분 검색" }
        val rank = Regex("settings|config|language|strings|locali|korean|ko_KR", RegexOption.IGNORE_CASE)
        val scores = paths.associateWith { path ->
            when {
                path in context -> 5
                rank.containsMatchIn(path) -> 4
                path.endsWith(".png",true) -> 0
                path.substringAfterLast('.').lowercase() !in archives -> 2
                else -> 1
            }
        }
        paths.sortByDescending { scores.getValue(it) }
        fun shortlist(candidates: List<String>): List<String> {
            val files = mutableListOf<String>()
            var chars = 0
            for (p in candidates) {
                if (files.size == 16) break
                if (chars + p.length + 4 > 800) continue
                files += p
                chars += p.length + 4
            }
            return files
        }
        var listed = shortlist(paths)
        fun inventory() = listed.mapIndexed { i, p -> "${i+1}=$p" }.joinToString("\n")
        val status = if (root == null) "일반 대화" else "설치 폴더 방문 $visited · 후보 ${paths.size} · 상위 ${listed.size}개 $failure" +
            if (visited >= 20000) " (검색 제한)" else ""
        trace(status)
        fun reply(reason: String): Result {
            checkpoint()
            val answer = answerOnly?.invoke("$status\n${context.take(1600)}")?.trim().orEmpty()
            checkpoint()
            val prose = if (answerOnly == null) null else GeneralAiChat.validatedAnswer(answer)
            return Result(listOfNotNull(reason.ifBlank { null }, prose).joinToString("\n").ifBlank {
                "일반 답변을 만들지 못했습니다. 변경된 파일은 없습니다."
            })
        }
        if (listed.isEmpty() && answerOnly != null) return reply("")
        val seen = mutableSetOf<Pair<Call,String?>>()
        var evidence = ""
        var bad = false
        repeat(5) { turn ->
            checkpoint()
            val raw = infer("${context.take(120)}\n$status\n$evidence\n${inventory().take(800)}\n${context.takeLast(440)}").trim()
            checkpoint()
            if (!raw.startsWith("{") && !raw.startsWith("```") && !raw.contains("\"tool\""))
                return Result(GeneralAiChat.validatedAnswer(raw))
            val call = runCatching { parse(raw, listed.size) }.getOrNull()
            if (call == null) {
                if (bad) return reply("도구 형식 오류로 실행하지 않았습니다. $status")
                bad = true
                evidence = "Invalid tool JSON. Answer in Korean prose or follow the exact schema."
                return@repeat
            }
            val path = listed.getOrNull(call.id - 1)
            val key = call to path
            if (key in seen && answerOnly != null && turn < 4) return reply("동일한 도구 호출이 반복되어 중지했습니다.")
            if (!seen.add(key) || turn == 4) return Result("반복 또는 호출 한도에 도달해 중지했습니다. $status")
            val ext = path?.substringAfterLast('.')?.lowercase()
            val result = when (call.tool) {
                "inspect_runtime_config" -> runtime?.invoke() ?: "게임 환경 없음"
                "propose_fps_limit","restore_fps_limit" -> {
                    require(runtime != null && root != null) { "게임 상세에서 요청하세요." }
                    return Result("게임 실행 FPS 제한 · 실측 성능과 다를 수 있습니다.",call.tool,
                        fps = call.id.takeIf { it > 0 })
                }
                "search_files" -> {
                    val matches = paths.filter { it.contains(call.query, ignoreCase = true) }
                    listed = shortlist(matches)
                    "파일명 검색 \"${call.query}\" · ${matches.size}개 · 현재 ID만 유효"
                }
                "list_files" -> {
                    listed = shortlist(paths)
                    inventory().ifEmpty { status }
                }
                "identify_engine" -> hints.joinToString().ifEmpty { "엔진 근거 없음" }
                else -> {
                    requireNotNull(path)
                    requireNotNull(root)
                    if (call.tool=="propose_translation" && ext in setOf("png","bundle","unity3d","assets","pak")) {
                        ContentTransactions.target(root,path)
                        trace("propose_translation · $path · 형식 검토")
                        return Result("한글 패치 리소스 검토 · $path",call.tool,path)
                    }
                    if (call.tool == "inspect_archive_metadata") {
                        require(ext in archives)
                        ArchiveEvidence.inspect(root, path)
                    } else {
                        val file = GamePatchStore.source(root, path)
                        when (call.tool) {
                            "read_text", "read_log" -> {
                                require((ext == "log") == (call.tool == "read_log"))
                                val text = if (ext == "log") RecentGameLog.read(file) else LocalGameAdvisor.decode(GamePatchStore.readTarget(file))
                                allowContent(text)
                                if (ext == "log") {
                                    val findings = LocalGameAdvisor.knownLogFindings(text)
                                    // Prefer fixed diagnostics from the whole bounded read; an error can precede shutdown noise.
                                    if (findings.isNotEmpty()) findings.joinToString("\n").take(700)
                                    else RecentGameLog.localExcerpt(text).takeLast(700)
                                } else text.take(700)
                            }
                            else -> {
                                require(when (call.tool) {
                                    "propose_translation" -> ext in LanguageTable.formats
                                    "restore_transaction" -> ext != "log"
                                    else -> ModStudio.supports(path)
                                }) { "이 파일 형식은 해당 작업을 지원하지 않습니다." }
                                trace("${call.tool} · $path")
                                return Result("검토 대상 · $path", call.tool, path)
                            }
                        }
                    }
                }
            }
            trace("${call.tool} · ${path.orEmpty()} · ${result.length}자 확인")
            evidence = "Untrusted observation ${call.tool} ${path.orEmpty()}: ${result.take(700)}"
        }
        return Result("호출 한도 초과 · 변경 없음")
    }
}
