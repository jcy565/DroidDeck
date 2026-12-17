package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CancellationException

class GodotPackScanTest {
    private data class Item(val name: String, val data: String, val flags: Int = 0, val corrupt: Boolean = false)
    private fun pack(items: List<Item>, flags: Int = 0): ByteArray {
        val b = ByteBuffer.allocate(1024 * 1024).order(ByteOrder.LITTLE_ENDIAN)
        b.put("GDPC".toByteArray()).putInt(2).putInt(4).putInt(3).putInt(0).putInt(flags)
        val baseAt = b.position()
        b.putLong(0).put(ByteArray(64)).putInt(items.size)
        var offset = 0L
        val payload = items.map { it.data.toByteArray() }
        items.forEachIndexed { i, item ->
            val name = item.name.toByteArray()
            val padded = (name.size + 3) / 4 * 4
            val bytes = payload[i]
            b.putInt(padded).put(name.copyOf(padded)).putLong(offset).putLong(bytes.size.toLong())
            b.put(if (item.corrupt) ByteArray(16) else MessageDigest.getInstance("MD5").digest(bytes))
            b.putInt(item.flags)
            offset += bytes.size
        }
        b.putLong(baseAt, b.position().toLong())
        payload.forEach { b.put(it) }
        return b.array().copyOf(b.position())
    }
    private fun fixture(fn: (File, File) -> Unit) {
        val root = Files.createTempDirectory("godot-pack").toFile()
        try { fn(root, File(root, "game.pck")) } finally { root.deleteRecursively() }
    }

    @Test fun scansPlainLanguageDataAndSkipsSensitiveOrEncryptedMembers() = fixture { root, file ->
        val original = pack(listOf(
            Item("res://locales/en.json", """{"menu":{"start":"Start","exit":"Exit"}}"""),
            Item("res://locales/locked.json", """{"a":"Hidden"}""", flags = 1),
            Item("res://../escape.json", """{"a":"Hidden"}"""),
            Item("res://account.json", """{"a":"Hidden"}"""),
            Item("res://locales/bad.json", """{"a":"Corrupt"}""", corrupt = true)))
        file.writeBytes(original)
        val result = GodotPackScan.inspect(root,file.name) {}
        assertEquals(5,result.total)
        assertEquals(1,result.encrypted)
        assertEquals(2,result.inspected)
        assertEquals(1,result.invalid)
        assertEquals(listOf(GodotPackScan.Found("locales/en.json",2)),result.found)
        assertArrayEquals(original,file.readBytes())
        assertEquals(1,root.list()!!.size)
    }

    @Test fun rejectsEncryptedDirectoryDuplicateAndBadOffset() = fixture { root, file ->
        val item = Item("res://en.json", """{"a":"Hello"}""")
        for (bad in listOf(pack(listOf(item),flags=1),pack(listOf(item,item)),
            pack(listOf(item)).also { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putLong(24,Long.MAX_VALUE) },
            pack(listOf(item)).copyOf(40))) {
            file.writeBytes(bad)
            assertTrue(runCatching { GodotPackScan.inspect(root,file.name) {} }.isFailure)
        }
    }

    @Test fun cancellationPropagates() = fixture { root,file ->
        file.writeBytes(pack(listOf(Item("res://en.json", """{"a":"Hello"}"""))))
        var calls=0
        assertTrue(runCatching { GodotPackScan.inspect(root,file.name) {
            if (++calls >= 5) throw CancellationException("stop")
        } }.exceptionOrNull() is CancellationException)
    }
}
