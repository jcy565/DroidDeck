package com.droiddeck.launcher.files

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.READ
import java.nio.channels.SeekableByteChannel

/** Read-only engine metadata. No asset extraction, decryption or rewriting. */
internal object EngineAssetScan {
    private val locMagic = byteArrayOf(14,20,116,117,103,74,3,-4,74,21,-112,-99,-61,55,127,27)
    private fun read(ch: SeekableByteChannel, offset: Long, count: Int): ByteBuffer {
        require(count in 0..2097152 && offset >= 0 && offset <= ch.size() - count)
        val buf = ByteBuffer.allocate(count)
        ch.position(offset)
        while (buf.hasRemaining()) require(ch.read(buf) > 0)
        buf.flip()
        return buf
    }
    private fun cstring(b: ByteBuffer, max: Int = 240): String {
        val out = StringBuilder()
        while (true) {
            val x = b.get().toInt() and 255
            if (x == 0) return out.toString()
            require(x in 32..126 && out.length < max)
            out.append(x.toChar())
        }
    }

    private fun unity(ch: SeekableByteChannel, checkpoint: () -> Unit): String {
        val header = read(ch, 0, minOf(ch.size(), 1024L).toInt())
        require(cstring(header) == "UnityFS")
        val version = header.int
        require(version in 6..8)
        cstring(header, 80) // player version
        val engine = cstring(header, 80)
        val size = header.long
        val packed = header.int
        val unpacked = header.int
        val flags = header.int
        require(size == ch.size() && packed > 0 && unpacked > 0)
        val base = "UnityFS v$version · 엔진 $engine · 블록 정보 $packed/$unpacked bytes"
        // Conservative subset: reject ambiguous padding/encryption and noncombined metadata.
        if (flags and 0xffffff00.toInt() != 0 || flags and 0x40 == 0)
            return "$base · 미지원 플래그 · 내부 목록 미확인"
        if (flags and 63 != 0)
            return "$base · 압축된 블록 정보 미지원 · 내부 목록 미확인"
        require(packed == unpacked && packed <= 2097152)
        // v6 alignment differs by engine release; avoid guessing.
        if (version == 6) return "$base · v6 정렬 방식 미검증 · 내부 목록 미확인"
        val start = ((header.position() + 15) / 16 * 16).toLong()
        val atEnd = flags and 0x80 != 0
        val offset = if (atEnd) size - packed else start
        require(offset >= start)
        val dataStart = if (atEnd) start else start + packed
        val dataEnd = if (atEnd) offset else size
        require(dataStart <= dataEnd)
        val info = read(ch, offset, packed)
        info.position(16)
        val blocks = info.int
        require(blocks in 0..8192)
        var virtual = 0L
        var physical = 0L
        repeat(blocks) {
            checkpoint()
            val raw = info.int.toLong() and 0xffffffffL
            val compressed = info.int.toLong() and 0xffffffffL
            info.short
            virtual += raw
            physical += compressed
            require(physical <= dataEnd - dataStart)
        }
        val nodes = info.int
        require(nodes in 0..8192)
        var languageHints = 0
        var serializedHints = 0
        val hint = Regex("lang|locale|locali|strings|dialog|text", RegexOption.IGNORE_CASE)
        repeat(nodes) {
            checkpoint()
            val off = info.long
            val len = info.long
            info.int
            require(off >= 0 && len >= 0 && off <= virtual - len)
            val name = cstring(info)
            if (GameAgent.safe(name)) {
                if (hint.containsMatchIn(name)) languageHints++
                if (name.startsWith("CAB-") || name.endsWith(".assets", true)) serializedHints++
            }
        }
        require(!info.hasRemaining())
        return "$base · 블록 $blocks · 내부 항목 $nodes · 언어 이름 단서 $languageHints · 직렬화 자산 단서 $serializedHints · 실제 대사 추출 미지원"
    }

    private fun fstring(b: ByteBuffer) {
        val n = b.int
        if (n == 0) return
        require(n in -32768..32768)
        val count = if (n < 0) -n * 2 else n
        require(count <= b.remaining())
        val data = ByteArray(count).also { b.get(it) }
        val terminator = if (n < 0) 2 else 1
        require(data.takeLast(terminator).all { it == 0.toByte() })
        // ANSI may use a game-specific code page; only count it, never expose text.
        if (n < 0) Charsets.UTF_16LE.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data, 0, count - 2))
    }

    private fun unreal(ch: SeekableByteChannel, checkpoint: () -> Unit): String {
        require(ch.size() in 4L..2097152L)
        val b = read(ch, 0, ch.size().toInt()).order(ByteOrder.LITTLE_ENDIAN)
        val modern = b.remaining() >= 17 && ByteArray(16).also { b.get(it) }.contentEquals(locMagic)
        if (!modern) b.position(0)
        val version = if (modern) b.get().toInt() and 255 else 0
        require(if (modern) version in 1..3 else version == 0)
        val tableOffset = if (modern) b.long else -1L
        val declared = if (version >= 2) b.int.also { require(it in 0..16384) } else -1
        val namespaces = b.int
        require(namespaces in 0..2048)
        if (modern) require(tableOffset in b.position().toLong()..(b.limit() - 4).toLong())
        val originalLimit = b.limit()
        if (modern) b.limit(tableOffset.toInt())
        var entries = 0
        val indices = mutableListOf<Int>()
        repeat(namespaces) {
            checkpoint()
            if (version >= 2) b.int
            fstring(b)
            val count = b.int
            require(count >= 0 && count <= 16384 - entries)
            entries += count
            repeat(count) {
                checkpoint()
                if (version >= 2) b.int
                fstring(b)
                b.int // source hash, retained in source
                if (modern) indices += b.int else fstring(b)
            }
        }
        require(!b.hasRemaining() && (declared < 0 || declared == entries))
        var strings = entries
        if (modern) {
            b.limit(originalLimit)
            strings = b.int
            require(strings in 0..16384 && indices.all { it in 0 until strings })
            repeat(strings) {
                checkpoint()
                fstring(b)
                if (version >= 2) require(b.int >= -1)
            }
            require(!b.hasRemaining())
        }
        return "Unreal LocRes v$version · 네임스페이스 $namespaces · 번역 참조 $entries · 문자열 레코드 $strings · 구조 검증만, 실제 번역/수정 미지원"
    }

    fun inspect(root: File, path: String, checkpoint: () -> Unit): String {
        require(GameAgent.safe(path) && !Files.isSymbolicLink(root.toPath()))
        val file = File(root.canonicalFile, path)
        require(file.canonicalFile == file && Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS))
        return Files.newByteChannel(file.toPath(), READ, NOFOLLOW_LINKS).use { ch ->
            checkpoint()
            if (file.extension.equals("locres", true)) unreal(ch, checkpoint)
            else unity(ch, checkpoint)
        }
    }
}
