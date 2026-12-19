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

    fun pending(entries: List<KoreanProperties.Entry>, project: KoreanProperties.Project, start: Int): List<Int> {
        if (entries.isEmpty()) return emptyList()
        val ready = review(entries, project).ready
        return entries.indices.asSequence().map { (it + start) % entries.size }
            .filter { entries[it].key !in ready }.take(10).toList()
    }

    fun suggest(source: String, project: KoreanProperties.Project): String? {
        val hash = KoreanProperties.digest(source)
        val saved = project.rows.values.asSequence().filter { it.fingerprint == hash }
            .map { it.value }.distinct().take(2).toList()
        if (saved.size > 1) return null
        val candidate = saved.singleOrNull() ?: glossary[source.lowercase()] ?: when {
            source.matches(Regex("""Hello, \{[a-zA-Z0-9_.]+\}!""")) ->
                "안녕하세요, " + source.substringAfter(", ")
            source.matches(Regex("""Press (%s|\{[a-zA-Z0-9_.]+\}) to continue\.""")) ->
                "계속하려면 " + source.split(' ')[1] + " 키를 누르세요."
            else -> return null
        }
        if (candidate.none { it in '가'..'힣' }) return null
        return try {
            LanguageTable.validateReplacement(project.path, source, candidate)
            candidate
        } catch (_: IllegalArgumentException) { null }
    }
}
