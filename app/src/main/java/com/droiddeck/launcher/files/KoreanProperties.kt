package com.droiddeck.launcher.files

import java.io.*
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*

internal object KoreanProperties {
    data class Entry(val key: String, val source: String, val range: IntRange, val insideCsvQuotes: Boolean = false)
    data class Translation(val fingerprint: String, val value: String)
    data class Project(val path: String, val rows: Map<String, Translation>)

    private val line = Regex("[^\\r\\n]+")
    private val record = Regex("([A-Za-z0-9_.-]+)=([^\\r\\n]*)")
    // Numeric percentages are literal game values, not printf placeholders. Preserve the
    // exact signed value and its order while still rejecting ambiguous bare percent signs.
    private val token = Regex("""(?<![0-9.,])[-+]?(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]+)?%(?![A-Za-z0-9_%$])|%(?:\d+\$)?[-+0-9.]*[a-zA-Z%]|\{[A-Za-z0-9_.]+\}|</?[A-Za-z][^<>]*>""")
    fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    fun parse(text: String): List<Entry> {
        val keys = hashSetOf<String>()
        val entries = mutableListOf<Entry>()
        require(text.length <= 262144)
        for (match in line.findAll(text)) {
            val raw = match.value
            if (raw.isBlank() || raw.trimStart().startsWith("#") || raw.trimStart().startsWith("!")) continue
            val parts = record.matchEntire(raw) ?: error("단순 key=value 형식만 지원합니다.")
            val key = parts.groupValues[1]
            val value = parts.groupValues[2]
            require(key.length <= 256 && keys.add(key)) { "중복 키 또는 긴 키가 있습니다." }
            require('\\' !in value && value.length <= 4096 && value == value.trim() && value.none { it.isISOControl() }) {
                "이스케이프, 제어 문자, 앞뒤 공백 또는 긴 값이 있는 파일은 지원하지 않습니다."
            }
            if (value.isNotEmpty()) entries += Entry(key, value, match.range.first + key.length + 1..match.range.last)
        }
        require(entries.size in 1..2048) { "지원 범위는 번역 항목 1~2048개입니다." }
        return entries
    }

    private fun signature(text: String) = token.findAll(text).map { it.value }.toList()

    fun nextPlaceholder(source: String, draft: String): String? {
        val expected = signature(source)
        val entered = signature(draft)
        if (expected.take(entered.size) != entered) return null
        if (listOf(source, draft).any { text -> token.replace(text, "").any { it in "%{}<>" } }) return null
        return expected.getOrNull(entered.size)?.takeIf { draft.length + it.length <= 4096 }
    }

    fun validate(source: String, translated: String) {
        require(translated.isNotBlank() && translated == translated.trim() && translated.length <= 4096 &&
            translated.none { it.isISOControl() || it == '\\' }) { "한 줄의 유효한 번역을 입력하세요." }
        require(signature(source) == signature(translated)) { "변수·태그의 값과 순서를 확인하세요." }
        fun residue(s: String) = token.replace(s, "").filter { it in "%{}<>" }
        require(residue(source).isEmpty() && residue(translated).isEmpty()) { "지원하지 않는 변수 또는 태그 표기입니다." }
    }

    fun render(original: String, project: Project): String {
        val out = StringBuilder(original)
        for (entry in parse(original).asReversed()) {
            val row = project.rows[entry.key] ?: continue
            if (row.fingerprint != digest(entry.source)) continue
            validate(entry.source, row.value)
            out.replace(entry.range.first, entry.range.last + 1, row.value)
        }
        return out.toString()
    }

    fun encode(project: Project): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { data ->
            data.writeUTF("DDKO1")
            data.writeUTF(project.path)
            require(project.rows.size <= 2048)
            data.writeInt(project.rows.size)
            for ((key, row) in project.rows.toSortedMap()) {
                data.writeUTF(key)
                data.writeUTF(row.fingerprint)
                data.writeUTF(row.value)
                require(bytes.size() <= 1048576) { "프로젝트 크기 제한을 초과했습니다." }
            }
        }
        return bytes.toByteArray()
    }

    fun decode(input: InputStream, path: String): Project {
        val bytes = GamePatchStore.readLimited(input)
        DataInputStream(bytes.inputStream()).use { d ->
            require(d.readUTF() == "DDKO1" && d.readUTF() == path) { "다른 파일용 패치이거나 형식이 다릅니다." }
            val count = d.readInt()
            require(count in 0..2048)
            val rows = mutableMapOf<String, Translation>()
            repeat(count) {
                val key = d.readUTF()
                val hash = d.readUTF()
                val value = d.readUTF()
                require(key.matches(Regex("[A-Za-z0-9_.-]{1,256}")) && hash.matches(Regex("[0-9a-f]{64}")))
                require(value.length in 1..4096 && rows.put(key, Translation(hash, value)) == null)
            }
            require(d.read() == -1)
            return Project(path, rows)
        }
    }

    @Synchronized
    fun saveCurrent(file: File, expected: Project, next: Project) {
        require(expected.path == next.path)
        val current = if (file.exists()) file.inputStream().use { decode(it, expected.path) }
            else Project(expected.path, emptyMap())
        check(current == expected) { "다른 화면에서 초안이 변경됐어요. 파일을 다시 열어 주세요." }
        save(file,next)
    }

    @Synchronized
    fun save(file: File, project: Project) {
        val temp = Files.createTempFile(file.parentFile!!.toPath(), "korean-", ".tmp")
        try {
            FileOutputStream(temp.toFile()).use { it.write(encode(project)); it.fd.sync() }
            Files.move(temp, file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally { Files.deleteIfExists(temp) }
    }
}
