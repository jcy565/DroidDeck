package com.droiddeck.launcher.files

import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppDocumentBoundaryTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun rootCannotBeRenamedMovedOrDeleted() {
        val root = tmp.newFolder("app")
        val child = File(root, "game.ini").apply { writeText("keep") }
        assertThrows(FileNotFoundException::class.java) {
            AppDocumentBoundary.requireMutable(root, root.canonicalPath)
        }
        AppDocumentBoundary.requireMutable(child, root.canonicalPath)
        assertEquals("keep", child.readText())
    }

    @Test fun namesMustBeSingleNonemptyDocumentNames() {
        val parent = tmp.newFolder("games")
        listOf("", " ", ".", "..", "nested/file", "nested\\file", "bad\u0000name").forEach {
            assertThrows(FileNotFoundException::class.java) {
                AppDocumentBoundary.child(parent, it)
            }
        }
        assertEquals(File(parent, "game settings.ini"), AppDocumentBoundary.child(parent, "game settings.ini"))
    }

    @Test fun anExistingDanglingLinkIsNotAnAvailableDestination() {
        val parent = tmp.newFolder("documents")
        val link = File(parent, "link")
        assumeTrue(runCatching { Files.createSymbolicLink(link.toPath(), File("missing").toPath()) }.isSuccess)
        assertTrue(AppDocumentBoundary.exists(link))
        assertFalse(AppDocumentBoundary.exists(File(parent, "new-file")))
    }
}
