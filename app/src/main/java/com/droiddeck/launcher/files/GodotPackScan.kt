package com.droiddeck.launcher.files

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SeekableByteChannel
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.READ
import java.security.MessageDigest
import java.util.Locale

/** Standalone, unencrypted Godot PCK v2. Reads only bounded language data, never writes assets. */
internal object GodotPackScan {
    private const val MAX_DIRECTORY = 4L * 1024 * 1024
    private const val MAX_ENTRY = 262144L
    private const val MAX_TOTAL = 1048576L
    private val formats = setOf("json", "csv", "tsv", "xml", "properties")
    private val hint = Regex("lang|locali|strings|dialog|text|i18n", RegexOption.IGNORE_CASE)
    data class Found(val path: String, val rows: Int)
    data class Report(val total: Int, val encrypted: Int, val inspected: Int, val invalid: Int, val found: List<Found>) {
        fun describe(): String = "Godot PCK v2 · 파일 $total · 암호화 $encrypted (미접근) · 언어 표 조사 $inspected · 미지원/손상 $invalid · " +
            found.joinToString("; ") { it.path + " (" + it.rows + "개)" }.ifEmpty { "지원 언어 표 없음" } +
            " · 제한된 읽기 전용 분석, 적용 미지원"
    }
    private data class Member(val path: String, val offset: Long, val size: Long, val md5: ByteArray, val encrypted: Boolean)
    private class Reader(val ch: SeekableByteChannel, val checkpoint: () -> Unit) {
        fun take(n: Int): ByteBuffer {
            require(n in 0..262144 && ch.position() <= ch.size() - n)
            val b = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
            while (b.hasRemaining()) { checkpoint(); require(ch.read(b) > 0) }
            b.flip()
            return b
        }
        fun int() = take(4).int
        fun long() = take(8).long
        fun bytes(n: Int) = take(n).array()
        fun directoryBound() = require(ch.position() <= MAX_DIRECTORY) { "PCK directory limit" }
    }

    private fun decode(data: ByteArray): String = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(data)).toString()

    fun inspect(root: File, relative: String, checkpoint: () -> Unit): Report {
        require(GameAgent.safe(relative) && !Files.isSymbolicLink(root.toPath()))
        val file = File(root.canonicalFile, relative)
        require(file.canonicalFile == file && Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS))
        require(file.extension.equals("pck", true))
        return Files.newByteChannel(file.toPath(), READ, NOFOLLOW_LINKS).use { ch ->
            val r = Reader(ch, checkpoint)
            require(r.bytes(4).contentEquals("GDPC".toByteArray(Charsets.US_ASCII)))
            require(r.int() == 2) { "Only standalone PCK v2 is supported" }
            require(r.int() == 4) { "Only Godot 4 packs are supported" }
            require(r.int() in 0..1000 && r.int() in 0..1000)
            val flags = r.int()
            require(flags and 1 == 0) { "Encrypted directory is unsupported" }
            require(flags and 2.inv() == 0) { "Unsupported pack flags" }
            val base = r.long()
            require(base in 0..ch.size())
            r.bytes(64)
            val count = r.int()
            require(count in 0..8192)
            val names = hashSetOf<String>()
            val members = ArrayList<Member>(count)
            repeat(count) {
                checkpoint()
                r.directoryBound()
                val n = r.int()
                require(n in 1..1024)
                val raw = r.bytes(n)
                val end = raw.indexOf(0.toByte()).let { if (it < 0) raw.size else it }
                require(raw.copyOfRange(end, raw.size).all { it == 0.toByte() })
                val name = decode(raw.copyOfRange(0, end)).removePrefix("res://")
                require(names.add(name)) { "Duplicate pack path" }
                val relativeOffset = r.long()
                val size = r.long()
                require(relativeOffset >= 0 && relativeOffset <= ch.size() - base)
                val offset = base + relativeOffset
                require(size >= 0 && size <= ch.size() - offset)
                val hash = r.bytes(16)
                val entryFlags = r.int()
                require(entryFlags and 1.inv() == 0) { "Unsupported entry flags" }
                members += Member(name, offset, size, hash, entryFlags and 1 != 0)
                r.directoryBound()
            }
            val directoryEnd = ch.position()
            require(members.all { it.offset >= directoryEnd })
            val candidates = members.filter {
                !it.encrypted && GameAgent.safe(it.path) &&
                    it.path.substringAfterLast('.').lowercase(Locale.ROOT) in formats
            }.sortedWith(compareByDescending<Member> { hint.containsMatchIn(it.path) }.thenBy { it.path })
            val found = mutableListOf<Found>()
            var consumed = 0L
            var inspected = 0
            var invalid = 0
            for (member in candidates) {
                checkpoint()
                if (inspected >= 12 || found.size >= 6) break
                if (member.size !in 1..MAX_ENTRY || member.size > MAX_TOTAL - consumed) continue
                inspected++
                consumed += member.size
                ch.position(member.offset)
                val data = r.bytes(member.size.toInt())
                if (!MessageDigest.getInstance("MD5").digest(data).contentEquals(member.md5)) {
                    invalid++
                    continue
                }
                val rows = try {
                    LanguageTable.parse(member.path, decode(data)).size
                } catch (_: IllegalArgumentException) { 0 }
                catch (_: IllegalStateException) { 0 }
                catch (_: java.nio.charset.CharacterCodingException) { 0 }
                if (rows > 0) found += Found(member.path, rows) else invalid++
            }
            Report(count, members.count { it.encrypted }, inspected, invalid, found)
        }
    }
}
