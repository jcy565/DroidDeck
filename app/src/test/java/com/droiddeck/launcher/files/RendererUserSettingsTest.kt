package com.droiddeck.launcher.files

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class RendererUserSettingsTest {
    @get:Rule val temp = TemporaryFolder()
    private val documents = "drive_c/users/steamuser/Documents"
    private val original = "\uFEFF[Rendering]\r\nBloom=true\r\nShadowQuality=3\r\nVSync=1\r\n" +
        "RayTracing=on\r\nUnknown.Bloom=true\r\nDriver=auto\r\n[Input]\r\nMotionBlur=true\r\n"

    private fun put(root: File, path: String, text: String = original) =
        root.resolve(path).apply { parentFile!!.mkdirs(); writeText(text) }

    @Test fun onlyApprovedRendererFileChangesAndRestoresExactly() {
        val root = temp.newFolder("game").canonicalFile
        val storage = temp.newFolder("backup").canonicalFile
        val prefix = temp.newFolder("compatdata","123","pfx").canonicalFile
        val target = put(prefix,"$documents/Example/dx12user.settings")
        val sibling = put(prefix,"$documents/Example/user.settings","[Display]\nBloom=true")
        val other = put(prefix,"$documents/Example/DX11USER.SETTINGS")
        val report = GraphicsInventory.inspect(root,prefix,"123")
        assertEquals(setOf("Example/dx12user.settings","Example/user.settings","Example/DX11USER.SETTINGS"),
            report.fields.map { it.file }.toSet())
        assertEquals(3,report.fields.size)
        val field = report.fields.single { it.file.endsWith("/dx12user.settings") }
        assertEquals("Rendering/Bloom",field.key)
        val choices = GraphicsInventory.choicesForGoal(report.fields,GraphicsGoal.PERFORMANCE)
        val (prompt, offered) = requireNotNull(GraphicsInventory.actionableExcerpt(report.copy(fields=choices),"unknown"))
        assertTrue(prompt.contains("dx12user.settings"))
        assertFalse(prompt.contains("Example"))
        assertFalse(prompt.contains("Driver"))
        val response = """{"changes":[{"id":${field.id},"value":"false","reason":"블룸 부하 감소 예상"}]}"""
        val changes = GraphicsInventory.parseProposal(response,offered,strictChoices=true).map { it.copy(field=field) }
        assertArrayEquals(original.toByteArray(),target.readBytes())
        val untouched = sibling.readBytes()
        fun apply() = UniversalGraphicsChanges.apply(storage,root,prefix,"123",report,changes)
        target.appendText("\r\n")
        val stale = assertThrows(com.droiddeck.launcher.session.AppEventLog.ModelFailure::class.java) { apply() }
        assertEquals(com.droiddeck.launcher.session.AppEventLog.Hint.GRAPHICS_STALE,com.droiddeck.launcher.session.AppEventLog.hint(stale))
        assertTrue(stale.cause is IllegalArgumentException)
        assertEquals(original + "\r\n",target.readText())
        assertArrayEquals(untouched,sibling.readBytes())
        target.writeText(original)
        apply()
        assertArrayEquals(original.replaceFirst("Bloom=true","Bloom=false").toByteArray(),target.readBytes())
        assertArrayEquals(untouched,sibling.readBytes())
        assertArrayEquals(original.toByteArray(),other.readBytes())
        UniversalGraphicsChanges.restore(storage,root,prefix,"123")
        assertArrayEquals(original.toByteArray(),target.readBytes())
    }

    @Test fun prefixAndNameAndScalarGuardsAreAllRequired() {
        val root = temp.newFolder("install").canonicalFile
        val prefix = temp.newFolder("compatdata","123","pfx").canonicalFile
        val outside = put(root,"Example/dx12user.settings")
        put(prefix,"$documents/dx12user.settings")
        put(prefix,"drive_c/users/steamuser/AppData/Local/Example/dx12user.settings")
        put(prefix,"$documents/Saves/dx12user.settings")
        for (name in listOf("dx13user.settings","moddx12user.settings","dx12user.settings.bak","dx12user.settings.old"))
            put(prefix,"$documents/Example/$name")
        put(prefix,"$documents/Duplicate/dx12user.settings","[Rendering]\nBloom=true\nbloom=false")
        put(prefix,"$documents/Numbers/dx12user.settings","[Rendering]\nGrassDensity=900\nShadowQuality=4\nVSync=0")
        Files.createSymbolicLink(prefix.resolve("$documents/Example/dx12user.settings").toPath(),outside.toPath())
        val observed = GraphicsInventory.inspect(root,prefix,"123").fields.single()
        assertEquals("Numbers/dx12user.settings",observed.file)
        assertEquals("Rendering/GrassDensity",observed.key)
        assertEquals("observed_detail",observed.kind)
        assertTrue(GraphicsInventory.choicesForGoal(listOf(observed),GraphicsGoal.PERFORMANCE).single().choices.isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            GraphicsInventory.parseProposal("""{"changes":[{"id":${observed.id},"value":"600","reason":"밀도 감소"}]}""",listOf(observed),combined=true)
        }
        put(prefix,"$documents/Approved/dx12user.settings")
        assertTrue(GraphicsInventory.inspect(root,prefix,"124").fields.isEmpty())
        val verified = GraphicsInventory.inspect(root,prefix,"123").fields
        assertEquals(setOf("Approved/dx12user.settings","Numbers/dx12user.settings"),verified.map { it.file }.toSet())
        assertEquals("Rendering/Bloom",verified.single { it.kind != "observed_detail" }.key)
        assertEquals("Rendering/GrassDensity",verified.single { it.kind == "observed_detail" }.key)
    }
}
