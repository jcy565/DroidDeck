package com.droiddeck.launcher.files

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class GraphicsInventoryTest {
    @get:Rule val temp = TemporaryFolder()
    private fun put(root: File, path: String, value: String) = root.resolve(path).apply {
        parentFile!!.mkdirs()
        writeText(value)
    }

    @Test fun discoversActualFieldsAcrossFormatsAndOnlyVerifiedPrefixWithoutSaveData() {
        val root = temp.newFolder("game").canonicalFile
        val ini = put(root,"config/graphics.ini","[Graphics]\nShadowQuality=3\nTextureQuality=2\nPassword=PRIVATE_FIXTURE\n")
        val json = put(root,"display.json","""{"graphics":{"VSync":true,"ShadowQuality":4},"account":{"RenderScale":100},"name":"PRIVATE_FIXTURE"}""")
        put(root,"saves/graphics.ini","[Graphics]\nShadowQuality=5")
        put(root,"credentials/settings.ini","[Graphics]\nShadowQuality=5")
        val prefix = temp.newFolder("steamapps").resolve("compatdata/1145350/pfx").apply { mkdirs() }
        val settings = put(prefix,"drive_c/users/steamuser/Saved Games/Game/GlobalSettingsWin.sjson","{\n VSync = false\n RenderScale = 100\n}\n")
        put(prefix,"drive_c/users/steamuser/Saved Games/Game/Profile1.sav","Secret=PRIVATE_FIXTURE")
        val other = prefix.parentFile!!.parentFile!!.resolve("22/pfx").apply { mkdirs() }
        put(other,"drive_c/users/steamuser/Documents/video.ini","VSync=true")
        val report = GraphicsInventory.inspect(root,prefix,"1145350")
        assertTrue(report.prefixVerified)
        assertEquals(setOf("3","2","true","4","false","100"),report.fields.map { it.current }.toSet())
        assertTrue(report.fields.none { it.file.contains("saves",true) || it.key.contains("account",true) })
        val (prompt,offered) = GraphicsInventory.excerpt(report,"RAM 3 GB, real FPS not measured")
        assertEquals(report.fields,offered)
        assertFalse(prompt.contains("PRIVATE_FIXTURE"))
        assertFalse(prompt.contains(root.path))
        assertFalse(prompt.contains("Profile1"))
        assertTrue(prompt.contains("ShadowQuality=3"))
        assertTrue(prompt.contains("RenderScale=100"))
        assertFalse(GraphicsInventory.inspect(root,other,"1145350").prefixVerified)
        assertEquals(4,GraphicsInventory.inspect(root,other,"1145350").fields.size)
        assertTrue(ini.readText().contains("PRIVATE_FIXTURE"))
        assertTrue(json.readText().contains("ShadowQuality"))
        assertTrue(settings.readText().contains("RenderScale = 100"))
    }

    @Test fun acceptsModelChoiceOnlyForObservedSafeNumericAndBooleanFields() {
        val root = temp.newFolder("example").canonicalFile
        put(root,"graphics.ini","ShadowQuality=4\nVSync=true\nResolutionWidth=1920\nResolutionHeight=1080\n")
        put(root,"video.json","""{"ShadowQuality":2,"ShadowQuality":4}""")
        val report = GraphicsInventory.inspect(root,null,null)
        assertEquals(4,report.fields.size)
        val shadow = report.fields.single { it.key == "ShadowQuality" }
        val sync = report.fields.single { it.key == "VSync" }
        val width = report.fields.single { it.kind == "width" }
        val valid = """{"changes":[{"id":${shadow.id},"value":"2","reason":"그림자 부하를 줄여요"},{"id":${sync.id},"value":"false","reason":"동기화를 조정해요"}]}"""
        val changes = GraphicsInventory.parseProposal(valid,report.fields)
        assertEquals(listOf("2","false"),changes.map { it.proposed })
        assertTrue(runCatching { GraphicsInventory.parseProposal(valid.replace("\"value\":\"2\"","\"value\":\"20\""),report.fields) }.isFailure)
        assertTrue(runCatching { GraphicsInventory.parseProposal(valid.replace("\"id\":${shadow.id}","\"id\":999"),report.fields) }.isFailure)
        assertTrue(runCatching { GraphicsInventory.parseProposal(valid.replace("\"value\":\"false\"","\"value\":\"1\""),report.fields) }.isFailure)
        assertTrue(runCatching { GraphicsInventory.parseProposal("""{"changes":[{"id":${width.id},"value":"1280","reason":"축소"}]}""",report.fields) }.isFailure)
        assertTrue(GraphicsInventory.parseProposal("""{"changes":[]}""",report.fields).isEmpty())
        val changed = root.resolve("graphics.ini")
        changed.writeText(changed.readText().replace("ShadowQuality=4","ShadowQuality=1"))
        val updated = GraphicsInventory.inspect(root,null,null)
        assertNotEquals(GraphicsInventory.excerpt(report,"same").first,GraphicsInventory.excerpt(updated,"same").first)
    }
}
