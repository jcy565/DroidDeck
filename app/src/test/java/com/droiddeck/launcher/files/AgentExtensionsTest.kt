package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class AgentExtensionsTest {
    private fun fixture(fn: (File) -> Unit) {
        val root = Files.createTempDirectory("ai-test").toFile()
        try { fn(root) } finally { root.deleteRecursively() }
    }

    @Test fun rankedSearchAndReadOnlyArchive() = fixture { root ->
        repeat(30) { File(root,"settings$it.ini").writeText("fps=30") }
        val zip = File(root,"game.jar")
        ZipOutputStream(zip.outputStream()).use { out ->
            for (name in listOf("locales/ko.properties","../escape.json","accounts.json")) {
                out.putNextEntry(ZipEntry(name))
                out.write("never inflate".toByteArray())
                out.closeEntry()
            }
        }
        var i = 0
        GameAgent.run(root, "game", {}, {}) { observation ->
            when (i++) {
                0 -> """{"tool":"search_files","query":"game.jar"}"""
                1 -> {
                    assertTrue(observation.contains("1=game.jar"))
                    """{"tool":"inspect_archive_metadata","id":1}"""
                }
                else -> {
                    assertTrue(observation.contains("locales/ko.properties"))
                    assertFalse(observation.contains("escape.json") || observation.contains("accounts.json") || observation.contains("never inflate"))
                    "확인"
                }
            }
        }
        assertEquals(3,i)
        zip.writeBytes(byteArrayOf(80,75,3,4))
        assertTrue(runCatching { ArchiveEvidence.inspect(root,zip.name) }.isFailure)
    }

    @Test fun layerDependenciesAndRollback() = fixture { root ->
        val file = File(root,"game.ini")
        val projects = File(root,"projects")
        val backups = File(root,"backups")
        file.writeText("fps=60")
        fun plan(fps: Int) = ModStudio.parse(file.name,file.readText(),"""{"section":null,"updates":{"fps":"$fps"}}""")
        val first = plan(30)
        val a = ModLayers.install(projects,backups,root,first,"A")
        assertTrue(runCatching { ModLayers.install(projects,backups,root,first,"A") }.isFailure)
        val b = ModLayers.install(projects,backups,root,plan(45),"B")
        assertTrue(ModLayers.summary(projects,root,file.name).contains("2순위"))
        assertTrue(runCatching { GamePatchStore.restore(root,a) }.isFailure)
        GamePatchStore.restore(root,b)
        assertEquals("fps=30",file.readText())
        GamePatchStore.restore(root,a)
        assertTrue(ModLayers.summary(projects,root,file.name).contains("0개"))
        file.writeText("fps=90")
        assertTrue(runCatching { ModLayers.install(projects,backups,root,plan(30),"C") }.isFailure)
    }

    @Test fun approvalRecoveryNeverExecutesAPatch() = fixture { root ->
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val journal = AgentJournal(context,root.path)
        val file = File(root,"game.ini").apply { writeText("fps=60") }
        val plan = ModStudio.parse(file.name,file.readText(),"""{"section":null,"updates":{"fps":"30"}}""")
        journal.write("one",AgentJournal.State.WAITING_APPROVAL,plan)
        val reopened = AgentJournal(context,root.path)
        assertEquals("one",reopened.resume(root)?.id)
        assertEquals("fps=60",file.readText())
        file.writeText("fps=45")
        assertTrue(runCatching { reopened.resume(root) }.isFailure)
        journal.write("one",AgentJournal.State.VERIFYING,plan)
        file.writeText("fps=30")
        assertNull(reopened.resume(root))
        assertEquals("fps=30",file.readText())
    }
}
