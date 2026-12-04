package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class GamePatchTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun preservesLineEndingsAndOtherSections() {
        val original = "[Render]\r\nResolution=1920x1080\r\n[Other]\r\nResolution=800x600\r\n"
        val p = GameConfigPreview.preview(original, "Render", mapOf("Resolution" to "1280x720"))
        assertEquals(original.replace("1920x1080", "1280x720"), p.proposed)
        assertEquals(1, p.changes.size)
    }

    @Test fun rejectsAmbiguousOrMissingSettings() {
        for (input in listOf("x=1\nx=2", "y=1", "x=1 ; comment")) {
            assertThrows(IllegalArgumentException::class.java) {
                GameConfigPreview.preview(input, null, mapOf("x" to "3"))
            }
        }
    }

    @Test fun recognizesCommentedHeadersAndStopsAtAmbiguousOnes() {
        for (header in listOf("[Other] ; fallback", "[Other]#fallback", "[Other")) {
            val original = "[Render]\n$header\nResolution=1920x1080"
            assertThrows(IllegalArgumentException::class.java) { LocalGameAdvisor.optimize(original) }
        }
    }

    @Test fun preservesBomAndFormattingThroughPreviewApplyAndRestore() {
        val source = "\uFEFF[/Script/Engine.GameUserSettings] ; profile\r\n" +
            "ResolutionSizeX =  1920 \t\r\nResolutionSizeY=1080\r\n[Other]#fallback\nResolutionSizeX=800"
        val plan = LocalGameAdvisor.optimize(source)
        assertEquals(source.replace("1920", "1280").replace("1080", "720"), plan.proposed)
        val root = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText(source) }
        val backup = GamePatchStore.apply(root, file.name, plan.original.toByteArray(),
            plan.proposed.toByteArray(), temp.newFolder())
        assertArrayEquals(plan.proposed.toByteArray(), file.readBytes())
        GamePatchStore.restore(root, backup, file.name)
        assertArrayEquals(source.toByteArray(), file.readBytes())
    }

    @Test fun matchesBomPrefixedGlobalKey() {
        val original = "\uFEFFName = old\r\n"
        assertEquals(original.replace("old", "new"),
            GameConfigPreview.preview(original, null, mapOf("Name" to "new")).proposed)
    }

    @Test fun rejectsMultilineValues() {
        assertThrows(IllegalArgumentException::class.java) {
            GameConfigPreview.preview("x=1", null, mapOf("x" to "2\ny=3"))
        }
    }

    @Test fun configPreviewUsesTheSameValidatedValuesForRewriting() {
        val source = "[Render]\r\nResolution=1920x1080\r\nName=old\r\n[Other]\nResolution=800x600\n"
        val reviewed = linkedMapOf("Resolution" to "1280x720", "Name" to "한글 😀")
        val inconsistent = object : Map<String, String> by reviewed {
            override fun get(key: String): String? = "unsafe\nExtra=1"
        }
        val preview = GameConfigPreview.preview(source, "Render", inconsistent)
        assertEquals(source.replace("1920x1080", "1280x720").replace("Name=old", "Name=한글 😀"), preview.proposed)
        assertEquals(reviewed.values.toList(), preview.changes.map { it.after })
        val invalid = object : Map<String, String> by reviewed {
            override val entries get() = mapOf("Resolution" to "720\nExtra=1", "Name" to "x").entries
        }
        assertThrows(IllegalArgumentException::class.java) {
            GameConfigPreview.preview(source, "Render", invalid)
        }
    }

    @Test fun configAndZipRejectMalformedUnicodeBeforeEncoding() {
        val source = "[Render]\nName=old"
        val preview = GameConfigPreview.preview(source, "Render", mapOf("Name" to "한글 😀"))
        for (code in 0xD800..0xDFFF) {
            val bad = "bad" + code.toChar()
            assertThrows(IllegalArgumentException::class.java) {
                GameConfigPreview.preview(source, "Render", mapOf("Name" to bad))
            }
            assertThrows(IllegalArgumentException::class.java) {
                GameConfigPreview.preview(source + bad, "Render", mapOf("Name" to "new"))
            }
            assertThrows(IllegalArgumentException::class.java) {
                GamePatchAuthor.zip("$bad.ini", preview)
            }
            assertThrows(IllegalArgumentException::class.java) {
                GamePatchAuthor.zip("menu.ini", preview.copy(proposed = bad))
            }
            assertThrows(IllegalArgumentException::class.java) {
                GamePatchAuthor.zip("menu.ini", preview.copy(original = bad))
            }
        }
        val zip = GamePatchAuthor.zip("한글😀.ini", preview)
        assertEquals(preview.proposed, LocalGameAdvisor.replacement("한글😀.ini", "patch.zip", zip.inputStream()))
    }

    @Test fun backupAndRestoreRoundTrip() {
        val root = temp.newFolder()
        val backups = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=1") }
        val backup = GamePatchStore.apply(root, file.name, "x=1".toByteArray(), "x=2".toByteArray(), backups)
        assertEquals("x=2", file.readText())
        GamePatchStore.restore(root, backup)
        assertEquals("x=1", file.readText())
    }

    @Test fun busySessionBeforeReplacementPreservesBothApplyAndRestoreInputs() {
        val root = temp.newFolder()
        val backups = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=1") }
        fun blockFinalWrite(): () -> Unit {
            var checks = 0
            return { check(++checks == 1) { "session started" } }
        }
        assertThrows(IllegalStateException::class.java) {
            GamePatchStore.apply(root, file.name, file.readBytes(), "x=2".toByteArray(),
                backups, blockFinalWrite())
        }
        assertEquals("x=1", file.readText())
        assertTrue(backups.listFiles()!!.isEmpty())
        val backup = GamePatchStore.apply(root, file.name, file.readBytes(), "x=2".toByteArray(), backups)
        val record = backup.readBytes()
        assertThrows(IllegalStateException::class.java) {
            GamePatchStore.restore(root, backup, file.name, blockFinalWrite())
        }
        assertEquals("x=2", file.readText())
        assertArrayEquals(record, backup.readBytes())
        assertEquals(listOf(file), root.listFiles()!!.toList())
        GamePatchStore.restore(root, backup, file.name)
        assertEquals("x=1", file.readText())
    }

    @Test fun externalEditDuringFinalCheckpointIsNotOverwritten() {
        val root = temp.newFolder()
        val backups = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=1") }
        fun editAtCheckpoint(): () -> Unit {
            var checks = 0
            return { if (++checks == 2) file.writeText("x=9") }
        }
        assertThrows(IllegalArgumentException::class.java) {
            GamePatchStore.apply(root, file.name, file.readBytes(), "x=2".toByteArray(),
                backups, editAtCheckpoint())
        }
        assertEquals("x=9", file.readText())
        assertEquals(listOf(file), root.listFiles()!!.toList())
        file.writeText("x=1")
        val backup = GamePatchStore.apply(root, file.name, file.readBytes(), "x=2".toByteArray(), backups)
        val record = backup.readBytes()
        assertThrows(IllegalArgumentException::class.java) {
            GamePatchStore.restore(root, backup, file.name, editAtCheckpoint())
        }
        assertEquals("x=9", file.readText())
        assertArrayEquals(record, backup.readBytes())
        assertEquals(listOf(file), root.listFiles()!!.toList())
    }

    @Test fun changedStagingContentsAtFinalCheckpointAreNotCommitted() {
        val root = temp.newFolder()
        val backups = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=1") }
        fun corruptStageAtCheckpoint(): () -> Unit {
            var checks = 0
            return {
                if (++checks == 2) {
                    root.listFiles()!!.single { it.name.startsWith(".ddpatch-") }.writeText("x=9")
                }
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            GamePatchStore.apply(root, file.name, file.readBytes(), "x=2".toByteArray(),
                backups, corruptStageAtCheckpoint())
        }
        assertEquals("x=1", file.readText())
        assertEquals(listOf(file), root.listFiles()!!.toList())
        val backup = GamePatchStore.apply(root, file.name, file.readBytes(), "x=2".toByteArray(), backups)
        val originalBackup = backup.readBytes()
        assertThrows(IllegalArgumentException::class.java) {
            GamePatchStore.restore(root, backup, file.name, corruptStageAtCheckpoint())
        }
        assertEquals("x=2", file.readText())
        assertArrayEquals(originalBackup, backup.readBytes())
        assertEquals(listOf(file), root.listFiles()!!.toList())
    }

    @Test fun oversizedBackupDirectoryReportsIncompleteHistoryWithoutDeleting() {
        val root = temp.newFolder()
        val backups = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=1") }
        val backup = GamePatchStore.apply(root, file.name, file.readBytes(), "x=2".toByteArray(), backups)
        repeat(GamePatchStore.HISTORY_ENTRY_LIMIT) { backups.resolve("unrelated-$it").createNewFile() }
        val result = GamePatchStore.history(root, file.name, backups)
        assertNull(result.restorable)
        assertTrue(result.status.contains("모든 백업을 확인하지 못했습니다"))
        assertTrue(backup.isFile)
        assertEquals(GamePatchStore.HISTORY_ENTRY_LIMIT + 1, backups.list()!!.size)
        assertEquals("x=2", file.readText())
    }

    @Test fun backupReadBudgetReportsIncompleteHistoryAndPreservesOlderBackup() {
        val root = temp.newFolder()
        val backups = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=1") }
        val backup = GamePatchStore.apply(root, file.name, file.readBytes(), "x=2".toByteArray(), backups)
        assertTrue(backup.setLastModified(100000L))
        repeat(GamePatchStore.HISTORY_READ_LIMIT) {
            val invalid = backups.resolve("ddpatch-invalid-$it.bak").apply { writeText("invalid") }
            assertTrue(invalid.setLastModified(200000L))
        }
        val result = GamePatchStore.history(root, file.name, backups)
        assertNull(result.restorable)
        assertTrue(result.status.contains("모든 백업을 확인하지 못했습니다"))
        assertTrue(backup.isFile)
        assertEquals(GamePatchStore.HISTORY_READ_LIMIT + 1, backups.list()!!.size)
        assertEquals("x=2", file.readText())
    }

    @Test fun backupEnumerationCanStopWhenSessionStarts() {
        val root = temp.newFolder()
        val backups = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=1") }
        val backup = GamePatchStore.apply(root, file.name, file.readBytes(), "x=2".toByteArray(), backups)
        var checkpoints = 0
        assertThrows(IllegalStateException::class.java) {
            GamePatchStore.history(root, file.name, backups) { check(++checkpoints < 2) }
        }
        assertEquals(2, checkpoints)
        assertEquals(backup, GamePatchStore.history(root, file.name, backups).restorable)
    }

    @Test fun cancellationDuringBackupReadIsNotSwallowedAndKeepsBackup() {
        val root = temp.newFolder()
        val backups = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=" + "1".repeat(30000)) }
        val backup = GamePatchStore.apply(root, file.name, file.readBytes(), "x=2".toByteArray(), backups)
        val record = backup.readBytes()
        var checks = 0
        val error = java.util.concurrent.CancellationException("stop")
        val failure = runCatching {
            GamePatchStore.history(root, file.name, backups) {
                if (++checks == 12) throw error
            }
        }.exceptionOrNull()
        assertSame(error, failure)
        assertArrayEquals(record, backup.readBytes())
        assertEquals("x=2", file.readText())
        assertEquals(backup, GamePatchStore.history(root, file.name, backups).restorable)
    }

    @Test fun cancelledReadAtEofDoesNotReturnPartialSnapshot() {
        var allowed = true
        val input = object : java.io.ByteArrayInputStream("x=1".toByteArray()) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val n = super.read(b, off, len)
                if (n == -1) allowed = false
                return n
            }
        }
        assertTrue(runCatching { GamePatchStore.readLimited(input) {
            if (!allowed) throw java.util.concurrent.CancellationException()
        } }.exceptionOrNull() is java.util.concurrent.CancellationException)
    }

    @Test fun refusesStalePreviewAndRestore() {
        val root = temp.newFolder()
        val backups = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=1") }
        assertThrows(IllegalArgumentException::class.java) {
            GamePatchStore.apply(root, file.name, "x=0".toByteArray(), "x=2".toByteArray(), backups)
        }
        val backup = GamePatchStore.apply(root, file.name, "x=1".toByteArray(), "x=2".toByteArray(), backups)
        file.writeText("x=3")
        assertThrows(IllegalArgumentException::class.java) { GamePatchStore.restore(root, backup) }
        assertEquals("x=3", file.readText())
    }

    @Test fun rejectsTraversal() {
        val root = temp.newFolder()
        val backups = temp.newFolder()
        assertThrows(IllegalArgumentException::class.java) {
            GamePatchStore.apply(root, "../game.ini", byteArrayOf(), byteArrayOf(), backups)
        }
    }
    @Test fun discoversPersistedBackupAndRejectsTruncatedRecord() {
        val root = temp.newFolder()
        val backups = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=1") }
        val backup = GamePatchStore.apply(root, file.name, "x=1".toByteArray(), "x=2".toByteArray(), backups)
        assertEquals(backup, GamePatchStore.findMatchingBackup(root, file.name, backups))
        java.io.RandomAccessFile(backup, "rw").use { it.setLength(it.length() - 1) }
        assertNull(GamePatchStore.findMatchingBackup(root, file.name, backups))
        assertEquals("x=2", file.readText())
    }

    @Test fun ignoresBackupAfterExternalChange() {
        val root = temp.newFolder()
        val backups = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=1") }
        GamePatchStore.apply(root, file.name, "x=1".toByteArray(), "x=2".toByteArray(), backups)
        file.writeText("x=3")
        assertNull(GamePatchStore.findMatchingBackup(root, file.name, backups))
    }

    @Test fun rejectsSameLengthBackupCorruption() {
        val root = temp.newFolder()
        val backups = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=1") }
        val backup = GamePatchStore.apply(root, file.name, file.readBytes(), "x=2".toByteArray(), backups)
        java.io.RandomAccessFile(backup, "rw").use { record ->
            val last = record.length() - 1
            record.seek(last)
            val changed = record.readUnsignedByte() xor 1
            record.seek(last)
            record.write(changed)
        }
        assertNull(GamePatchStore.findMatchingBackup(root, file.name, backups))
        assertThrows(IllegalArgumentException::class.java) { GamePatchStore.restore(root, backup) }
        assertEquals("x=2", file.readText())
    }

    @Test fun checksummedBackupRejectsMetadataDamageAndPreservesOtherTargets() {
        val root = temp.newFolder()
        val backups = temp.newFolder()
        val a = root.resolve("a.ini").apply { writeText("x=1") }
        val b = root.resolve("b.ini").apply { writeText("x=2") }
        val backup = GamePatchStore.apply(root, a.name, a.readBytes(), "x=2".toByteArray(), backups)
        val bytes = backup.readBytes()
        assertEquals("DDPATCH3", java.io.DataInputStream(bytes.inputStream()).use { it.readUTF() })
        for (index in bytes.indices) {
            val damaged = bytes.clone().also { it[index] = (it[index].toInt() xor 1).toByte() }
            backup.writeBytes(damaged)
            assertTrue("damage at $index", runCatching { GamePatchStore.restore(root, backup) }.isFailure)
            assertEquals("x=2", a.readText())
            assertEquals("x=2", b.readText())
        }
        backup.writeBytes(bytes)
        GamePatchStore.restore(root, backup, a.name)
        assertEquals("x=1", a.readText())
        assertEquals("x=2", b.readText())
    }

    @Test fun restoresAnExistingVersionTwoBackup() {
        val root = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=2") }
        val backup = temp.newFile()
        val original = "x=1".toByteArray()
        fun hash(bytes: ByteArray) = java.security.MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
        java.io.DataOutputStream(backup.outputStream()).use {
            it.writeUTF("DDPATCH2")
            it.writeUTF(hash(original))
            it.writeUTF(root.canonicalPath)
            it.writeUTF(file.name)
            it.writeUTF(hash(file.readBytes()))
            it.writeInt(original.size)
            it.write(original)
        }
        GamePatchStore.restore(root, backup, file.name)
        assertArrayEquals(original, file.readBytes())
    }

    @Test fun invalidBackupDestinationLeavesSourceAndExistingDataUntouched() {
        val root = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=1") }
        val invalid = temp.newFile().apply { writeText("preserve") }
        val original = file.readBytes()
        val proposed = "x=2".toByteArray()
        assertTrue(runCatching {
            GamePatchStore.apply(root, file.name, original, proposed, invalid)
        }.isFailure)
        assertEquals("preserve", invalid.readText())
        assertArrayEquals(original, file.readBytes())
        val storage = temp.newFolder()
        val alias = temp.root.resolve("backup-alias")
        java.nio.file.Files.createSymbolicLink(alias.toPath(), storage.toPath())
        assertTrue(runCatching {
            GamePatchStore.apply(root, file.name, original, proposed, alias)
        }.isFailure)
        assertTrue(storage.listFiles()!!.isEmpty())
        assertTrue(java.nio.file.Files.isSymbolicLink(alias.toPath()))
        assertArrayEquals(original, file.readBytes())
        assertEquals(listOf(file), root.listFiles()!!.toList())
    }

    @Test fun backupStorageMustBeSeparateFromGameDirectory() {
        val root = temp.newFolder("game")
        val file = root.resolve("game.ini").apply { writeText("x=1") }
        val original = file.readBytes()
        val proposed = "x=2".toByteArray()
        val nested = root.resolve("new-backups")
        val alias = temp.root.resolve("game-alias")
        java.nio.file.Files.createSymbolicLink(alias.toPath(), root.toPath())
        for (invalid in listOf(root, temp.root, nested, alias.resolve("new-backups"))) {
            val before = root.listFiles()!!.toSet()
            assertThrows(IllegalArgumentException::class.java) {
                GamePatchStore.apply(root, file.name, original, proposed, invalid)
            }
            assertArrayEquals(original, file.readBytes())
            assertEquals(before, root.listFiles()!!.toSet())
            assertFalse(nested.exists())
        }
        val sibling = temp.root.resolve("game-backups")
        val backup = GamePatchStore.apply(root, file.name, original, proposed, sibling)
        assertEquals(sibling, backup.parentFile)
        GamePatchStore.restore(root, backup, file.name)
        assertArrayEquals(original, file.readBytes())
    }

    @Test fun refusesAnInputStreamThatNeverMakesProgress() {
        val stalled = object : java.io.InputStream() {
            override fun read(): Int = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int = 0
        }
        assertThrows(IllegalArgumentException::class.java) { GamePatchStore.readLimited(stalled) }
    }

    @Test fun preservesPosixModeOnApplyAndRestore() {
        val root = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=1") }
        val mode = java.nio.file.attribute.PosixFilePermissions.fromString("rw-r-----")
        java.nio.file.Files.setPosixFilePermissions(file.toPath(), mode)
        val backup = GamePatchStore.apply(root, file.name, file.readBytes(), "x=2".toByteArray(), temp.newFolder())
        assertEquals(mode, java.nio.file.Files.getPosixFilePermissions(file.toPath()))
        GamePatchStore.restore(root, backup)
        assertEquals(mode, java.nio.file.Files.getPosixFilePermissions(file.toPath()))
    }

    @Test fun recognizesGraphicsFailureAndDoesNotGuessFromBlackScreen() {
        assertTrue(LocalGameAdvisor.diagnose("VK_ERROR_DEVICE_LOST").contains("장치 연결 손실"))
        assertTrue(LocalGameAdvisor.diagnose("black screen").contains("확정하기 어렵"))
    }

    @Test fun proposesOnlyOneLowerResolutionWithTheSameAspectRatio() {
        assertEquals("1280x720", LocalGameAdvisor.optimize("[Render]\nResolution=1920x1080").changes.single().after)
        assertThrows(IllegalArgumentException::class.java) { LocalGameAdvisor.optimize("[Render]\nResolution=800x600") }
    }

    @Test fun refusesOversizeAndBinaryInputs() {
        assertThrows(IllegalArgumentException::class.java) { GamePatchStore.readLimited(ByteArray(1048577).inputStream()) }
        assertThrows(IllegalArgumentException::class.java) { LocalGameAdvisor.decode(byteArrayOf(0, 65)) }
    }

    @Test fun folderAnalysisEnforcesItsHardEntryLimit() {
        val root = temp.newFolder()
        root.resolve("keep.txt").writeText("keep")
        for (limit in listOf(-1, 0, 10001, Int.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { FolderUsage.inspect(root, limit) }
        }
        assertTrue(FolderUsage.inspect(root, 1).partial)
        val report = FolderUsage.inspect(root, 2)
        assertFalse(report.partial)
        assertEquals(1, report.files)
        assertEquals(4L, report.bytes)
        assertEquals("keep", root.resolve("keep.txt").readText())
    }

    @Test fun folderAnalysisChecksCancellationBeforeReturningEvenForAnEmptyFolder() {
        val root = temp.newFolder()
        var count = 0
        assertFalse(FolderUsage.inspect(root) { count++ }.partial)
        // Entry, directory visit, directory exit and final publication.
        assertEquals(4, count)
        var seen = 0
        val cancelled = java.util.concurrent.CancellationException("stop")
        val error = runCatching {
            FolderUsage.inspect(root) {
                if (++seen == count) throw cancelled
            }
        }.exceptionOrNull()
        assertSame(cancelled, error)
        assertTrue(root.isDirectory)
    }

    @Test fun folderAnalysisSkipsLinksAndFlagsCandidatesWithoutDeleting() {
        val root = temp.newFolder()
        root.resolve("cache").mkdir()
        root.resolve("cache/game.txt").writeText("abc")
        root.resolve("game.txt").writeText("xyz")
        java.nio.file.Files.createSymbolicLink(root.resolve("loop").toPath(), root.toPath())
        val report = FolderUsage.inspect(root)
        assertEquals(2, report.files)
        assertEquals(6L, report.bytes)
        assertEquals(3L, report.temporaryBytes)
        assertEquals(1, report.candidates.size)
        assertTrue(FolderUsage.inspect(root, 1).partial)
    }

    @Test fun readsAnExistingLegacyBackup() {
        val root = temp.newFolder()
        val file = root.resolve("game.ini").apply { writeText("x=2") }
        val backup = temp.newFile()
        java.io.DataOutputStream(backup.outputStream()).use {
            it.writeUTF(root.canonicalPath)
            it.writeUTF(file.name)
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            it.writeUTF(digest.joinToString("") { byte -> "%02x".format(byte) })
            it.writeInt(3)
            it.write("x=1".toByteArray())
        }
        GamePatchStore.restore(root, backup)
        assertEquals("x=1", file.readText())
    }

    @Test fun importsOneBoundedTranslationAndRejectsOtherArchiveLayouts() {
        fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
            val buffer = java.io.ByteArrayOutputStream()
            java.util.zip.ZipOutputStream(buffer).use { out ->
                for ((name, bytes) in entries) {
                    out.putNextEntry(java.util.zip.ZipEntry(name))
                    out.write(bytes)
                    out.closeEntry()
                }
            }
            return buffer.toByteArray()
        }
        val entry = "ko.txt" to "번역".toByteArray()
        assertEquals("번역", LocalGameAdvisor.replacement("ko.txt", "pack.zip", zip(entry).inputStream()))
        for (bad in listOf(zip("../ko.txt" to entry.second), zip(entry, "a.exe" to byteArrayOf()),
                zip("ko.txt" to ByteArray(1048577)), zip("ko.txt" to byteArrayOf(0, 10)))) {
            assertThrows(IllegalArgumentException::class.java) {
                LocalGameAdvisor.replacement("ko.txt", "pack.zip", bad.inputStream())
            }
        }
    }

    @Test fun balancedAndBatteryPlansTouchOnlyTheirRequestedGroup() {
        val ini = "[/Script/Engine.GameUserSettings]\nResolutionSizeX=1920\nResolutionSizeY=1080\nFrameRateLimit=0.0"
        val balanced = LocalGameAdvisor.optimize(ini, "900p 균형")
        assertEquals(listOf("1600", "900"), balanced.changes.map { it.after })
        val capped = LocalGameAdvisor.optimize(ini, "배터리 30 FPS")
        assertEquals(listOf("FrameRateLimit"), capped.changes.map { it.key })
        assertThrows(IllegalArgumentException::class.java) { LocalGameAdvisor.optimize(ini.replace("=0.0", "=24"), "배터리") }
    }

    @Test fun resolutionRequestsKeepTheirExplicitTarget() {
        val config = "[Render]\nResolution=1920x1080"
        for (command in listOf("1280×720으로", "해상도 720P.")) {
            assertEquals("1280x720", LocalGameAdvisor.optimize(config, command).changes.single().after)
        }
        assertEquals("1600x900", LocalGameAdvisor.optimize(config, "1600 x 900 균형").changes.single().after)
        val unreal = "[/Script/Engine.GameUserSettings]\nResolutionSizeX=1920\nResolutionSizeY=1080\nFrameRateLimit=0"
        assertEquals("FrameRateLimit", LocalGameAdvisor.optimize(unreal, "FPS 30").changes.single().key)
        for (command in listOf("해상도 1080p", "1920x720", "해상도 1900", "30p", "900fps", "720p 900p", "720p 배터리", "균형 60 FPS", "FPS 900", "해상도 30", "-720p", "−30 FPS")) {
            assertThrows(IllegalArgumentException::class.java) { LocalGameAdvisor.optimize(unreal, command) }
        }
    }

    @Test fun refusesDurationRangesAndExcludedTargetsBeforePreview() {
        val unreal = "[/Script/Engine.GameUserSettings]\nResolutionSizeX=1920\nResolutionSizeY=1080\nFrameRateLimit=0"
        for (command in listOf("30초 후 종료", "30 초", "30 seconds", "720 ms", "900분", "30 FPS 이상",
            "720p 이하", "720p~900p", "720p 말고", "720p로 변경하지 마")) {
            assertThrows(IllegalArgumentException::class.java) { LocalGameAdvisor.optimize(unreal, command) }
        }
        assertEquals("30.000000", LocalGameAdvisor.optimize(unreal, "30 FPS").changes.single().after)
        assertEquals("720", LocalGameAdvisor.optimize(unreal, "720p").changes.single { it.key == "ResolutionSizeY" }.after)
    }

    @Test fun distinguishesAndroidMemoryLimiterFromGeneralLowMemory() {
        val report = LocalGameAdvisor.diagnose("reason OTHER description MemoryLimiter:AnonSwap")
        assertTrue(report.contains("앱 메모리 제한"))
        assertTrue(report.contains("종료 원인을 확정하지 않습니다"))
        assertFalse(report.contains("메모리 부족 종료 기록"))
        assertTrue(LocalGameAdvisor.diagnose("reason LOW_MEMORY").contains("메모리 부족 종료 기록"))
        assertFalse(LocalGameAdvisor.diagnose("reason LOW_MEMORY").contains("앱 메모리 제한"))
        val combined = LocalGameAdvisor.diagnose("reason LOW_MEMORY\nMemoryLimiter:AnonSwap")
        assertTrue(combined.contains("앱 메모리 제한"))
        assertTrue(combined.contains("메모리 부족 종료 기록"))
    }

    @Test fun readsDeviceReportExitReasonFromItsOwnColumn() {
        val prefix = "2026-12-04 17:19:08     com.droiddeck.launcher.ai:game  "
        val row = prefix + "LOW_MEMORY  status=0"
        val result = LocalGameAdvisor.diagnose("Recent process exits\n$row\nreason LOW_MEMORY")
        assertEquals(1, result.lines().count { "메모리 부족 종료 기록" in it })
        assertTrue(LocalGameAdvisor.diagnose(row).contains("메모리 부족 종료 기록"))
        for (unrelated in listOf(prefix + "OTHER  status=0  previous LOW_MEMORY  status=0",
                "reason LOW_MEMORY_WARNING", "LOW_MEMORY threshold")) {
            assertFalse(LocalGameAdvisor.diagnose(unrelated).contains("메모리 부족 종료 기록"))
        }
    }

    @Test fun readsExportedDeviceTxtForLocalDiagnosis() {
        val dir = java.nio.file.Files.createTempDirectory("device-report").toFile()
        try {
            val file = java.io.File(dir, "device.txt")
            val report = "DroidDeck session report\n2026-12-04 17:19:08     com.droiddeck.launcher.ai  LOW_MEMORY  status=0"
            file.writeText(report)
            val diagnosis = LocalGameAdvisor.diagnose(LocalGameAdvisor.decode(GamePatchStore.readDiagnosticFile(file)))
            assertTrue(diagnosis.contains("메모리 부족 종료 기록"))
            assertEquals(report, file.readText())
            val other = java.io.File(dir, "notes.txt").apply { writeText(report) }
            assertThrows(IllegalArgumentException::class.java) { GamePatchStore.readDiagnosticFile(other) }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun distinguishesAudioFailuresWithoutInferringMemoryFailure() {
        val report = LocalGameAdvisor.diagnose("AAUDIO_ERROR_DISCONNECTED\nAUDIOFOCUS_REQUEST_FAILED\nthe AAudio fallback failed too")
        assertTrue(report.contains("오디오 연결이 끊겼다는"))
        assertTrue(report.contains("오디오 포커스 요청이 실패"))
        assertTrue(report.contains("대체 출력 모두 실패"))
        assertTrue(report.contains("원인은 이 기록만으로 확정할 수 없습니다"))
        assertFalse(report.contains("메모리 부족 종료 기록"))
        assertTrue(LocalGameAdvisor.diagnose("black screen").contains("확정하기 어렵"))
    }
}
