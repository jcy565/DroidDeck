package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

class EngineAssetScanTest {
    private fun fixture(fn: (File) -> Unit) {
        val root = Files.createTempDirectory("engine-scan").toFile()
        try { fn(root) } finally { root.deleteRecursively() }
    }

    private fun locres(version: Int): ByteArray {
        val b = ByteBuffer.allocate(1024).order(ByteOrder.LITTLE_ENDIAN)
        fun str(s: String) {
            val bytes = s.toByteArray(Charsets.US_ASCII)
            b.putInt(bytes.size + 1).put(bytes).put(0.toByte())
        }
        var offsetAt = 0
        if (version > 0) {
            b.put(byteArrayOf(14,20,116,117,103,74,3,-4,74,21,-112,-99,-61,55,127,27))
            b.put(version.toByte())
            offsetAt = b.position()
            b.putLong(0)
        }
        if (version >= 2) b.putInt(1)
        b.putInt(1)
        if (version >= 2) b.putInt(0)
        str("Game")
        b.putInt(1)
        if (version >= 2) b.putInt(0)
        str("Title")
        b.putInt(123)
        if (version == 0) str("Hello")
        else {
            b.putInt(0)
            b.putLong(offsetAt, b.position().toLong())
            b.putInt(1)
            str("Hello")
            if (version >= 2) b.putInt(1)
        }
        return b.array().copyOf(b.position())
    }

    private fun unity(): ByteArray {
        val info = ByteArrayOutputStream()
        DataOutputStream(info).use {
            it.write(ByteArray(16))
            it.writeInt(1)
            it.writeInt(8)
            it.writeInt(8)
            it.writeShort(0)
            it.writeInt(1)
            it.writeLong(0)
            it.writeLong(8)
            it.writeInt(0)
            it.writeBytes("strings.json")
            it.writeByte(0)
        }
        val meta = info.toByteArray()
        val b = ByteBuffer.allocate(1024)
        fun str(s: String) { b.put(s.toByteArray()).put(0.toByte()) }
        str("UnityFS")
        b.putInt(7)
        str("5.x.x")
        str("2021.3.40f1")
        val sizeAt = b.position()
        b.putLong(0)
        b.putInt(meta.size).putInt(meta.size).putInt(0x40)
        while (b.position() % 16 != 0) b.put(0.toByte())
        b.put(meta).put(ByteArray(8))
        b.putLong(sizeAt, b.position().toLong())
        return b.array().copyOf(b.position())
    }

    @Test fun countsLocresVersionsWithoutWriting() = fixture { root ->
        for (v in 0..3) {
            val original = locres(v)
            val file = File(root, "game.locres").apply { writeBytes(original) }
            val result = EngineAssetScan.inspect(root, file.name) {}
            assertTrue(result.contains("LocRes v$v"))
            assertTrue(result.contains("번역 참조 1"))
            assertArrayEquals(original, file.readBytes())
        }
    }

    @Test fun listsUnityDirectoryWithoutExtracting() = fixture { root ->
        val original = unity()
        val file = File(root, "data.bundle").apply { writeBytes(original) }
        val result = EngineAssetScan.inspect(root, file.name) {}
        assertTrue(result.contains("내부 항목 1"))
        assertTrue(result.contains("언어 이름 단서 1"))
        assertArrayEquals(original, file.readBytes())
        assertEquals(1, root.list()!!.size)
    }

    @Test fun rejectsTruncationAndInvalidIndex() = fixture { root ->
        val file = File(root, "game.locres")
        val source = locres(1)
        file.writeBytes(source.copyOf(source.size - 1))
        assertTrue(runCatching { EngineAssetScan.inspect(root, file.name) {} }.isFailure)
        val b = ByteBuffer.wrap(source).order(ByteOrder.LITTLE_ENDIAN)
        val offset = b.getLong(17).toInt()
        b.putInt(offset - 4, 99)
        file.writeBytes(source)
        assertTrue(runCatching { EngineAssetScan.inspect(root, file.name) {} }.isFailure)
    }
}
