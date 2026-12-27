package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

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

    @Test fun escapedJsonCanBePatchedAndRestoredWithoutTouchingOtherBytes() {
        val path = "en.json"
        val source = "\uFEFF" + """{ "menu": {"start": "Say \"Go\", {name} \uD83D\uDE00", "untouched": "A\/B \u00e9"} }""" + "\r\n"
        val entries = LanguageTable.parse(path,source)
        assertEquals("Say \"Go\", {name} 😀",entries[0].source)
        assertEquals("A/B é",entries[1].source)
        val value = """{name}, "시작"이라고 말하세요 😀"""
        val project = KoreanProperties.Project(path,mapOf(entries[0].key to
            KoreanProperties.Translation(KoreanProperties.digest(entries[0].source),value)))
        val rendered = LanguageTable.render(source,project)
        assertEquals(source.replace("""Say \"Go\", {name} \uD83D\uDE00""",
            """{name}, \"시작\"이라고 말하세요 😀"""),rendered)
        assertEquals(value,LanguageTable.parse(path,rendered)[0].source)
        val dir = Files.createTempDirectory("json-patch").toFile()
        try {
            val file = dir.resolve(path).apply { writeText(source) }
            val save = dir.resolve("save.dat").apply { writeText("player data") }
            val backup = GamePatchStore.apply(dir,path,source.toByteArray(),rendered.toByteArray(),dir.resolve("backup"))
            assertArrayEquals(rendered.toByteArray(),file.readBytes())
            GamePatchStore.restore(dir,backup,path)
            assertArrayEquals(source.toByteArray(),file.readBytes())
            assertEquals("player data",save.readText())
        } finally { dir.deleteRecursively() }
    }

    @Test fun escapedJsonStillRejectsUnsupportedValues() {
        for (raw in listOf("""\r""","""\t""","""\u000A""","""\u005c""","""\uD800""",
            """\uDC00""","""\u+123""","""\u12""","""\x""")) {
            assertTrue(raw,runCatching { LanguageTable.parse("en.json","""{"a":"Before $raw after"}""") }.isFailure)
        }
        assertTrue(runCatching { LanguageTable.parse("en.json","""{"\u0061":"One"}""") }.isFailure)
    }

    @Test fun escapedJsonNewlinesAreSupportedWithoutChangingTheirEncoding() {
        for (separator in listOf("""\n""","""\r\n""")) {
            val path = "en.json"
            val source = """{"a":"Before $separator after"}"""
            val rows = LanguageTable.parse(path,source)
            assertEquals(listOf("Before","after"),rows.map { it.source })
            assertEquals(listOf("jsonLine.0.a","jsonLine.1.a"),rows.map { it.key })
            val project = KoreanProperties.Project(path,mapOf(rows[0].key to
                KoreanProperties.Translation(KoreanProperties.digest(rows[0].source),"이전")))
            assertEquals(source.replace("Before","이전"),LanguageTable.render(source,project))
        }
    }

    @Test fun blankKeysAndEmptyObjectsStayUntouched() {
        val path = "strings.json"
        val text = """{"menu":{"subtitle":"","layout":{},"play":"Play {n}"},"end":""}"""
        val entry = LanguageTable.parse(path,text).single()
        assertEquals("menu.play",entry.key)
        val translated = KoreanProperties.Translation(KoreanProperties.digest(entry.source),"시작 {n}")
        val project = KoreanProperties.Project(path,mapOf(entry.key to translated,"menu.subtitle" to translated))
        assertEquals(text.replace("Play","시작"),LanguageTable.render(text,project))
        for (unsupported in listOf("""{"a":"","a":"Play"}""",
            """{"a.b":"","a":{"b":"Play"}}""","""{"empty":"","nested":{}}""","""{"a":"Play",}""")) {
            assertTrue(unsupported,runCatching { LanguageTable.parse(path,unsupported) }.isFailure)
        }
    }

    @Test fun stringArraysPreserveIndicesAndFormatting() {
        val path = "dialogue.json"
        val source = "\uFEFF{\r\n" + """ "scene": ["", "Play {n}", "Quit"], "empty": [] }""" + "\r\n"
        val entries = LanguageTable.parse(path,source)
        assertEquals(listOf("scene.1","scene.2"),entries.map { it.key })
        val entry = entries.first()
        val row = KoreanProperties.Translation(KoreanProperties.digest(entry.source),"시작 {n}")
        val project = KoreanProperties.Project(path,mapOf(entry.key to row))
        assertEquals(source.replace("Play","시작"),LanguageTable.render(source,project))
        val shifted = source.replace("""["", "Play {n}", "Quit"]""","""["Play {n}", "Quit"]""")
        assertEquals(shifted,LanguageTable.render(shifted,project))
        assertEquals(listOf("1"),LanguageTable.parse(path,"""["", "Play"]""").map { it.key })
    }

    @Test fun refuseMixedArraysAndAmbiguousArrayPaths() {
        val path = "dialogue.json"
        for (source in listOf("""["Play", 1]""","""["Play", null]""","""["Play", {}]""",
            """["Play", ["Nested"]]""","""["Play",]""", """{"a.0":"Start","a":["Play"]}""")) {
            assertTrue(source,runCatching { LanguageTable.parse(path,source) }.isFailure)
        }
    }

    @Test fun namedJsonKeyValueRecordsKeepKeysPaddingAndFormatting() {
        val path = "Demo/StreamingAssets/localizedText_en.json"
        val original = "\uFEFF{\r\n  \"items\": [{\"key\":\"menu.launch\",\"value\":\"  Begin {name}  \"}, {\"value\":\"Done\",\"key\":\"menu.done\"}]\r\n}\r\n"
        assertTrue(LanguageTable.candidate(path))
        assertTrue(LanguageTable.candidate("Demo/localizedText_ko-KR.json"))
        val rows = LanguageTable.parse(path, original)
        assertEquals(listOf("menu.launch", "menu.done"), rows.map { it.key })
        assertEquals("Begin {name}", rows.first().source)
        val patch = KoreanProperties.Project(path, mapOf(
            rows.first().key to KoreanProperties.Translation(KoreanProperties.digest(rows.first().source), "{name} 시작"),
        ))
        assertEquals(original.replace("Begin {name}", "{name} 시작"), LanguageTable.render(original, patch))
    }

    @Test fun namedJsonRecordsRejectExtraFieldsDuplicatesAndOtherContainers() {
        val path = "localizedText_en.json"
        fun reject(name: String, text: String) {
            assertTrue(runCatching { LanguageTable.parse(name, text) }.isFailure)
        }
        val good = """{"items":[{"key":"menu.play","value":"Start"}]}"""
        reject("other_en.json", good)
        reject(path, """{"records":[{"key":"menu.play","value":"Start"}]}""")
        reject(path, """{"items":[{"key":"menu.play","value":"Start","scope":"unknown"}]}""")
        reject(path, """{"items":[{"key":"menu.play","value":"Start"},{"key":"menu.play","value":"Again"}]}""")
        reject(path, """{"items":[{"key":"menu.play","key":"menu.exit"}]}""")
        reject(path, """{"items":[{"key":"menu.play","value":"Start"}],"environment":"prod"}""")
        reject(path, """{"items":[{"key":"menu.play","value":"\u0020Start"}]}""")
        assertEquals("Start", LanguageTable.parse(path, good).single().source)
        assertEquals("Start", LanguageTable.parse(path, """{"items":["Start"]}""").single().source)
    }
    @Test fun genericCompanionRequiresAnExactUnambiguousLocaleLocation() {
        assertEquals("ko.properties",LanguageTable.koreanCompanion("en.properties"))
        assertEquals("locales/ko/dialogue.json",LanguageTable.koreanCompanion("locales/en/dialogue.json"))
        assertNull(LanguageTable.koreanCompanion("en/en.properties"))
        assertNull(LanguageTable.koreanCompanion("en/sub/en/dialogue.json"))
        assertNull(LanguageTable.koreanCompanion("ko/en/dialogue.json"))
        assertNull(LanguageTable.koreanCompanion("en/ko.properties"))
        assertNull(LanguageTable.koreanCompanion("unrelated_english.properties"))
        assertNull(LanguageTable.koreanCompanion("../en.properties"))
        assertNull(LanguageTable.koreanCompanion("en.mo"))
    }

}
