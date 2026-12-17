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
}
