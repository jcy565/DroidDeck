package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.concurrent.CancellationException

class ArchiveLanguageScanTest {
    private fun fixture(fn: (File) -> Unit) {
        val root = Files.createTempDirectory("archive-localization").toFile()
        try { fn(root) } finally { root.deleteRecursively() }
    }
    private fun write(root: File, rows: Map<String, String>): File =
        File(root, "game.jar").also { file ->
            ZipOutputStream(file.outputStream()).use { out ->
                rows.forEach { (name, value) ->
                    out.putNextEntry(ZipEntry(name))
                    out.write(value.toByteArray())
                    out.closeEntry()
                }
            }
        }

    @Test fun findsNestedStringsWithoutExtractingOrChangingArchive() = fixture { root ->
        val file = write(root, linkedMapOf(
            "locales/en.json" to """{"dialog":{"text":"Hello"},"lines":["One","Two"]}""",
            "../escape.json" to """{"x":"Never"}""",
            "account.json" to """{"x":"Never"}""",
            "broken.json" to """{"x":}""",
            "class.bin" to "Not a table"))
        val original = file.readBytes()
        val report = ArchiveLanguageScan.inspect(root, file.name) {}
        assertEquals(listOf(ArchiveLanguageScan.Found("locales/en.json", 3)), report.found)
        assertEquals(5, report.total)
        assertArrayEquals(original, file.readBytes())
        assertEquals(listOf(file.name), root.list()!!.toList())
    }

    @Test fun rejectsBadArchiveAndSkipsOversizedEntries() = fixture { root ->
        val file = write(root, mapOf("strings.properties" to ("a=" + "x".repeat(300000))))
        assertTrue(ArchiveLanguageScan.inspect(root, file.name) {}.found.isEmpty())
        file.writeBytes(byteArrayOf(80,75,3,4))
        assertTrue(runCatching { ArchiveLanguageScan.inspect(root, file.name) {} }.isFailure)
    }

    @Test fun cancellationPropagates() = fixture { root ->
        val file = write(root, mapOf("en.properties" to "a=Hello"))
        var checks = 0
        val result = runCatching {
            ArchiveLanguageScan.inspect(root, file.name) {
                if (++checks >= 3) throw CancellationException("stop")
            }
        }
        assertTrue(result.exceptionOrNull() is CancellationException)
    }
}
