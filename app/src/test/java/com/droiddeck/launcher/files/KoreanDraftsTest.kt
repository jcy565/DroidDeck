package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class KoreanDraftsTest {
    private val empty = KoreanProperties.Project("strings.properties", emptyMap())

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
}
