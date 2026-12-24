package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class GettextPoTest {
    @get:Rule val temp=TemporaryFolder()
    private val catalog = listOf(
        "# Translator comment",
        "msgid \"\"",
        "msgstr \"\"",
        "\"Language: ko_KR\\n\"",
        "\"Content-Type: text/plain; charset=UTF-8\\n\"",
        "",
        "#: menu:1",
        "msgctxt \"dialogue\"",
        "msgid \"Wait for {name}\"",
        "msgstr \"\"",
        "",
        "# Existing translation",
        "msgctxt \"menu\"",
        "msgid \"Wait for {name}\"",
        "msgstr \"기존 {name}\"",
        ""
    ).joinToString("\r\n")
    @Test fun realPoScanDraftApprovalAndRestorePreserveHeaderSourceContextAndExistingKorean() {
        val root=temp.newFolder("game")
        val path="locale/ko/messages.po"
        val target=root.resolve(path).apply { parentFile!!.mkdirs(); writeText("\uFEFF"+catalog) }
        val projectDir=temp.newFolder("projects")
        val backups=temp.newFolder("backups")
        val original=target.readBytes()
        val scan=KoreanBuild.scan(root,"한패 만들어줘",null) {}
        assertEquals(listOf(path),scan.tables.map { it.path })
        assertEquals(1,scan.tables.single().count)
        assertTrue(scan.details.contains("MO 변환"))
        val summary=KoreanBuild.draftFromScan(root,projectDir,scan,scan.tables.single(),{}, {}) { source ->
            assertEquals("Wait for {name}",source)
            "\"대기\" {name}"
        }
        assertEquals(1,summary.ready)
        assertEquals(0,summary.failed)
        assertArrayEquals(original,target.readBytes())
        val project=KoreanBuild.projectFile(projectDir,root,path).inputStream().use { KoreanProperties.decode(it,path) }
        val preview=KoreanDrafts.preview(target.readText(),project)
        val expected=("\uFEFF"+catalog).replace("msgid \"Wait for {name}\"\r\nmsgstr \"\"","msgid \"Wait for {name}\"\r\nmsgstr \"\\\"대기\\\" {name}\"")
        assertEquals(expected,preview.rendered)
        val backup=GamePatchStore.apply(root,path,original,preview.rendered.toByteArray(),backups)
        assertEquals(expected,target.readText())
        assertTrue(LanguageTable.parse(path,target.readText()).isEmpty())
        GamePatchStore.restore(root,backup,path)
        assertArrayEquals(original,target.readBytes())
    }

    @Test fun rejectOtherLocaleAmbiguousPluralFuzzyAndDuplicateContext() {
        val path="locale/ko/messages.po"
        val row="msgid \"Wait for {name}\"\r\nmsgstr \"\""
        assertTrue(runCatching { LanguageTable.parse(path,catalog.replace("ko_KR","en_US")) }.isFailure)
        assertTrue(runCatching { LanguageTable.parse(path,catalog.replace("UTF-8","ISO-8859-1")) }.isFailure)
        assertTrue(runCatching { LanguageTable.parse(path,catalog.replace(row,"msgid \"Wait for {name}\"\r\nmsgid_plural \"Waits for {name}\"\r\nmsgstr[0] \"\"")) }.isFailure)
        assertTrue(runCatching { LanguageTable.parse(path,catalog.replace("#: menu:1","#, fuzzy")) }.isFailure)
        assertTrue(runCatching { LanguageTable.parse(path,catalog.replace("msgctxt \"menu\"","msgctxt \"dialogue\"")) }.isFailure)
        assertTrue(runCatching { LanguageTable.parse(path,catalog.replace("msgstr \"\"","msgstr notQuoted")) }.isFailure)
        assertFalse(LanguageTable.candidate("locale/ko/messages.mo"))
    }
}
