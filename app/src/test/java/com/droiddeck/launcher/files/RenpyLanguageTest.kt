package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RenpyLanguageTest {
    private val path = "game/tl/korean/script.rpy"
    private val original = """translate korean intro:
    # e "Hello"
    e ""

translate korean strings:
    old "Start"
    new ""

    old "Exit"
    new "Exit"

"""
    @Test fun generatedDialogueAndMenuPreserveStructure() {
        val rows = LanguageTable.parse(path, original)
        assertEquals(listOf("Hello","Start","Exit"),rows.map { it.source })
        val project = KoreanProperties.Project(path, mapOf(rows[0].key to KoreanProperties.Translation(
            KoreanProperties.digest("Hello"),"안녕"), rows[1].key to KoreanProperties.Translation(
            KoreanProperties.digest("Start"),"시작")))
        assertEquals(original.replace("e \"\"","e \"안녕\"").replaceFirst("new \"\"","new \"시작\""),
            LanguageTable.render(original,project))
        assertEquals(original,LanguageTable.render(original,project.copy(rows=emptyMap())))
    }
    @Test fun rejectsScriptsAndSyntaxChanges() {
        assertFalse(RenpyLanguage.supports("game/script.rpy"))
        assertTrue(runCatching { LanguageTable.parse(path, original.replace("e \"\"","jump \"\"")) }.isFailure)
        assertTrue(runCatching { RenpyLanguage.validateRewrite(path,original,original.replace("old \"Start\"","old \"Other\"")) }.isFailure)
        assertTrue(runCatching { RenpyLanguage.validateValue("[player]") }.isFailure)
    }
    @Test fun patchStoreBacksUpAndRestores() {
        val root = Files.createTempDirectory("renpy-test").toFile()
        try {
            val file = File(root,path)
            file.parentFile!!.mkdirs()
            file.writeText(original)
            val translated = original.replace("e \"\"","e \"안녕\"")
            val backup = GamePatchStore.apply(root,path,original.toByteArray(),translated.toByteArray(),File(root,"backup"))
            assertEquals(translated,file.readText())
            GamePatchStore.restore(root,backup,path)
            assertEquals(original,file.readText())
        } finally { root.deleteRecursively() }
    }
}
