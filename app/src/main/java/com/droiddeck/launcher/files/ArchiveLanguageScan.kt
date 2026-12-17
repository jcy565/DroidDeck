package com.droiddeck.launcher.files

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.util.zip.ZipFile
import java.util.zip.ZipEntry
import java.util.zip.CRC32

/** Bounded, read-only ZIP/JAR localization discovery. Never extracts to disk. */
internal object ArchiveLanguageScan {
    private const val MAX_ENTRY = 262144L
    private const val MAX_TOTAL = 1048576L
    private val language = setOf("properties", "json", "csv", "tsv", "xml")
    private val hint = Regex("lang|locale|locali|strings|dialog|text|translation|i18n", RegexOption.IGNORE_CASE)
    data class Found(val name: String, val rows: Int)
    data class Report(val total: Int, val inspected: Int, val found: List<Found>, val skipped: Int) {
        fun describe(): String = "ZIP 호환 아카이브 언어 조사 · 전체 $total · 읽기 시도 $inspected · 건너뜀 $skipped · " +
            found.joinToString("; ") { it.name + " (" + it.rows + "개)" }.ifEmpty { "지원되는 언어 표 없음" } +
            " · 제한된 읽기 전용 조사, 압축 파일 수정 없음"
    }

    private fun preflight(file: File): Int = RandomAccessFile(file, "r").use { input ->
        val size = input.length()
        require(size in 22L..134217728L) { "Archive size limit" }
        val length = minOf(size, 65557L).toInt()
        val tail = ByteArray(length)
        input.seek(size - length)
        input.readFully(tail)
        val buf = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
        fun u16(i: Int) = buf.getShort(i).toInt() and 65535
        fun u32(i: Int) = buf.getInt(i).toLong() and 0xffffffffL
        val end = (length - 22 downTo 0).firstOrNull {
            buf.getInt(it) == 0x06054b50 && it + 22 + u16(it + 20) == length
        } ?: error("Invalid ZIP end")
        val count = u16(end + 10)
        require(buf.getInt(end + 4) == 0 && count == u16(end + 8) && count <= 2048)
        val bytes = u32(end + 12)
        val offset = u32(end + 16)
        require(bytes <= 2097152 && offset + bytes == size - length + end)
        // Reject encrypted members and unsupported flags before opening ZipFile.
        var pos = offset
        repeat(count) {
            require(pos + 46 <= offset + bytes)
            input.seek(pos)
            val row = ByteArray(46)
            input.readFully(row)
            val header = ByteBuffer.wrap(row).order(ByteOrder.LITTLE_ENDIAN)
            require(header.getInt(0) == 0x02014b50)
            fun field(i: Int) = header.getShort(i).toInt() and 65535
            require(field(8) and 0x2041 == 0 && field(34) == 0)
            require(field(28) in 1..1024)
            pos += 46L + field(28) + field(30) + field(32)
            require(pos <= offset + bytes)
        }
        require(pos == offset + bytes)
        count
    }

    fun inspect(root: File, path: String, checkpoint: () -> Unit): Report {
        require(GameAgent.safe(path) && !Files.isSymbolicLink(root.toPath()))
        val file = File(root.canonicalFile, path)
        require(file.canonicalFile == file && Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS))
        require(file.extension.lowercase() in setOf("zip", "jar", "pk3", "pk4", "love"))
        checkpoint()
        val expected = preflight(file)
        return ZipFile(file).use { zip ->
            require(zip.size() == expected)
            val names = hashSetOf<String>()
            val candidates = mutableListOf<ZipEntry>()
            val iterator = zip.entries()
            while (iterator.hasMoreElements()) {
                checkpoint()
                val entry = iterator.nextElement()
                require(names.add(entry.name)) { "Duplicate archive member" }
                if (!entry.isDirectory && GameAgent.safe(entry.name) &&
                    entry.name.substringAfterLast('.').lowercase() in language) candidates += entry
            }
            val ordered = candidates.sortedWith(compareByDescending<ZipEntry> { hint.containsMatchIn(it.name) }.thenBy { it.name })
            val found = mutableListOf<Found>()
            var consumed = 0L
            var inspected = 0
            for (entry in ordered) {
                checkpoint()
                if (inspected >= 12 || found.size >= 6 || consumed >= MAX_TOTAL) break
                if (entry.method !in setOf(ZipEntry.STORED, ZipEntry.DEFLATED) ||
                    entry.size !in 1..MAX_ENTRY || entry.compressedSize !in 1..MAX_ENTRY ||
                    entry.size > entry.compressedSize * 100 ||
                    entry.size > MAX_TOTAL - consumed) continue
                inspected++
                consumed += entry.size
                // Allocate at most the declared size, then require EOF and matching CRC.
                val data = ByteArray(entry.size.toInt())
                zip.getInputStream(entry).use { stream ->
                    var offset = 0
                    while (offset < data.size) {
                        checkpoint()
                        val n = stream.read(data, offset, minOf(8192, data.size - offset))
                        require(n > 0)
                        offset += n
                    }
                    require(stream.read() == -1)
                }
                val crc = CRC32().also { it.update(data) }
                require(crc.value == entry.crc)
                val count = try {
                    val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString()
                    LanguageTable.parse(entry.name, text).size
                } catch (_: IllegalArgumentException) { 0 }
                catch (_: IllegalStateException) { 0 }
                catch (_: java.nio.charset.CharacterCodingException) { 0 }
                if (count > 0) found += Found(entry.name, count)
            }
            Report(expected, inspected, found, expected - inspected)
        }
    }
}
