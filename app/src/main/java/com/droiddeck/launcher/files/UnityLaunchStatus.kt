package com.droiddeck.launcher.files

import java.io.File
import java.nio.ByteBuffer
import java.nio.file.StandardOpenOption.READ
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

/** Read a bounded local BepInEx log excerpt and return a fixed status, never raw game or log text. */
internal object UnityLaunchStatus {
    private const val MAX_BYTES = 128 * 1024
    private val startup = Regex("""^\[\s*(?:Message|Info)\s*:\s*BepInEx\s*]\s+BepInEx 5\.""", RegexOption.IGNORE_CASE)
    private val loading = Regex("""^\[\s*Info\s*:\s*BepInEx\s*]\s+Loading \[XUnity Auto Translator(?:\s|])""", RegexOption.IGNORE_CASE)
    // Exact completion message emitted after initialization in pinned XUnity 5.6.4:
    // https://github.com/bbepis/XUnity.AutoTranslator/blob/v5.6.4/src/XUnity.AutoTranslator.Plugin.Core/AutoTranslationPlugin.cs
    // This is not proof of translated text, working hooks, fonts or endpoint responses.
    private val initialized = Regex("""^\[\s*Info\s*:\s*XUnity\.AutoTranslator\s*]\s+Loaded XUnity\.AutoTranslator into Unity \[[0-9][A-Za-z0-9._-]{0,63}] game\.\s*$""")
    private val issue = Regex("""^\[\s*(?:Error|Fatal)\s*:\s*(?:XUnity\.AutoTranslator|XUnity Auto Translator)\s*]""", RegexOption.IGNORE_CASE)
    // BepInEx 5.4.23.2 Chainloader can reject the plugin before it starts logging.
    private const val plugin = """\[XUnity Auto Translator(?: [0-9]+(?:\.[0-9]+)*)?]"""
    private val loadFailure = Regex(
        """^\[\s*(?:Error|Fatal)\s*:\s*BepInEx\s*]\s+""" +
            """(?:Could not load $plugin because it (?:has missing dependencies|is incompatible with):|Error loading $plugin\s*:)""",
        RegexOption.IGNORE_CASE
    )
    private val skippedDependency = Regex(
        """^\[\s*Warning\s*:\s*BepInEx\s*]\s+Skipping $plugin because it has a dependency that was not loaded(?:\.|$)""",
        RegexOption.IGNORE_CASE
    )
    private val chainloader = Regex("""^\[\s*(?:Message|Info)\s*:\s*BepInEx\s*]\s+Chainloader startup complete\b""", RegexOption.IGNORE_CASE)

    enum class Result(val label: String) {
        NO_LOG("실행 기록이 아직 없어요. 게임을 한 번 켰다가 종료한 뒤 다시 확인해 보세요."),
        OLD_LOG("마지막 설치 또는 온라인 설정 변경보다 오래된 기록이에요. 게임을 한 번 켰다가 종료한 뒤 다시 확인해 보세요."),
        UNREADABLE("실행 기록을 읽을 수 없어요. [DD-XUNITY-LOG]"),
        LOADER_ONLY("로더 시작 기록은 있어요. 확인한 로그 구간에서 번역 도구 로딩은 찾지 못했어요."),
        NO_EVIDENCE("확인한 로그 구간에 로더 또는 번역 도구 기록이 없어요."),
        LOAD_ATTEMPT("번역 도구를 불러오려 한 기록이 있어요. 실제로 문구가 번역됐는지는 게임 화면에서 확인하세요."),
        INITIALIZED_LOG("번역 플러그인의 초기화 완료 기록이 있어요. 실제 한국어 표시와 온라인 번역 응답은 확인되지 않았어요."),
        TRANSLATOR_ERROR("번역 도구 오류가 실행 기록에 있어요. [DD-XUNITY-TRANSLATOR]"),
    }

    fun inspect(root: File, notBeforeMillis: Long? = null): Result = runCatching {
        if (root.absoluteFile != root.canonicalFile || !Files.isDirectory(root.toPath(), NOFOLLOW_LINKS)) {
            return Result.UNREADABLE
        }
        val parent = File(root, "BepInEx")
        val file = File(parent, "LogOutput.log")
        if (Files.isSymbolicLink(parent.toPath()) || Files.isSymbolicLink(file.toPath())) return Result.UNREADABLE
        if (!file.exists()) return Result.NO_LOG
        if (!Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS)) return Result.UNREADABLE
        if (notBeforeMillis != null &&
            Files.getLastModifiedTime(file.toPath(), NOFOLLOW_LINKS).toMillis() < notBeforeMillis
        ) return Result.OLD_LOG
        Files.newByteChannel(file.toPath(), READ, NOFOLLOW_LINKS).use { input ->
            val size = input.size()
            if (size <= 0) return Result.NO_LOG
            val offset = (size - MAX_BYTES).coerceAtLeast(0)
            val atBoundary = offset == 0L || run {
                val previous = ByteBuffer.allocate(1)
                input.position(offset - 1)
                check(input.read(previous) == 1)
                previous.get(0) == 10.toByte()
            }
            input.position(offset)
            val bytes = ByteBuffer.allocate((size - offset).toInt())
            while (bytes.hasRemaining()) check(input.read(bytes) > 0)
            val excerpt = bytes.array().toString(Charsets.UTF_8)
            classify(if (!atBoundary) excerpt.substringAfter('\n', "") else excerpt)
        }
    }.getOrDefault(Result.UNREADABLE)

    internal fun classify(log: String): Result {
        var loaded = false
        var initializedLog = false
        var hasError = false
        var loader = false
        for (line in log.lineSequence()) {
            when {
                startup.containsMatchIn(line) -> { loaded = false; initializedLog = false; hasError = false; loader = true }
                issue.containsMatchIn(line) || loadFailure.containsMatchIn(line) || skippedDependency.containsMatchIn(line) -> hasError = true
                initialized.matches(line) -> initializedLog = true
                loading.containsMatchIn(line) -> loaded = true
                chainloader.containsMatchIn(line) -> loader = true
            }
        }
        return when {
            hasError -> Result.TRANSLATOR_ERROR
            initializedLog -> Result.INITIALIZED_LOG
            loaded -> Result.LOAD_ATTEMPT
            loader -> Result.LOADER_ONLY
            else -> Result.NO_EVIDENCE
        }
    }
}
