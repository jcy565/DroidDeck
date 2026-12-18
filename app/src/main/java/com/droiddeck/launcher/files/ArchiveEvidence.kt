package com.droiddeck.launcher.files

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.READ

internal object ArchiveEvidence {
    private fun SeekableByteChannel.block(offset: Long, length: Int): ByteBuffer {
        require(offset >= 0 && length in 0..65557 && offset <= size() - length)
        val out = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN)
        position(offset)
        while (out.hasRemaining()) check(read(out) > 0)
        out.flip()
        return out
    }

    private fun ByteBuffer.u16(pos: Int) = getShort(pos).toInt() and 65535
    private fun ByteBuffer.u32(pos: Int) = getInt(pos).toLong() and 0xffffffffL

    private fun zip(channel: SeekableByteChannel, tail: ByteBuffer): String {
        val end = (tail.limit() - 22 downTo 0).firstOrNull {
            tail.getInt(it) == 0x06054b50 && it + 22 + tail.u16(it + 20) == tail.limit()
        } ?: error("ZIP 끝 레코드 없음")
        val count = tail.u16(end + 10)
        val bytes = tail.u32(end + 12)
        var pos = tail.u32(end + 16)
        require(tail.getInt(end + 4) == 0 && count == tail.u16(end + 8) && count != 65535)
        require(pos + bytes == channel.size() - tail.limit() + end)
        val stop = pos + bytes
        val samples = mutableListOf<String>()
        var locked = 0
        val inspected = minOf(count, 256)
        repeat(inspected) {
            require(pos + 46 <= stop)
            val row = channel.block(pos, 46)
            require(row.getInt(0) == 0x02014b50)
            val len = row.u16(28)
            val next = pos + 46 + len + row.u16(30) + row.u16(32)
            require(next <= stop && len > 0)
            if (row.u16(8) and 1 != 0) locked++
            else if (len <= 240 && samples.size < 6) {
                val name = String(channel.block(pos + 46, len).array(), Charsets.UTF_8)
                if (GameAgent.safe(name) && name.substringAfterLast('.').lowercase() in
                    setOf("properties","xml","csv","json","po","locres","assets","bundle"))
                    samples.add(name)
            }
            pos = next
        }
        if (count == inspected) require(pos == stop)
        return "ZIP/JAR · 전체 $count · 헤더 $inspected · 암호화 $locked · 언어/데이터 후보 " +
            samples.joinToString().ifEmpty { "없음" }
    }

    fun inspect(root: File, path: String): String {
        require(GameAgent.safe(path) && !Files.isSymbolicLink(root.toPath()))
        val file = File(root.canonicalFile, path)
        require(file.canonicalFile == file && Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS))
        return Files.newByteChannel(file.toPath(), READ, NOFOLLOW_LINKS).use { ch ->
            val size = ch.size()
            val head = String(ch.block(0, minOf(size,32L).toInt()).array(), Charsets.US_ASCII)
            val tailSize = minOf(size,65557L).toInt()
            val tail = ch.block(size - tailSize,tailSize)
            val note = when {
                head.startsWith("UnityFS\u0000") || head.startsWith("UnityRaw\u0000") ->
                    "Unity AssetBundle · " + head.substringBefore('\u0000')
                head.startsWith("-==--==--==--==-") -> "Unreal IoStore UTOC 헤더"
                head.startsWith("PK\u0003\u0004") || head.startsWith("PK\u0005\u0006") -> zip(ch,tail)
                file.extension.equals("pak",true) && (maxOf(0,tailSize-512)..tailSize-8).any {
                    tail.u32(it) == 0x5A6F12E1L && tail.getInt(it+4) in 1..12
                } -> "Unreal PAK 푸터 후보"
                else -> "확장자 ${file.extension} · 내부 형식 미확인"
            }
            val support=if (file.extension.lowercase() in setOf("bundle","pak","assets","unity3d") && size<=16777216)
                "메타데이터만 읽음 · 압축 언어 표에서 편집 가능 여부 검사" else "메타데이터만 읽음, 추출·수정 미지원"
            "$note · $size bytes · $support"
        }
    }
}
