package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.SessionState
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class GraphicsIniTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun commentedGraphicsSectionsReachReviewAndRestoreExactBytes() {
        val game = temp.newFolder().canonicalFile
        val storage = temp.newFolder().canonicalFile
        val source = "\uFEFF; VSync = false\r\n[Graphics] ; PRIVATE_HEADER\r\n" +
            "  RayTracing = True\t; PRIVATE_COMMENT\r\n" +
            "  MotionBlur = on  # film effect\r\nAudioVolume = 8 ; keep\r\n" +
            "[Account] ; PRIVATE_SECTION\r\nBloom=true\r\n"
        val file = game.resolve("video.ini").apply { writeText(source) }
        val report = GraphicsInventory.inspect(game, null, null)
        assertEquals(listOf("Graphics/RayTracing", "Graphics/MotionBlur"), report.fields.map { it.key })
        val directed = GraphicsInventory.choicesForGoal(report.fields, GraphicsGoal.PERFORMANCE)
        val (prompt, offered) = requireNotNull(GraphicsInventory.actionableExcerpt(report.copy(fields = directed), ""))
        assertFalse("PRIVATE" in prompt || "AudioVolume" in prompt || "film effect" in prompt)
        val proposal = """{"changes":[{"id":1,"value":"False","reason":"광선 추적 부하 감소"},{"id":2,"value":"off","reason":"잔상 효과 끄기"}]}"""
        val changes = GraphicsInventory.parseProposal(proposal, offered, strictChoices = true).map { row ->
            row.copy(field = report.fields.single { it.id == row.field.id })
        }
        assertArrayEquals(source.toByteArray(), file.readBytes())
        fun applyPlan() = UniversalGraphicsChanges.apply(storage, game, null, null, report, changes)
        file.appendText("; changed")
        val stale = assertThrows(com.droiddeck.launcher.session.AppEventLog.ModelFailure::class.java) { applyPlan() }
        assertEquals(com.droiddeck.launcher.session.AppEventLog.Hint.GRAPHICS_STALE,com.droiddeck.launcher.session.AppEventLog.hint(stale))
        assertTrue(stale.cause is IllegalArgumentException)
        assertEquals(source + "; changed", file.readText())
        file.writeText(source)
        val running = SessionState.running
        try {
            SessionState.running = true
            assertThrows(IllegalStateException::class.java) { applyPlan() }
        } finally { SessionState.running = running }
        assertArrayEquals(source.toByteArray(), file.readBytes())
        applyPlan()
        val expected = source.replace("= True", "= False").replace("= on", "= off")
        assertArrayEquals(expected.toByteArray(), file.readBytes())
        UniversalGraphicsChanges.restore(storage, game, null, null)
        assertArrayEquals(source.toByteArray(), file.readBytes())
    }

    @Test fun commentedScalabilityGroupsStayInTheVerifiedPrefix() {
        val game = temp.newFolder().canonicalFile
        val storage = temp.newFolder().canonicalFile
        val profiles = temp.newFolder("compatdata").canonicalFile
        val source = "[ScalabilityGroups] # rendering\nsg.ShadowQuality=4 ; cinematic\nsg.Unknown=4 ; unsupported"
        fun settings(id: String) = profiles.resolve(
            "$id/pfx/drive_c/users/steamuser/AppData/Local/Example/Saved/Config/Windows/GameUserSettings.ini"
        ).apply { parentFile!!.mkdirs(); writeText(source) }
        val target = settings("7654321")
        val other = settings("22")
        val prefix = profiles.resolve("7654321/pfx")
        val report = GraphicsInventory.inspect(game, prefix, "7654321")
        assertTrue(report.prefixVerified)
        assertEquals("ScalabilityGroups/sg.ShadowQuality", report.fields.single().key)
        val offered = GraphicsInventory.choicesForGoal(report.fields, GraphicsGoal.PERFORMANCE)
        assertEquals(listOf("0", "1", "2", "3"), offered.single().choices)
        val output = """{"changes":[{"id":1,"value":"2","reason":"그림자 부하 절감"}]}"""
        assertThrows(IllegalArgumentException::class.java) {
            GraphicsInventory.parseProposal(output.replace("\"2\"", "\"5\""), offered, strictChoices = true)
        }
        val row = GraphicsInventory.parseProposal(output, offered, strictChoices = true).single()
        val changes = listOf(row.copy(field = report.fields.single()))
        val stale = assertThrows(com.droiddeck.launcher.session.AppEventLog.ModelFailure::class.java) {
            UniversalGraphicsChanges.apply(storage, game, profiles.resolve("22/pfx"), "7654321", report, changes)
        }
        assertEquals(com.droiddeck.launcher.session.AppEventLog.Hint.GRAPHICS_STALE,com.droiddeck.launcher.session.AppEventLog.hint(stale))
        assertTrue(stale.cause is IllegalArgumentException)
        assertEquals(source,target.readText())
        assertEquals(source,other.readText())
        UniversalGraphicsChanges.apply(storage, game, prefix, "7654321", report, changes)
        assertEquals(source.replace("Quality=4", "Quality=2"), target.readText())
        assertEquals(source, other.readText())
        UniversalGraphicsChanges.restore(storage, game, prefix, "7654321")
        assertArrayEquals(source.toByteArray(), target.readBytes())
        assertArrayEquals(source.toByteArray(), other.readBytes())
    }

    @Test fun rejectDuplicateMalformedAndUnrelatedValues() {
        val game = temp.newFolder().canonicalFile
        val file = game.resolve("graphics.ini")
        for (text in listOf(
            "[Video] ; display\nVSync=true ; yes\n[video]\nvsync=auto",
            "[Video]\nVSync=true;literal\nBloom=auto ; unsupported",
            "[Video]\n[Account ; incomplete\nRayTracing=true",
            "[Video]\nMotionBlur=\"on ; literal\"\n# VSync=true",
            "[Video]\nRayTracing=1 + 1 ; expression\nBloom=true # VSync=false",
            "[Video]\n/*\nRayTracing=true ; disabled\n*/",
            "[Video]\nDescription=continued\\\nRayTracing=true ; part of text",
            "[Profile2] ; other profile\nRayTracing=true",
            "[Profile2]\nRayTracing=true ; profile"
        )) {
            file.writeText(text)
            assertTrue(GraphicsInventory.inspect(game, null, null).fields.isEmpty())
            assertEquals(text, file.readText())
        }
    }
}
