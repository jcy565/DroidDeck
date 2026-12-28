package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class KoreanDraftsTest {
    private val empty = KoreanProperties.Project("strings.properties", emptyMap())

    @Test fun offlineBatchSkipsKoreanAndNonTextBeforeTakingTen() {
        val entries = KoreanProperties.parse("ko=기존 대사 {name}\nnum=123\n" +
            (1..12).joinToString("\n") { "item$it=Dialogue $it %d" })
        assertEquals((2..11).toList(), KoreanDrafts.pending(entries, empty, 0, automatic = true))
        assertEquals(0, KoreanDrafts.pending(entries, empty, 0).first())
    }

    @Test fun importFillsSafeGapsWithoutReplacingLocalOrOutdatedEdits() {
        fun row(source: String, value: String) = KoreanProperties.Translation(KoreanProperties.digest(source), value)
        val original = "kept=Keep\nstale=New\nsame=Same\nnew=Open\nbad=Find {name}\nold=Moved"
        val saved = empty.copy(rows = mapOf(
            "kept" to row("Keep", "내 번역"), "stale" to row("Old", "이전 교정"),
            "same" to row("Same", "같음"),
        ))
        val incoming = empty.copy(rows = mapOf(
            "kept" to row("Keep", "공유 번역"), "stale" to row("New", "새 번역"),
            "same" to row("Same", "같음"), "new" to row("Open", "열기"),
            "bad" to row("Find {name}", "찾기"), "old" to row("Before", "이전 원문"),
            "missing" to row("Missing", "없는 키"),
        ))
        val result = KoreanDrafts.mergeImport(KoreanProperties.parse(original), saved, incoming)
        assertEquals(1, result.added)
        assertEquals(2, result.kept)
        assertEquals(2, result.stale)
        assertEquals(1, result.invalid)
        assertEquals(saved.rows + ("new" to row("Open", "열기")), result.project.rows)
        assertEquals(null, KoreanDrafts.review(KoreanProperties.parse(original), result.project).ready["stale"])
    }

    @Test fun addedEnglishProseIsAdvisoryAndSurvivesExport() {
        val source = "You found the hidden number!"
        val raw = "다음을 발견했습니다! (Hidden number found!)"
        val entries = KoreanProperties.parse("win=$source")
        val row = KoreanProperties.Translation(KoreanProperties.digest(source), raw)
        val project = empty.copy(rows = mapOf("win" to row))
        val review = KoreanDrafts.review(entries, project)
        assertEquals(listOf(0), review.englishNotes)
        assertEquals(project.rows, review.ready)
        assertTrue(KoreanDrafts.pending(entries, project, 0).isEmpty())
        val export = KoreanProperties.encode(project.copy(rows = review.ready))
        assertEquals(project, KoreanProperties.decode(export.inputStream(), project.path))
        assertTrue(KoreanDrafts.hasEnglishNote(source, "찾았습니다（Hidden number found）!"))
        assertFalse(KoreanDrafts.hasEnglishNote(source, "숨겨진 숫자를 찾았습니다!"))
    }

    @Test fun namesKeysAndExistingParenthesesStayQuiet() {
        for (label in listOf("Steam Deck", "New York City", "The Legend of Zelda", "Left Mouse Button",
                "Ctrl + Shift + S", "F12", "UI_OPEN_MAIN_MENU", "quick save", "{name}")) {
            assertFalse(label, KoreanDrafts.hasEnglishNote("Open", "열기 ($label)"))
        }
        assertFalse(KoreanDrafts.hasEnglishNote("Win (Hidden number found!)", "승리 (Hidden number found!)"))
        assertFalse(KoreanDrafts.hasEnglishNote("Win", "Win (Hidden number found!)"))
        assertFalse(KoreanDrafts.hasEnglishNote("Win", "승리 (Hidden number found!) 후 계속"))
    }

    @Test fun englishNoteCannotOverrideStaleOrInvalidRows() {
        val path = "locales/en.ini"
        val entries = LanguageTable.parse(path, "[Game]\na=Welcome {name}\nb=Win\nc=Next")
        val raw = "다음을 발견했습니다! (Hidden number found!)"
        val project = KoreanProperties.Project(path, mapOf(
            "Game.a" to KoreanProperties.Translation(KoreanProperties.digest("Welcome {name}"), raw),
            "Game.b" to KoreanProperties.Translation(KoreanProperties.digest("Win"), ";$raw"),
            "Game.c" to KoreanProperties.Translation(KoreanProperties.digest("Old"), raw),
        ))
        val review = KoreanDrafts.review(entries, project)
        assertEquals(listOf(0, 1), review.invalid)
        assertEquals(listOf(2), review.changed)
        assertTrue(review.ready.isEmpty())
        assertTrue(review.englishNotes.isEmpty())
    }

    @Test fun standaloneNanbeigeHeadingStaysEditableAndExportable() {
        val source = "Destination: Glass Harbor"
        val raw = "**번역 라인:**"
        val entries = KoreanProperties.parse("route=$source")
        val row = KoreanProperties.Translation(KoreanProperties.digest(source), raw)
        val project = empty.copy(rows = mapOf("route" to row))
        val review = KoreanDrafts.review(entries, project)
        assertEquals(listOf(0), review.translationHeadings)
        assertTrue(review.englishNotes.isEmpty())
        assertTrue(KoreanDrafts.pending(entries, project, 0).isEmpty())
        val export = KoreanProperties.encode(project.copy(rows = review.ready))
        assertEquals(project, KoreanProperties.decode(export.inputStream(), empty.path))
        assertFalse(KoreanDrafts.hasTranslationHeading(source, "목적지: 유리항"))
        assertFalse(KoreanDrafts.hasTranslationHeading(source, "**번역 라인:** 유리항"))
        assertFalse(KoreanDrafts.hasTranslationHeading(source, "**목적지:**"))
        assertFalse(KoreanDrafts.hasTranslationHeading("**Translation line:**", raw))
        assertFalse(KoreanDrafts.hasTranslationHeading(raw, raw))
        assertTrue(KoreanDrafts.review(entries, project.copy(rows = mapOf(
            "route" to row.copy(fingerprint = KoreanProperties.digest("Old"))
        ))).translationHeadings.isEmpty())
    }

    @Test fun previewAccountsForEveryCurrentEntryAndKeepsOnlyRealChanges() {
        val source = "a=Start\nb=Save {name}\nc=Map\nd=Menu\ne=Next"
        fun row(text: String, value: String) = KoreanProperties.Translation(KoreanProperties.digest(text), value)
        val project = empty.copy(rows = mapOf(
            "a" to row("Start", "시작"),
            "b" to row("Save {name}", "저장"),
            "c" to row("Old", "지도"),
            "d" to row("Menu", "Menu"),
            "deleted" to row("Delete", "삭제"),
        ))
        val preview = KoreanDrafts.preview(source, project)
        assertEquals(source.replace("Start", "시작"), preview.rendered)
        assertEquals(listOf("a"), preview.changes.map { it.key })
        assertEquals(listOf(1), preview.review.invalid)
        assertEquals(listOf(2), preview.review.changed)
        assertEquals(listOf(3), preview.identical)
        assertEquals(listOf(4), preview.review.untranslated)
        assertEquals(4, preview.retained)
        assertEquals(4, preview.firstRetained)
        assertEquals(setOf("a", "d"), preview.review.ready.keys)
        assertEquals(setOf("deleted"), preview.review.removed)
    }

    @Test fun identicalValidTranslationIsNeitherPendingNorAWrite() {
        val source = "title=Night Ferry"
        val row = KoreanProperties.Translation(KoreanProperties.digest("Night Ferry"), "Night Ferry")
        val preview = KoreanDrafts.preview(source, empty.copy(rows = mapOf("title" to row)))
        assertEquals(source, preview.rendered)
        assertTrue(preview.changes.isEmpty())
        assertTrue(preview.review.untranslated.isEmpty())
        assertEquals("원문과 같은 번역 1개", preview.reasons)
        assertEquals(0, preview.firstRetained)
    }

    @Test fun menuAndVariables() {
        assertEquals("게임 불러오기", KoreanDrafts.suggest("Load Game", empty))
        assertEquals("안녕하세요, {name}!", KoreanDrafts.suggest("Hello, {name}!", empty))
        assertEquals("계속하려면 %s 키를 누르세요.", KoreanDrafts.suggest("Press %s to continue.", empty))
        assertNull(KoreanDrafts.suggest("Press %d to continue.", empty))
    }

    @Test fun matchingTranslationsTakePrecedenceAndConflictsStayUnresolved() {
        val hash = KoreanProperties.digest("Settings")
        val saved = KoreanProperties.Translation(hash, "환경 설정")
        val project = empty.copy(rows = mapOf("a" to saved))
        assertEquals("환경 설정", KoreanDrafts.suggest("Settings", project))
        assertNull(KoreanDrafts.suggest("Changed source", project))
        val conflict = project.copy(rows = project.rows + ("b" to saved.copy(value = "설정 메뉴")))
        assertNull(KoreanDrafts.suggest("Settings", conflict))
    }

    @Test fun rejectsInvalidMemory() {
        val row = KoreanProperties.Translation(KoreanProperties.digest("HP {hp}"), "체력")
        assertNull(KoreanDrafts.suggest("HP {hp}", empty.copy(rows = mapOf("status" to row))))
    }

    @Test fun failedRowsCannotBlockLaterBatches() {
        val entries = KoreanProperties.parse((0..12).joinToString("\n") { "item$it=Name $it" })
        assertEquals((0..9).toList(), KoreanDrafts.pending(entries, empty, 0))
        val saved = KoreanProperties.Translation(KoreanProperties.digest("Name 11"), "이름")
        val next = KoreanDrafts.pending(entries, empty.copy(rows = mapOf("item11" to saved)), 10)
        assertEquals(listOf(10, 12, 0, 1, 2, 3, 4, 5, 6, 7), next)
    }

    @Test fun updateReportSeparatesChangedMissingAndDeletedKeys() {
        val entries = KoreanProperties.parse("start=New Game\nload=Continue\nexit=Exit")
        val original = KoreanProperties.Translation(KoreanProperties.digest("New Game"), "새 게임")
        val saved = empty.copy(rows = mapOf("start" to original, "load" to original, "old" to original))
        val review = KoreanDrafts.review(entries, saved)
        assertEquals(mapOf("start" to original), review.ready)
        assertEquals(listOf(1), review.changed)
        assertEquals(listOf(2), review.untranslated)
        assertEquals(setOf("old"), review.removed)
        assertEquals(12, review.characters)
        assertEquals(3, saved.rows.size)
        val export = KoreanProperties.encode(saved.copy(rows = review.ready))
        val reopened = KoreanProperties.decode(export.inputStream(), saved.path)
        assertEquals(setOf("start"), reopened.rows.keys)
    }

    @Test fun warningRowsStayExportableButDoNotSeedSuggestions() {
        val source = "Destination: Glass Harbor"
        val row = KoreanProperties.Translation(KoreanProperties.digest(source), "**번역 라인:**")
        val project = empty.copy(rows = mapOf("route" to row))
        assertEquals(project.rows, KoreanDrafts.review(KoreanProperties.parse("route=$source"), project).ready)
        assertNull(KoreanDrafts.suggest(source, project))
        val english = "You found the hidden number!"
        val note = KoreanProperties.Translation(KoreanProperties.digest(english), "찾았습니다 (Hidden number found!)")
        assertNull(KoreanDrafts.suggest(english, empty.copy(rows = mapOf("win" to note))))
        val fixed = row.copy(value = "목적지: 유리항")
        assertEquals(fixed.value, KoreanDrafts.suggest(source, project.copy(rows = project.rows + ("other" to fixed))))
    }

    @Test fun contradictoryMemoryStaysAmbiguousAndKeepsPlaceholdersSafe() {
        val source = "Open map {name}"
        val memory = KoreanDrafts.Memory(empty.path)
        memory.remember(source, "지도 열기")
        assertNull(memory.suggest(source))
        memory.remember(source, "{name} 지도 열기")
        assertEquals("{name} 지도 열기", memory.suggest(source))
        memory.remember(source, "{name} 지도를 펴기")
        memory.remember(source, "{name} 지도 열기")
        assertNull(memory.suggest(source))
        assertEquals("게임 시작", memory.suggest("Start game"))
        assertNull(KoreanDrafts.Memory(empty.path).suggest(source))
    }

    @Test fun reopenedReviewUsesOnlyCurrentUnambiguousTerms() {
        val original = "items.crown=Silver Crown\nquest.find=Find the Silver Crown.\n"
        val entries = LanguageTable.parse(empty.path,original)
        val row = KoreanProperties.Translation(KoreanProperties.digest("Silver Crown"),"은빛 왕관")
        val project = empty.copy(rows=mapOf("items.crown" to row))
        assertEquals("은빛 왕관을 찾으세요.",KoreanDrafts.suggest(entries,1,project))
        val stale = project.copy(rows=mapOf("items.crown" to row.copy(fingerprint=KoreanProperties.digest("Old Crown"))))
        assertNull(KoreanDrafts.suggest(entries,1,stale))
        val conflict = LanguageTable.parse(empty.path,original + "items.crown2=Silver Crown\n")
        val competing = project.copy(rows=project.rows + ("items.crown2" to row.copy(value="은제 왕관")))
        assertNull(KoreanDrafts.suggest(conflict,1,competing))
    }

    @Test fun referenceFillsMissingKeysWithoutOverwritingOrBreakingVariables() {
        val path = "Demo/localizedText_en.json"
        val reference = "Demo/localizedText_ko.json"
        val original = """{"items":[{"key":"mine","value":"Talk"},{"key":"match","value":"Find {ref}"},{"key":"bad","value":"Count {count}"},{"key":"absent","value":"No match"}]}"""
        val korean = """{"items":[{"key":"mine","value":"공식 대화"},{"key":"match","value":"{ref} 찾기"},{"key":"bad","value":"개수 세기"},{"key":"extra","value":"별도 항목"}]}"""
        val saved = KoreanProperties.Translation(KoreanProperties.digest("Talk"), "직접 고친 번역")
        val p = KoreanProperties.Project(path, mapOf("mine" to saved))
        val next = KoreanDrafts.fillReference(original,p,reference,korean)
        assertEquals(setOf("mine","match"), next.rows.keys)
        assertEquals(saved, next.rows["mine"])
        assertEquals("{ref} 찾기", next.rows.getValue("match").value)
        assertEquals(next, KoreanDrafts.fillReference(original,next,reference,korean))
        assertTrue(runCatching { KoreanDrafts.fillReference(original,p,"Other/localizedText_ko.json",korean) }.isFailure)
        assertNull(LanguageTable.koreanCompanion("Demo/localizedText_ko.json"))
        assertNull(LanguageTable.koreanCompanion("../localizedText_en.json"))
    }
}
