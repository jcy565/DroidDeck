package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class LanguageTableTest {
    @Test fun preserveFormat() {
        for ((path,text) in listOf("en.json" to """{ "play": "Go {n}" }""",
            "en.csv" to "key,value\r\nplay,Go {n}\r\n",
            "en.xml" to """<resources><string name="play">Go {n}</string></resources>""")) {
            fun render(value: String) = LanguageTable.render(text, KoreanProperties.Project(path,
                mapOf("play" to KoreanProperties.Translation(KoreanProperties.digest("Go {n}"),value))))
            assertEquals(text.replace("Go","시작"),render("시작 {n}"))
            assertTrue(runCatching { render("시작") }.isFailure)
        }
        assertTrue(runCatching { LanguageTable.parse("a.json","""{"a":"1","a":"2"}""") }.isFailure)
        assertTrue(runCatching { LanguageTable.parse("a.xml","<!DOCTYPE foo><resources/>") }.isFailure)
    }

    @Test fun nestedJsonKeepsNonTextAndEscapes() {
        val source = """{"dialog":{"start":"Go {n}","lines":["Hello","Bye",3],"escaped":"a\nb"},"enabled":true,"hp":100}"""
        val entries = LanguageTable.parse("en.json", source)
        assertEquals(listOf("Go {n}", "Hello", "Bye"), entries.map { it.source })
        val rows = entries.associate { it.key to KoreanProperties.Translation(
            KoreanProperties.digest(it.source), when (it.source) {
                "Go {n}" -> "시작 {n}"
                "Hello" -> "안녕"
                else -> "잘 가"
            }) }
        val project = KoreanProperties.Project("en.json", rows)
        val rendered = LanguageTable.render(source, project)
        assertEquals(source.replace("Go {n}", "시작 {n}").replace("Hello", "안녕").replace("Bye", "잘 가"), rendered)
        val stale = source.replace("Hello", "Welcome")
        assertTrue(LanguageTable.render(stale, project).contains("Welcome"))
        val roundTrip = KoreanProperties.decode(KoreanProperties.encode(project).inputStream(), project.path)
        assertEquals(project, roundTrip)
    }

    @Test fun nestedJsonRejectsMalformedAndUnsafeReplacements() {
        for (bad in listOf("""{"d":{"x":"Hello","x":"Bye"}}""",
            """{"d":["Hello",]}""", """{"d":"Hello","n":01}""", """{"d":"Hello"} false""",
            """{"d":"Hello","bad":"\q"}"""))
            assertTrue(runCatching { LanguageTable.parse("en.json", bad) }.isFailure)
        val source = """{"d":{"x":"Hello"}}"""
        val row = LanguageTable.parse("en.json", source).single()
        val project = KoreanProperties.Project("en.json", mapOf(row.key to
            KoreanProperties.Translation(KoreanProperties.digest(row.source), "안녕\"")))
        assertTrue(runCatching { LanguageTable.render(source, project) }.isFailure)
    }

    @Test fun tsvPreservesSeparatorsAndRejectsNewColumns() {
        val source = "key\tvalue\r\nmenu\tStart {n}\r\n"
        val path = "language.tsv"
        val entry = LanguageTable.parse(path, source).single()
        fun render(value: String) = LanguageTable.render(source, KoreanProperties.Project(path,
            mapOf(entry.key to KoreanProperties.Translation(KoreanProperties.digest(entry.source), value))))
        assertEquals("key\tvalue\r\nmenu\t시작 {n}\r\n", render("시작 {n}"))
        assertTrue(runCatching { render("시작\t{n}") }.isFailure)
        assertTrue(runCatching { render("=시작 {n}") }.isFailure)
    }
}
