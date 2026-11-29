package com.droiddeck.launcher.session

import com.droiddeck.launcher.core.LogRedactor
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class SessionLogScrubBoundaryTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun linkedDirectoryAndFileDoNotModifyOutsideData() {
        val session = tmp.newFolder("session")
        val outside = tmp.newFolder("outside")
        val original = "sessionid=abcdef123456\n"
        val data = File(outside, "other.log").apply { writeText(original) }
        Files.createSymbolicLink(File(session, "linked-dir").toPath(), outside.toPath())
        Files.createSymbolicLink(File(session, "linked.log").toPath(), data.toPath())
        val own = File(session, "own.log").apply { writeText(original) }
        assertFalse(SessionArtifacts.scrubAndMark(session))
        assertEquals(original, data.readText())
        assertFalse(own.readText().contains("abcdef123456"))
        assertFalse(File(session, SessionArtifacts.SCRUBBED_TREE_MARKER).exists())
    }

    @Test fun existingTemporaryLinkIsNotWrittenOrRemoved() {
        val session = tmp.newFolder("session")
        val original = "sessionid=abcdef123456\n"
        val log = File(session, "own.log").apply { writeText(original) }
        val target = tmp.newFile("outside.txt").apply { writeText("keep") }
        val link = File(session, ".own.log.scrub")
        Files.createSymbolicLink(link.toPath(), target.toPath())
        assertFalse(SessionArtifacts.scrubAndMark(session))
        assertEquals("keep", target.readText())
        assertEquals(original, log.readText())
        assertTrue(Files.isSymbolicLink(link.toPath()))
    }

    @Test fun linkedRootIsRejectedWithoutChangingOutsideMarkers() {
        val outside = tmp.newFolder("outside")
        val marker = File(outside, ".scrubbed-r${LogRedactor.RULES_VERSION}").apply { writeText("keep") }
        val alias = File(tmp.root, "session")
        Files.createSymbolicLink(alias.toPath(), outside.toPath())
        assertFalse(SessionArtifacts.scrubAndMark(alias))
        assertEquals("keep", marker.readText())
    }
}
