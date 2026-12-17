package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class RpgMakerLanguageTest {
    @Test fun databaseOnlyVisibleFields() {
        val path = "www/data/Actors.json"
        val source = """[null,{"id":1,"name":"Hero","nickname":"Knight","profile":"A traveler","characterName":"Actor1","note":"<script>","classId":3}]"""
        val entries = LanguageTable.parse(path,source)
        assertEquals(listOf("Hero","Knight","A traveler"),entries.map { it.source })
        val project = KoreanProperties.Project(path, entries.associate {
            it.key to KoreanProperties.Translation(KoreanProperties.digest(it.source),"번역")
        })
        val rendered = LanguageTable.render(source,project)
        assertEquals(source.replace("Hero","번역").replace("Knight","번역").replace("A traveler","번역"),rendered)
    }

    @Test fun eventCodesDistinguishDialogueFromCodeAndAssets() {
        val path = "data/Map001.json"
        val source = """{"displayName":"Town","events":[null,{"name":"EV001","pages":[{"list":[{"parameters":["Hello {n}"],"code":401},{"code":355,"parameters":["doSomething()"]},{"code":101,"parameters":["Face1",0,0,2,"Speaker"]},{"code":102,"parameters":[["Yes","No"],0,0,2,0]},{"code":402,"parameters":[0,"Yes"]},{"code":401,"parameters":["Escaped \\V[1]"]},{"code":108,"parameters":["Comment"]},{"code":0,"parameters":[]}]}]}]}"""
        val entries = LanguageTable.parse(path,source)
        assertEquals(listOf("Town","Hello {n}","Speaker","Yes","No"),entries.map { it.source })
        val hello = entries[1]
        val project = KoreanProperties.Project(path,mapOf(hello.key to KoreanProperties.Translation(
            KoreanProperties.digest(hello.source),"안녕 {n}")))
        assertEquals(source.replace("Hello {n}","안녕 {n}"),LanguageTable.render(source,project))
        assertTrue(runCatching { LanguageTable.render(source,project.copy(rows=mapOf(hello.key to
            KoreanProperties.Translation(KoreanProperties.digest(hello.source),"안녕")))) }.isFailure)
    }

    @Test fun genericArraysAndUnsupportedRpgFieldsAreNotTranslated() {
        assertNull(RpgMakerLanguage.kind("other/Actors.json"))
        assertTrue(runCatching { LanguageTable.parse("other/Actors.json","""[{"name":"Hero"}]""") }.isFailure)
        assertTrue(runCatching { LanguageTable.parse("data/Items.json","""[null,{"note":"Script","iconIndex":1}]""") }.isFailure)
        assertTrue(runCatching { LanguageTable.parse("data/Map002.json","""{"events":[{"list":[{"code":401,"code":355,"parameters":["Hello"]}]}]}""") }.isFailure)
    }
}
