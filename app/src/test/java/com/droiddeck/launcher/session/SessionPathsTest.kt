package com.droiddeck.launcher.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class SessionPathsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun dir(name: String) = tmp.newFolder(name)

    @Test fun bothNamingsAreSessionFolders() {
        assertTrue(SessionPaths.isSessionFolder(dir("2026-10-01-03-steam")))
        assertTrue(SessionPaths.isSessionFolder(dir("2026-10-01-12-retroarch")))
        assertTrue(SessionPaths.isSessionFolder(dir("session-20260930-180642")))
        assertTrue(SessionPaths.isSessionFolder(dir("session-20260930-180642-2")))
    }

    @Test fun otherFoldersAndFilesAreNot() {
        assertFalse(SessionPaths.isSessionFolder(dir("tools")))
        assertFalse(SessionPaths.isSessionFolder(dir("backup-test")))
        assertFalse(SessionPaths.isSessionFolder(dir("2026-10-01")))
        assertFalse(SessionPaths.isSessionFolder(tmp.newFile("2026-10-01-01-steam.zip")))
    }

    @Test fun foldersSortByDayThenNumber() {
        val folders = listOf(
            dir("2026-10-01-10-desktop"), dir("session-20260930-180642"), dir("2026-10-01-02-steam"),
            dir("session-20261001-063000"), dir("2026-09-30-01-steam"), dir("2026-10-01-01-steam"),
        )
        assertEquals(
            listOf(
                "session-20260930-180642", "2026-09-30-01-steam", "session-20261001-063000",
                "2026-10-01-01-steam", "2026-10-01-02-steam", "2026-10-01-10-desktop",
            ),
            folders.sortedWith(SessionPaths.chronological).map { it.name },
        )
    }

    @Test fun labelsBecomeShortLowercaseWords() {
        assertEquals("steam", SessionPaths.slug("steam"))
        assertEquals("dolphin-emulator", SessionPaths.slug("Dolphin Emulator"))
        assertEquals("org-telegram-desktop", SessionPaths.slug("org.telegram.desktop"))
        assertEquals("a-very-long-program-name", SessionPaths.slug("A very long program name that keeps going"))
        assertEquals("session", SessionPaths.slug("!!!"))
    }

    @Test fun temporaryCleanupIsLimitedToDirectSessionChildren() {
        val cache = dir("cache")
        val parent = File(cache, "session-logs").apply { mkdir() }
        val valid = File(parent, "2026-11-29-01-steam").apply { mkdir() }
        val unrelated = File(cache, "2026-11-29-02-steam").apply { mkdir() }
        val prefixSibling = dir("cache-other")
        val external = File(prefixSibling, "2026-11-29-03-steam").apply { mkdir() }
        val nested = File(valid, "2026-11-29-04-steam").apply { mkdir() }
        assertTrue(SessionPaths.isTemporarySession(cache, valid))
        assertFalse(SessionPaths.isTemporarySession(cache, unrelated))
        assertFalse(SessionPaths.isTemporarySession(cache, external))
        assertFalse(SessionPaths.isTemporarySession(cache, nested))
        assertFalse(SessionPaths.isTemporarySession(cache, parent))
    }

    @Test fun temporaryCleanupRejectsLinkedParentAndLinkedSession() {
        val cache = dir("cache")
        val outside = dir("outside")
        val data = File(outside, "2026-11-29-01-steam").apply { mkdir() }
        val parent = File(cache, "session-logs")
        Files.createSymbolicLink(parent.toPath(), outside.toPath())
        assertFalse(SessionPaths.isTemporarySession(cache, File(parent, data.name)))
        Files.delete(parent.toPath())
        assertTrue(parent.mkdir())
        val alias = File(parent, data.name)
        Files.createSymbolicLink(alias.toPath(), data.toPath())
        assertFalse(SessionPaths.isTemporarySession(cache, alias))
        assertTrue(data.isDirectory)
    }

}
