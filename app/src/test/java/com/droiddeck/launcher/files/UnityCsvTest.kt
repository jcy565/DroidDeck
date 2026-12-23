package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class UnityCsvTest {
    private val path = "locales/en/dialogue.csv"
    private val header = "Key,Id,English(en)"
    private val comments = "Key,Id,Shared Comments,English(en),English(en) Comments"
    private val line = "Hello <b>{name}</b> %d"
    private val translated = "안녕, <b>{name}</b> %d"
    private val project = KoreanProperties.Project(path, mapOf(
        "unity.101.gate" to KoreanProperties.Translation(KoreanProperties.digest(line),translated)))

    @Test fun onlyTheEnglishCellIsEditableAndIdentityIncludesId() {
        val raw = "\uFEFF$comments\r\ngate,101,\"$line, note\",$line,\"say \"\"yes\"\"\"\r\nnext,102,,기존 한글,\r\n"
        assertEquals(path, LanguageTable.extensionlessPath(path.removeSuffix(".csv"),raw.toByteArray()))
        val entries = LanguageTable.parse(path,raw)
        assertEquals(listOf(line,"기존 한글"),entries.map { it.source })
        assertEquals(raw.replace(",$line,",",\"$translated\","),LanguageTable.render(raw,project))
        val changed = raw.replace("101","103")
        assertEquals(changed,LanguageTable.render(changed,project))
        for (bad in listOf("안녕 %d","안녕 %d <b>{name}</b>","=수식 <b>{name}</b> %d")) {
            assertThrows(IllegalArgumentException::class.java) {
                LanguageTable.render(raw,project.copy(rows = project.rows.mapValues { it.value.copy(value=bad) }))
            }
        }
    }

    @Test fun simpleExportRoundTripsAndAmbiguousTablesFailClosed() {
        val raw = "$header\ngate,101,$line"
        assertEquals(raw.replace(line,"\"$translated\""),LanguageTable.render(raw,project))
        for (bad in listOf(raw+"\ngate,102,Duplicate",raw+"\nother,101,Duplicate",
            raw.replace("101","0"),raw.replace("101","9223372036854775808"),
            raw.replace(header,"$header,French(fr)")+",Bonjour",raw.replace(header,comments),
            raw+",extra",raw+"\nnext,102,\"unfinished",raw.replace("English(en)","Korean(ko)"))) {
            assertThrows(IllegalArgumentException::class.java) { LanguageTable.parse(path,bad) }
        }
    }

    @Test fun independentCommentColumnsNeverEnterTranslationRows() {
        val note = "\"private, \"\"metadata\"\"\""
        for (shared in listOf(true,false)) {
            val columns = if (shared) "Shared Comments,English(en)" else "English(en),English(en) Comments"
            fun cells(value: String) = if (shared) "$note,$value" else "$value,$note"
            val raw = "\uFEFFKey,Id,$columns\r\ngate,101,${cells(line)}\r\ndone,102,${cells("기존 한글")}\r\n"
            assertEquals(path,LanguageTable.extensionlessPath(path.removeSuffix(".csv"),raw.toByteArray()))
            assertEquals(listOf(line,"기존 한글"),LanguageTable.parse(path,raw).map { it.source })
            assertEquals(raw.replace(line,"\"$translated\""),LanguageTable.render(raw,project))
            assertThrows(IllegalArgumentException::class.java) {
                LanguageTable.parse(path,raw.replace(columns,"$columns,French(fr)"))
            }
        }
    }

    @Test fun multilineCellsKeepPhysicalSeparatorsAndMetadata() {
        val raw = "\uFEFF$comments\r\ngate,101,\"private,\r\nnote\",\"Open \"\"gate\"\" {name}\r\n\nWait %d\n기존 한글\",\"a\nb\"\r\n"
        val rows = LanguageTable.parse(path,raw)
        assertEquals(listOf("Open \"gate\" {name}","Wait %d","기존 한글"),rows.map { it.source })
        val values = listOf("열기, \"문\" {name}","대기 %d")
        val edits = rows.take(2).mapIndexed { i,row ->
            row.key to KoreanProperties.Translation(KoreanProperties.digest(row.source),values[i])
        }.toMap()
        val expected = raw.replace("Open \"\"gate\"\"","열기, \"\"문\"\"").replace("Wait","대기")
        assertEquals(expected,LanguageTable.render(raw,project.copy(rows=edits)))
        assertEquals(raw.replace("101","102"),LanguageTable.render(raw.replace("101","102"),project.copy(rows=edits)))
        assertThrows(IllegalArgumentException::class.java) {
            LanguageTable.render(raw,project.copy(rows=edits.mapValues { it.value.copy(value="누락") }))
        }
        for (invalid in listOf(raw.dropLast(3), raw.replace("Wait","\rWait"), raw.replace("Wait","x".repeat(4097)),
            raw.replace("Wait","\n".repeat(2049)),raw.replace("gate,101","gate,101,extra"))) {
            assertThrows(IllegalArgumentException::class.java) { LanguageTable.parse(path,invalid) }
        }
    }
}
