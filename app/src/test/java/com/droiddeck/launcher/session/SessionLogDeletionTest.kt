package com.droiddeck.launcher.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class SessionLogDeletionTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun ordinarySessionTreeIsDeleted() {
        val session = tmp.newFolder("2026-11-29-01-steam")
        File(session, "nested").mkdir()
        File(session, "nested/game.log").writeText("log")
        assertTrue(SessionPaths.isSessionFolder(session))
        assertTrue(SessionLogTree.delete(session))
        assertFalse(session.exists())
    }

    @Test fun linkedSessionRootIsRejectedWithoutDeletingTarget() {
        val target = tmp.newFolder("outside")
        val data = File(target, "keep.txt").apply { writeText("keep") }
        val alias = File(tmp.root, "2026-11-29-02-steam")
        Files.createSymbolicLink(alias.toPath(), target.toPath())
        assertFalse(SessionPaths.isSessionFolder(alias))
        assertFalse(SessionLogTree.delete(alias))
        assertTrue(Files.isSymbolicLink(alias.toPath()))
        assertEquals("keep", data.readText())
    }

    @Test fun nestedLinksAreRemovedWithoutDeletingTargets() {
        val session = tmp.newFolder("2026-11-29-03-steam")
        val outside = tmp.newFolder("outside")
        val data = File(outside, "keep.txt").apply { writeText("keep") }
        Files.createSymbolicLink(File(session, "linked-dir").toPath(), outside.toPath())
        Files.createSymbolicLink(File(session, "linked-file").toPath(), data.toPath())
        Files.createSymbolicLink(File(session, "cycle").toPath(), session.toPath())
        Files.createSymbolicLink(File(session, "broken").toPath(), File(outside, "missing").toPath())
        assertTrue(SessionLogTree.delete(session))
        assertFalse(session.exists())
        assertEquals("keep", data.readText())
        assertTrue(outside.isDirectory)
    }

    @Test fun missingOrNonDirectoryRootIsRejected() {
        val ordinary = tmp.newFile("ordinary.log").apply { writeText("keep") }
        assertFalse(SessionLogTree.delete(ordinary))
        assertFalse(SessionLogTree.delete(File(tmp.root, "missing")))
        assertEquals("keep", ordinary.readText())
    }

    @Test fun statsCountOnlyRegularFilesInsideSession() {
        val session = tmp.newFolder("2026-11-29-05-steam")
        val outside = tmp.newFolder("outside")
        val data = File(outside, "other.log").apply { writeText("unrelated") }
        File(session, "nested").mkdir()
        File(session, "nested/game.log").writeText("abc")
        File(session, "own.log").writeText("de")
        Files.createSymbolicLink(File(session, "linked-dir").toPath(), outside.toPath())
        Files.createSymbolicLink(File(session, "linked-file").toPath(), data.toPath())
        Files.createSymbolicLink(File(session, "cycle").toPath(), session.toPath())
        assertEquals(5L, SessionLogTree.stats(session).sizeBytes)
        assertEquals("unrelated", data.readText())
    }

    @Test fun statsRejectLinkedAndMissingRoots() {
        val outside = tmp.newFolder("outside")
        File(outside, "other.log").writeText("unrelated")
        val alias = File(tmp.root, "2026-11-29-06-steam")
        Files.createSymbolicLink(alias.toPath(), outside.toPath())
        assertEquals(SessionLogTree.Stats(0L, 0L), SessionLogTree.stats(alias))
        assertEquals(SessionLogTree.Stats(0L, 0L), SessionLogTree.stats(File(tmp.root, "missing")))
    }

}
