package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class KoreanPropertiesTest {
    @Test fun placeholderAssistPreservesOrderAndRepeatedVariables() {
        val source = "<b>{name}</b> %d {name}"
        var draft = "안녕 "
        for (part in listOf("<b>", "{name}", "</b>", "%d", "{name}")) {
            assertEquals(part, KoreanProperties.nextPlaceholder(source, draft))
            draft += part
        }
        KoreanProperties.validate(source, draft)
        assertNull(KoreanProperties.nextPlaceholder(source, draft))
        assertNull(KoreanProperties.nextPlaceholder(source, "{name}"))
        assertNull(KoreanProperties.nextPlaceholder(source, "<b>{"))
        assertNull(KoreanProperties.nextPlaceholder(source, "가".repeat(4095)))
    }

    @get:Rule val temp = TemporaryFolder()
    private val path = "en/strings.properties"
    private val source = "# game\r\nhello=Hello {name}!\r\nexit=Exit\r\n"
    private val project = KoreanProperties.Project(path, mapOf(
        "hello" to KoreanProperties.Translation(KoreanProperties.digest("Hello {name}!"), "안녕 {name}!"),
        "exit" to KoreanProperties.Translation(KoreanProperties.digest("Exit"), "종료")
    ))

    @Test fun roundTripUpdateInstallRestore() {
        val root = temp.newFolder()
        val game = root.resolve(path)
        game.parentFile.mkdirs()
        val updated = source.replace("Exit", "Go back") + "enter=Enter\r\n"
        game.writeText(updated)
        val artifact = temp.newFile()
        KoreanProperties.save(artifact, project)
        val loaded = artifact.inputStream().use { KoreanProperties.decode(it, path) }
        val result = KoreanProperties.render(updated, loaded)
        assertEquals(updated.replace("Hello", "안녕"), result)
        val backup = GamePatchStore.apply(root, path, updated.toByteArray(), result.toByteArray(), temp.newFolder())
        assertEquals(result, game.readText())
        GamePatchStore.restore(root, backup, path)
        assertEquals(updated, game.readText())
    }

    @Test fun rejectsAmbiguousFilesAndDamagedTokens() {
        for (input in listOf("a=a\na=b", "a=x\\ny", "a:hello", "a= x")) {
            assertThrows(RuntimeException::class.java) { KoreanProperties.parse(input) }
        }
        for (translation in listOf("안녕", "안녕 {other}", "안녕 {name}\n!", "안녕 {name}%")) {
            assertThrows(IllegalArgumentException::class.java) { KoreanProperties.validate("Hi {name}", translation) }
        }
    }

    @Test fun numericPercentagesArePreservedWithVariablesAndRealFormatTokens() {
        val source = "Damage +10.5% to {target}; refund 1,000% (%d uses, %% shown)"
        val translated = "피해 +10.5% 증가 {target}; 1,000% 환급 (%d회, %% 표시)"
        KoreanProperties.validate(source, translated)
        KoreanProperties.validate("HP 50% remaining", "체력 50%남음")
        assertEquals("+10.5%", KoreanProperties.nextPlaceholder(source, "피해 "))
        for (invalid in listOf(
            translated.replace("+10.5%", "-10.5%"),
            translated.replace("1,000%", "1000%"),
            translated.replace("+10.5%", "+11%"),
            translated.replace("%d", "%s"),
        )) {
            assertThrows(IllegalArgumentException::class.java) { KoreanProperties.validate(source, invalid) }
        }
        for (ambiguous in listOf("Rate %", "Rate 10%2", "Rate 10%_")) {
            assertThrows(IllegalArgumentException::class.java) { KoreanProperties.validate(ambiguous, "비율 10%") }
        }
        val original = "damage=Damage +10.5% to {target}\r\n"
        val patch = KoreanProperties.Project(path, mapOf(
            "damage" to KoreanProperties.Translation(KoreanProperties.digest("Damage +10.5% to {target}"), "피해 +10.5% 증가 {target}")
        ))
        assertEquals("damage=피해 +10.5% 증가 {target}\r\n", KoreanProperties.render(original, patch))
    }

    @Test fun rejectsWrongTargetAndTrailingData() {
        val bytes = KoreanProperties.encode(project)
        assertThrows(IllegalArgumentException::class.java) { KoreanProperties.decode(bytes.inputStream(), "other") }
        assertThrows(IllegalArgumentException::class.java) { KoreanProperties.decode((bytes + 1.toByte()).inputStream(), path) }
    }

    @Test fun discoverySkipsSavesAndSymlinks() {
        val root = temp.newFolder()
        root.resolve("savegames").mkdir()
        root.resolve("savegames/GameUserSettings.ini").writeText("x=1")
        root.resolve("latest.log").writeText("log")
        Files.createSymbolicLink(root.resolve("external").toPath(), temp.newFolder().toPath())
        assertEquals(listOf("latest.log"), FolderUsage.inspect(root).inputs)
        assertThrows(IllegalArgumentException::class.java) { GamePatchStore.source(root, "external/test.ini") }
    }
}
