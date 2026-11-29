package com.droiddeck.launcher.session

import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LogMigrationTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun vacantSameStoreEntryMovesWithoutChangingContents() {
        val source = tmp.newFolder("legacy").resolve("audio.log").apply { writeText("log") }
        val destination = tmp.newFolder("private").resolve("audio.log")
        assertTrue(LogMigration.moveIfVacant(source, destination))
        assertFalse(source.exists())
        assertEquals("log", destination.readText())
    }

    @Test fun conflictingFileAndDirectoryStayUnchanged() {
        val legacy = tmp.newFolder("legacy")
        val privateDir = tmp.newFolder("private")
        val source = legacy.resolve("audio.log").apply { writeText("legacy") }
        val dest = privateDir.resolve("audio.log").apply { writeText("private") }
        assertFalse(LogMigration.moveIfVacant(source, dest))
        assertEquals("legacy", source.readText())
        assertEquals("private", dest.readText())
        val tools = legacy.resolve("tools").apply { mkdir() }
        tools.resolve("a.log").writeText("original")
        val existing = privateDir.resolve("tools").apply { mkdir() }
        existing.resolve("a.log").writeText("existing")
        assertFalse(LogMigration.moveIfVacant(tools, existing))
        assertEquals("original", tools.resolve("a.log").readText())
        assertEquals("existing", existing.resolve("a.log").readText())
    }

    @Test fun sourceAndDestinationLinksAreNotMigrated() {
        val root = tmp.newFolder()
        val original = root.resolve("original").apply { writeText("keep") }
        val sourceLink = root.resolve("source.log")
        Files.createSymbolicLink(sourceLink.toPath(), original.toPath())
        val dest = root.resolve("moved.log")
        assertFalse(LogMigration.moveIfVacant(sourceLink, dest))
        assertTrue(Files.isSymbolicLink(sourceLink.toPath()))
        assertFalse(dest.exists())
        val source = root.resolve("source2.log").apply { writeText("source") }
        val broken = root.resolve("broken.log")
        Files.createSymbolicLink(broken.toPath(), root.resolve("absent").toPath())
        assertFalse(LogMigration.moveIfVacant(source, broken))
        assertTrue(Files.isSymbolicLink(broken.toPath()))
        assertEquals("source", source.readText())
        assertEquals("keep", original.readText())
    }

    @Test fun linkedDestinationParentIsRejected() {
        val root = tmp.newFolder()
        val actual = root.resolve("actual").apply { mkdir() }
        val link = root.resolve("link")
        Files.createSymbolicLink(link.toPath(), actual.toPath())
        val source = root.resolve("source.log").apply { writeText("keep") }
        assertFalse(LogMigration.moveIfVacant(source, link.resolve("source.log")))
        assertEquals("keep", source.readText())
        assertTrue(actual.listFiles()!!.isEmpty())
    }
}
