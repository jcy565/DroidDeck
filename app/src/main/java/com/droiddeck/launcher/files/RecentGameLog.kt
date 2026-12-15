package com.droiddeck.launcher.files

import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.READ

internal object RecentGameLog {
    private const val MAX_BYTES = 24000

    fun read(file: File): String {
        val path = file.toPath()
        require(file.extension.equals("log", true) && Files.isRegularFile(path, NOFOLLOW_LINKS))
        val buffer = ByteBuffer.allocate(MAX_BYTES)
        Files.newByteChannel(path, READ, NOFOLLOW_LINKS).use { channel ->
            val start = (channel.size() - MAX_BYTES).coerceAtLeast(0)
            channel.position(start)
            while (buffer.hasRemaining() && channel.read(buffer) > 0) {
                // A concurrently rotating log may end before the requested window.
            }
            val bytes = buffer.array()
            var offset = 0
            if (start > 0) {
                while (offset < buffer.position() && bytes[offset].toInt() and 0xc0 == 0x80) offset++
            }
            return String(bytes, offset, buffer.position() - offset, Charsets.UTF_8)
        }
    }

    fun localExcerpt(text: String): String {
        val start = (text.length - 2200).coerceAtLeast(0)
        return text.substring(if (start > 0 && text[start].isLowSurrogate()) start + 1 else start)
    }
}
