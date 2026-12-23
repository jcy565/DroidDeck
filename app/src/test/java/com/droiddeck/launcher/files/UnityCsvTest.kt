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

    @Test fun fillOnlyEmptyKoreanCellsAcrossLocales() {
        val columns = "Key,Id,Shared Comments,French(fr),Korean(ko),Korean(ko) Comments,English(en),English(en) Comments"
        val raw = "\uFEFF$columns\r\ngate,101,\"note,\nprivate\",Oui,,memo,$line,internal\r\ndone,102,,Non,기존 번역,,Wait,\r\n"
        assertEquals(path,LanguageTable.extensionlessPath(path.removeSuffix(".csv"),raw.toByteArray()))
        assertEquals(listOf(line),LanguageTable.parse(path,raw).map { it.source })
        val edits = project.copy(rows = mapOf("unityKo.101.gate" to project.rows.values.single()))
        val out = LanguageTable.render(raw,edits)
        assertEquals(raw.replace("Oui,,","Oui,\"$translated\","),out)
        assertTrue(LanguageTable.parse(path,out).isEmpty())
        assertEquals(out,LanguageTable.render(out,edits))
        assertEquals(raw,LanguageTable.render(raw,project))
        assertEquals(raw.replace("Oui,,","Oui,직접,"),LanguageTable.render(raw.replace("Oui,,","Oui,직접,"),edits))
        for (bad in listOf(raw.replace("French(fr)","English(en)"),raw.replace("French(fr)","Korean(ko)"),
            raw.replace("Korean(ko)","Korean(ko-KR)"),raw.replace("French(fr)","Unknown"),
            raw.replace("Oui,,","Oui,"),raw.replace("102","101"),raw.replace(line,"\"one\ntwo\""))) {
            assertThrows(IllegalArgumentException::class.java) { LanguageTable.parse(path,bad) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            LanguageTable.render(raw,edits.copy(rows=edits.rows.mapValues { it.value.copy(value="누락") }))
        }
    }

    @Test fun spreadsheetQuotedHeadersStillProtectEveryNonTargetCell() {
        val columns = "\"Key\",\"Id\",\"English(en)\",\"French(fr)\",\"Korean(ko)\""
        val rows = "\"gate\",\"101\",\"$line\",\"note, autre\","
        val raw = "\uFEFF$columns\r\n$rows"
        val edits = project.copy(rows = mapOf("unityKo.101.gate" to project.rows.values.single()))
        assertEquals(path,LanguageTable.extensionlessPath(path.removeSuffix(".csv"),raw.toByteArray()))
        assertEquals(raw+"\"$translated\"",LanguageTable.render(raw,edits))
        val mixed = raw.replace("\"Id\"","Id")
        assertEquals(mixed+"\"$translated\"",LanguageTable.render(mixed,edits))
        for (bad in listOf(raw.replace("\"Id\"","\"Id"),raw.replace("French(fr)","Korean(ko)"),
            raw.replace("French(fr)","French(fr),Spanish(es)"),raw.replace("\"Key\"","Key\"\""))) {
            assertThrows(IllegalArgumentException::class.java) { LanguageTable.parse(path,bad) }
        }
    }
}
