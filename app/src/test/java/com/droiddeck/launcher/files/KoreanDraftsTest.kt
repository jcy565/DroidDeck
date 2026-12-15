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
}
