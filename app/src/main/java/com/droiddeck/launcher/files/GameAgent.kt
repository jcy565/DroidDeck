package com.droiddeck.launcher.files

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

internal object GameAgent {
    data class Result(val text: String, val review: String? = null, val path: String? = null, val fps: Int? = null)
    data class Call(val tool: String, val id: Int)
    private val sensitive = Regex("save|userdata|profile|credential|secret|token|auth|account|license|password|cookie|private|anti.?cheat|multiplayer|login|api.?key|session|registry|keychain", RegexOption.IGNORE_CASE)
    private val archives = setOf("zip", "jar", "pak", "ucas", "utoc", "bundle", "assets")
    private val formats = archives + setOf("ini", "cfg", "json", "csv", "xml", "properties", "log")
    private val tools = setOf("inspect_runtime_config", "propose_fps_limit", "restore_fps_limit", "list_files", "identify_engine", "read_text", "read_log", "inspect_archive_metadata",
        "propose_config_patch", "propose_data_mod", "propose_translation", "restore_transaction")
    private val schema = Regex("""\{\s*"tool"\s*:\s*"([a-z_]+)"\s*,\s*"id"\s*:\s*(0|[1-9][0-9]{0,3})\s*}""")
    fun parse(raw: String, count: Int): Call {
        val m = requireNotNull(schema.matchEntire(raw.trim()))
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

    private fun inspect(root: File, path: String): String {
        val file = File(root, path)
        require(safe(path) && file.canonicalFile == File(root.canonicalFile, path))
        require(Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS))
        return Files.newInputStream(file.toPath(), NOFOLLOW_LINKS).use { stream ->
            val head = ByteArray(8)
            val n = stream.read(head)
            val magic = if (n > 0) String(head, 0, n, Charsets.US_ASCII) else ""
            when {
                magic.startsWith("UnityFS") -> "UnityFS · 탐지만 지원"
                magic.startsWith("PK\u0003\u0004") -> "ZIP/JAR · 헤더 확인, 압축 해제 및 수정 안 함"
                else -> "확장자 ${file.extension} · 형식 미확인, 추출 및 수정 안 함"
            } + " · ${file.length()} bytes"
        }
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
                path.substringAfterLast('.').lowercase() !in archives -> 2
                else -> 1
            }
        }
        paths.sortByDescending { scores.getValue(it) }
        val listed = mutableListOf<String>()
        var chars = 0
        for (p in paths.take(16)) {
            if (chars + p.length + 4 > 800) break
            listed += p
            chars += p.length + 4
        }
        val inventory = listed.mapIndexed { i, p -> "${i+1}=$p" }.joinToString("\n")
        val status = if (root == null) "일반 대화" else "설치 폴더 방문 $visited · 후보 ${paths.size} · 상위 ${listed.size}개 $failure" +
            if (visited >= 20000) " (검색 제한)" else ""
        trace(status)
        fun reply(reason: String): Result {
            checkpoint()
            val answer = answerOnly?.invoke("$status\n${context.take(1600)}")?.trim().orEmpty()
            checkpoint()
            val prose = answer.takeIf { it.isNotBlank() && !it.contains("\"tool\"") && !it.startsWith("{") }
            return Result(listOfNotNull(reason.ifBlank { null }, prose).joinToString("\n").ifBlank {
                "일반 답변을 만들지 못했습니다. 변경된 파일은 없습니다."
            })
        }
        if (listed.isEmpty() && answerOnly != null) return reply("")
        val seen = mutableSetOf<Call>()
        var evidence = ""
        var bad = false
        repeat(5) { turn ->
            checkpoint()
            val raw = infer("${context.take(120)}\n$status\n$evidence\n${inventory.take(800)}\n${context.takeLast(440)}").trim()
            checkpoint()
            if (!raw.startsWith("{") && !raw.startsWith("```") && !raw.contains("\"tool\""))
                return Result(raw.ifBlank { "빈 응답입니다. 다시 시도하세요." })
            val call = runCatching { parse(raw, listed.size) }.getOrNull()
            if (call == null) {
                if (bad) return reply("도구 형식 오류로 실행하지 않았습니다. $status")
                bad = true
                evidence = "Invalid tool JSON. Answer in Korean prose or follow the exact schema."
                return@repeat
            }
            if (call in seen && answerOnly != null && turn < 4) return reply("동일한 도구 호출이 반복되어 중지했습니다.")
            if (!seen.add(call) || turn == 4) return Result("반복 또는 호출 한도에 도달해 중지했습니다. $status")
            val path = listed.getOrNull(call.id - 1)
            val ext = path?.substringAfterLast('.')?.lowercase()
            val result = when (call.tool) {
                "inspect_runtime_config" -> runtime?.invoke() ?: "게임 환경 없음"
                "propose_fps_limit","restore_fps_limit" -> {
                    require(runtime != null && root != null) { "게임 상세에서 요청하세요." }
                    return Result("게임 실행 FPS 제한 · 실측 성능과 다를 수 있습니다.",call.tool,
                        fps = call.id.takeIf { it > 0 })
                }
                "list_files" -> inventory.ifEmpty { status }
                "identify_engine" -> hints.joinToString().ifEmpty { "엔진 근거 없음" }
                else -> {
                    requireNotNull(path)
                    requireNotNull(root)
                    if (call.tool == "inspect_archive_metadata") {
                        require(ext in archives)
                        inspect(root, path)
                    } else {
                        val file = GamePatchStore.source(root, path)
                        when (call.tool) {
                            "read_text", "read_log" -> {
                                require((ext == "log") == (call.tool == "read_log"))
                                val text = if (ext == "log") RecentGameLog.read(file) else LocalGameAdvisor.decode(GamePatchStore.readTarget(file))
                                allowContent(text)
                                if (ext == "log") text.takeLast(700) else text.take(700)
                            }
                            else -> {
                                require(when (call.tool) {
                                    "propose_translation" -> ext in setOf("properties","json","csv","xml")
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
