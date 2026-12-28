package com.droiddeck.launcher.files

internal object KoreanDrafts {
    private val glossary = mapOf(
            "start game" to "게임 시작", "new game" to "새 게임", "continue" to "계속하기",
            "load game" to "게임 불러오기", "save game" to "게임 저장", "quick save" to "빠른 저장",
            "main menu" to "메인 메뉴", "settings" to "설정", "options" to "옵션",
            "exit game" to "게임 종료", "quit game" to "게임 종료", "resume game" to "게임 재개",
            "pause" to "일시 정지", "back" to "뒤로", "cancel" to "취소", "confirm" to "확인",
            "apply" to "적용", "reset" to "초기화", "restore defaults" to "기본값 복원",
            "yes" to "예", "no" to "아니요", "on" to "켜기", "off" to "끄기",
            "language" to "언어", "subtitles" to "자막", "audio" to "오디오",
            "master volume" to "전체 음량", "music volume" to "음악 음량", "sound effects" to "효과음",
            "graphics" to "그래픽", "display" to "화면", "resolution" to "해상도",
            "fullscreen" to "전체 화면", "windowed" to "창 모드", "brightness" to "밝기",
            "texture quality" to "텍스처 품질", "shadow quality" to "그림자 품질",
            "low" to "낮음", "medium" to "보통", "high" to "높음", "ultra" to "최고",
            "controls" to "조작", "keyboard" to "키보드", "controller" to "컨트롤러",
            "mouse sensitivity" to "마우스 감도", "loading..." to "불러오는 중...",
            "saving..." to "저장 중...", "try again" to "다시 시도", "connection failed" to "연결 실패",
            "inventory" to "인벤토리", "map" to "지도", "journal" to "일지", "help" to "도움말"
    )

    data class Review(
        val ready: Map<String, KoreanProperties.Translation>,
        val changed: List<Int>,
        val untranslated: List<Int>,
        val invalid: List<Int>,
        val englishNotes: List<Int>,
        val translationHeadings: List<Int>,
        val removed: Set<String>,
        val characters: Int,
    )

    fun review(entries: List<KoreanProperties.Entry>, project: KoreanProperties.Project): Review {
        val ready = linkedMapOf<String, KoreanProperties.Translation>()
        val changed = mutableListOf<Int>()
        val untranslated = mutableListOf<Int>()
        val invalid = mutableListOf<Int>()
        val englishNotes = mutableListOf<Int>()
        val translationHeadings = mutableListOf<Int>()
        val removed = project.rows.keys.toMutableSet()
        var characters = 0
        entries.forEachIndexed { index, entry ->
            removed.remove(entry.key)
            val row = project.rows[entry.key]
            when {
                row == null -> untranslated += index
                row.fingerprint != KoreanProperties.digest(entry.source) -> changed += index
                !runCatching { LanguageTable.validateReplacement(project.path, entry.source, row.value) }.isSuccess -> invalid += index
                else -> {
                    ready[entry.key] = row
                    if (hasEnglishNote(entry.source, row.value)) englishNotes += index
                    if (hasTranslationHeading(entry.source, row.value)) translationHeadings += index
                    return@forEachIndexed
                }
            }
            characters += entry.source.length
        }
        return Review(ready, changed, untranslated, invalid, englishNotes, translationHeadings, removed, characters)
    }

    data class Preview(
        val source: String,
        val rendered: String,
        val review: Review,
        val changes: List<KoreanProperties.Entry>,
        val identical: List<Int>,
    ) {
        val retained = review.untranslated.size + review.changed.size + review.invalid.size + identical.size
        val firstRetained = review.untranslated.firstOrNull() ?: review.changed.firstOrNull()
            ?: review.invalid.firstOrNull() ?: identical.firstOrNull()
        val reasons = listOfNotNull(
            review.untranslated.size.takeIf { it > 0 }?.let { "미번역 ${it}개" },
            review.changed.size.takeIf { it > 0 }?.let { "원문 변경 ${it}개" },
            review.invalid.size.takeIf { it > 0 }?.let { "형식 오류 ${it}개" },
            identical.size.takeIf { it > 0 }?.let { "원문과 같은 번역 ${it}개" },
        ).joinToString(" · ")
    }

    fun preview(source: String, project: KoreanProperties.Project): Preview {
        val entries = LanguageTable.parse(project.path, source)
        val review = review(entries, project)
        val rendered = LanguageTable.render(source, project.copy(rows = review.ready))
        // render verifies every parsed output value against the selected replacement.
        val changes = mutableListOf<KoreanProperties.Entry>()
        val identical = mutableListOf<Int>()
        entries.forEachIndexed { index, entry ->
            val value = review.ready[entry.key]?.value ?: return@forEachIndexed
            if (value == entry.source) identical += index else changes += entry
        }
        return Preview(source, rendered, review, changes, identical)
    }

    data class ImportResult(
        val project: KoreanProperties.Project, val added: Int,
        val kept: Int, val stale: Int, val invalid: Int,
    ) {
        fun describe() = listOfNotNull(
            "현재 원문과 일치하는 번역 ${added}개를 가져왔습니다.",
            kept.takeIf { it > 0 }?.let { "기존 번역 ${it}개 유지" },
            stale.takeIf { it > 0 }?.let { "원문 불일치 ${it}개 제외" },
            invalid.takeIf { it > 0 }?.let { "형식 오류 ${it}개 제외" },
        ).joinToString(" · ")
    }

    /** Import safe gaps only; imported data must never overwrite a local edit. */
    fun mergeImport(
        entries: List<KoreanProperties.Entry>,
        project: KoreanProperties.Project,
        incoming: KoreanProperties.Project,
    ): ImportResult {
        require(incoming.path == project.path)
        val current = entries.associateBy { it.key }
        val merged = project.rows.toMutableMap()
        var added = 0
        var kept = 0
        var stale = 0
        var invalid = 0
        for ((key, row) in incoming.rows) {
            val original = current[key]
            when {
                original == null || row.fingerprint != KoreanProperties.digest(original.source) -> stale++
                merged[key] == row -> Unit
                key in merged -> kept++
                !runCatching { LanguageTable.validateReplacement(project.path, original.source, row.value) }.isSuccess -> invalid++
                else -> { merged[key] = row; added++ }
            }
        }
        return ImportResult(project.copy(rows = merged), added, kept, stale, invalid)
    }

    /** Copy only valid matching Korean values into previously unedited slots. */
    fun fillReference(
        source: String,
        project: KoreanProperties.Project,
        referencePath: String,
        korean: String,
    ): KoreanProperties.Project {
        require(LanguageTable.koreanCompanion(project.path) == referencePath)
        val ref = LanguageTable.parse(referencePath, korean).associateBy { it.key }
        val merged = project.rows.toMutableMap()
        for (entry in LanguageTable.parse(project.path, source)) {
            if (entry.key in merged) continue
            val candidate = ref[entry.key]?.source ?: continue
            if (!reusable(project.path, entry.source, candidate)) continue
            merged[entry.key] = KoreanProperties.Translation(KoreanProperties.digest(entry.source), candidate)
        }
        return project.copy(rows = merged)
    }

    // A line-only response can end at the model's Markdown heading, before the translation.
    private val translationHeading = Regex("""\*\*\s*번역\s*라인\s*[:：]\s*\*\*""")

    fun hasTranslationHeading(source: String, value: String): Boolean =
        translationHeading.matches(value) && !translationHeading.matches(source) &&
            !source.trim('*', ' ', ':', '：').equals("Translation line", ignoreCase = true)

    private val word = Regex("[A-Za-z]+")

    // Only flag added prose. Short labels, shortcuts and title-cased names are common in games.
    fun hasEnglishNote(source: String, value: String): Boolean {
        val text = value.trimEnd { it.isWhitespace() || it in ".!?…。！？" }
        val open = when (text.lastOrNull()) {
            ')' -> text.lastIndexOf('(')
            '）' -> text.lastIndexOf('（')
            else -> return false
        }
        if (open <= 0 || text.take(open).none { it in '가'..'힣' }) return false
        val note = text.substring(open + 1, text.lastIndex).trim()
        if (note.any { it !in 'a'..'z' && it !in 'A'..'Z' && it !in " .,!?'’-…" }) return false
        if (source.contains("($note)", ignoreCase = true) || source.contains("（$note）", ignoreCase = true)) return false
        val words = word.findAll(note).map { it.value }.toList()
        return words.size >= 3 && words.count { it.length >= 3 && it.first().isLowerCase() } >= 2
    }

    fun automaticSource(source: String) = source.none { it in '가'..'힣' } && source.any { it.isLetter() }

    fun pending(entries: List<KoreanProperties.Entry>, project: KoreanProperties.Project, start: Int,
                automatic: Boolean = false): List<Int> {
        if (entries.isEmpty()) return emptyList()
        val ready = review(entries, project).ready
        return entries.indices.asSequence().map { (it + start) % entries.size }
            .filter { entries[it].key !in ready && (!automatic || automaticSource(entries[it].source)) }.take(10).toList()
    }

    /**
     * Reuse only format-safe, unambiguous text without existing quality warnings.
     * This is a hint for the same language table, not a change to review or export.
     */
    internal class Memory(private val path: String) {
        private val saved = mutableMapOf<String, String?>()
        private val terms = linkedMapOf<String, String?>()
        private val noun = Regex("(?i)(?:^|[./_-])(?:items?|skills?|locations?|names?|terms?|npc|weapons?)(?:[./_-]|$)")
        private val shortName = Regex("[A-Za-z][A-Za-z '-]{2,35}")
        private val koreanName = Regex("[가-힣][가-힣 ]{0,23}")
        private val adjacent = Regex("[A-Za-z0-9 ,.!?'-]{1,60}")

        // Only a current, validated row in this game's project can supply a term.
        // Never include keys, paths, arbitrary file contents or model tool instructions.
        fun term(entry: KoreanProperties.Entry, value: String) {
            if (!noun.containsMatchIn(entry.key) || !shortName.matches(entry.source) ||
                !koreanName.matches(value) || value != value.trim() || !reusable(path, entry.source, value)) return
            if (terms.containsKey(entry.source)) {
                if (terms[entry.source] != value) terms[entry.source] = null
            } else if (terms.size < 128) terms[entry.source] = value
        }

        data class Line(val input: String, val suggestion: String?, val required: List<String> = emptyList())

        private val ambiguous = setOf("charge", "block", "attack", "retreat",
            "i'm out.", "none left.", "all gone.", "just one.")

        // Only an exact, single presentation wrapper can contribute a short label.
        private val styled = Regex("""<(b|i)>([a-zA-Z]{1,10})</\1>""")
        private fun label(source: String) = styled.matchEntire(source)?.groupValues?.get(2) ?: source

        fun sense(entries: List<KoreanProperties.Entry>, index: Int): String {
            val entry = entries[index]
            if (entry.source.length > 20) return ""
            val word = label(entry.source)
            if (word.lowercase() !in ambiguous) return ""
            val group = entry.key.substringBeforeLast('.', "")
            val previous = entries.getOrNull(index - 1)?.takeIf {
                it.key.substringBeforeLast('.', "") == group && adjacent.matches(it.source)
            }?.source.orEmpty()
            val next = entries.getOrNull(index + 1)?.takeIf {
                it.key.substringBeforeLast('.', "") == group && adjacent.matches(it.source)
            }?.source.orEmpty()
            // Only pass a fixed category, never the previous row or its key.
            return when (group.substringBefore('.').lowercase()) {
                "menu", "ui", "button", "hud" -> when {
                    !adjacent.matches(word) || word.endsWith(".") -> ""
                    previous.lowercase() in setOf("attack", "defend", "parry", "dodge") -> "combat"
                    previous.isEmpty() && next.lowercase() in setOf("defend", "parry", "dodge") -> "combat"
                    else -> "label"
                }
                "dialogue", "dialog", "talk", "speech" ->
                    if (Regex("(?i)\\b(arrows|ammo|bullets|ammunition)\\b").containsMatchIn(previous) &&
                        Regex("(?i)\\b(left|remaining|more)\\b").containsMatchIn(previous)) "ammo" else "dialogue"
                else -> ""
            }
        }

        fun line(entries: List<KoreanProperties.Entry>, index: Int): Line {
            val entry = entries[index]
            if (entry.source.length > 512) return Line(entry.source, null)
            val group = entry.key.substringBeforeLast('.', "")
            val role = sense(entries,index)
            val matches = terms.entries.asSequence().filter { (word, value) ->
                value != null && entry.source.contains(word) &&
                    Regex("(?<![A-Za-z])" + Regex.escape(word) + "(?![A-Za-z])").containsMatchIn(entry.source)
            }.sortedByDescending { it.key.length }.take(2)
            var input = entry.source
            val required = mutableListOf<String>()
            for ((word, value) in matches) {
                val pattern = Regex("(?<![A-Za-z])" + Regex.escape(word) + "(?![A-Za-z])")
                val replacement = requireNotNull(value)
                val candidate = pattern.replace(input, replacement)
                // Reject changes inside placeholders or tags, even on an otherwise valid row.
                if (candidate != input && candidate.length <= 600 &&
                    runCatching { LanguageTable.validateReplacement(path, entry.source, candidate) }.isSuccess) {
                    input = candidate
                    required.add(replacement)
                }
            }
            val phrase = when (role) {
                "combat" -> when (label(entry.source).lowercase()) {
                    "charge" -> "돌진"
                    "block" -> "방어"
                    "attack" -> "공격"
                    "retreat" -> "후퇴"
                    else -> null
                }
                "ammo" -> when (entry.source.lowercase()) {
                    "i'm out.", "none left.", "all gone." -> "다 떨어졌어."
                    "just one." -> "하나만 남았어."
                    else -> null
                }
                else -> null
            }
            val quest = if (group.substringBefore('.').lowercase() in setOf("quest", "quests") &&
                required.size == 1) {
                val name = required.single()
                val obj = name + if ((name.last() - '가') % 28 == 0) "를" else "을"
                when (input) {
                    "Find the $name.", "Find $name." -> "$obj 찾으세요."
                    "Collect the $name.", "Collect $name." -> "$obj 수집하세요."
                    "Bring the $name to the gate." -> "$obj 성문으로 가져가세요."
                    "Bring the $name to the village." -> "$obj 마을로 가져가세요."
                    "Bring the $name to the camp." -> "$obj 야영지로 가져가세요."
                    else -> null
                }
            } else null
            val wrapper = styled.matchEntire(entry.source)
            val hint = if (phrase != null && wrapper != null) {
                val tag = wrapper.groupValues[1]
                "<$tag>$phrase</$tag>".takeIf { reusable(path,entry.source,it) }
            } else phrase
            return Line(input, hint ?: quest, required)
        }

        fun remember(source: String, value: String, sense: String = "") {
            if (!reusable(path, source, value)) return
            val hash = sense + ":" + KoreanProperties.digest(source)
            if (!saved.containsKey(hash)) saved[hash] = value
            else if (saved[hash] != value) saved[hash] = null
        }

        fun suggest(source: String, sense: String = ""): String? {
            val hash = sense + ":" + KoreanProperties.digest(source)
            if (saved.containsKey(hash)) return saved[hash]
            val candidate = glossary[source.lowercase()] ?: when {
                source.matches(Regex("""Hello, \{[a-zA-Z0-9_.]+\}!""")) ->
                    "안녕하세요, " + source.substringAfter(", ")
                source.matches(Regex("""Press (%s|\{[a-zA-Z0-9_.]+\}) to continue\.""")) ->
                    "계속하려면 " + source.split(' ')[1] + " 키를 누르세요."
                else -> return null
            }
            return candidate.takeIf { reusable(path, source, it) }
        }
    }

    private fun reusable(path: String, source: String, candidate: String): Boolean {
        if (candidate.none { it in '가'..'힣' } ||
            hasEnglishNote(source, candidate) || hasTranslationHeading(source, candidate)) return false
        return try {
            LanguageTable.validateReplacement(path, source, candidate)
            true
        } catch (_: IllegalArgumentException) { false }
    }

    // Rebuild only from current, valid rows. Removed keys, stale versions and
    // ambiguous senses must not seed the reopened review's translation memory.
    internal fun memory(entries: List<KoreanProperties.Entry>, project: KoreanProperties.Project): Memory {
        val memory = Memory(project.path)
        val ready = review(entries,project).ready
        entries.forEachIndexed { i, entry ->
            ready[entry.key]?.let {
                memory.remember(entry.source,it.value,memory.sense(entries,i))
                memory.term(entry,it.value)
            }
        }
        return memory
    }

    fun suggest(entries: List<KoreanProperties.Entry>, index: Int, project: KoreanProperties.Project): String? {
        val source = entries[index].source
        val memory = memory(entries,project)
        return memory.suggest(source,memory.sense(entries,index)) ?: memory.line(entries,index).suggestion
    }

    fun suggest(source: String, project: KoreanProperties.Project): String? {
        val hash = KoreanProperties.digest(source)
        val memory = Memory(project.path)
        project.rows.values.asSequence().filter { it.fingerprint == hash }
            .forEach { memory.remember(source, it.value) }
        return memory.suggest(source)
    }
}
