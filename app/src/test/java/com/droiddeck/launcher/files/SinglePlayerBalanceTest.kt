package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SinglePlayerBalanceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun reviewIsBoundToOneGameAndRestoreRequiresTheInstalledBytes() {
        val root = temp.newFolder("game")
        val other = temp.newFolder("other")
        val files = temp.newFolder("work")
        val text = "[singleplayer]\r\nhealth=80\r\narmor=20\r\n"
        val game = root.resolve(SinglePlayerBalance.PATH).apply { parentFile!!.mkdirs(); writeText(text) }
        val untouched = other.resolve(SinglePlayerBalance.PATH).apply { parentFile!!.mkdirs(); writeText(text) }
        val mod = SinglePlayerBalance
        val plan = mod.preview(root, files)
        assertEquals("체력 80 → 160", plan.label)
        assertEquals(text, game.readText())
        assertTrue(runCatching { mod.approve(other, files, plan) }.isFailure)
        mod.approve(root, files, plan)
        val installed = text.replace("80", "160")
        assertEquals(installed, game.readText())
        assertTrue(runCatching { mod.approve(root, files, plan) }.isFailure)
        val disable = mod.preview(root, files)
        assertEquals("체력 160 → 80", disable.label)
        game.appendText("price=12\r\n")
        assertTrue(runCatching { mod.approve(root, files, disable) }.isFailure)
        assertTrue(runCatching { mod.preview(root, files) }.isFailure)
        game.writeText(installed)
        mod.approve(root, files, disable)
        assertArrayEquals(text.toByteArray(), game.readBytes())
        assertArrayEquals(text.toByteArray(), untouched.readBytes())
        assertNull(mod.preview(root, files).backup)
    }

    @Test fun rejectsUnsupportedOrAmbiguousData() {
        val root = temp.newFolder("game")
        val files = temp.newFolder("work")
        val target = root.resolve(SinglePlayerBalance.PATH).apply { parentFile!!.mkdirs() }
        for (text in listOf("[online]\nhealth=20", "[singleplayer]\nhealth=1\nhealth=2",
                "[singleplayer]\nhealth=1\ncommand=1", "[singleplayer]\nhealth=500000",
                "[singleplayer]\nhealth=20\n[network]\nprice=1")) {
            target.writeText(text)
            assertTrue(runCatching { SinglePlayerBalance.preview(root, files) }.isFailure)
            assertEquals(text, target.readText())
        }
    }
}
