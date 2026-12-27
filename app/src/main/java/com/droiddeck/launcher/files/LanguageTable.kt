package com.droiddeck.launcher.files

/** Keep every byte outside the translated value spans, including BOM and CRLF. */
internal object LanguageTable {
    val formats = setOf("properties","json","csv","tsv","xml","ini","po")
    private val names = Regex("""(?i)(?:^|[/_.-])(?:i18n|l10n|lang(?:uages?)?|locales?|locali[sz]ations?|translations?|strings?|texts?|dialogues?|english|en|korean|ko)(?:[/_.-]|$)""")
    // Locale-keyed Unity-style JSON exported as a list of stable key/value records.
    private val namedRecords = Regex("""localizedText_[A-Za-z]{2,3}(?:[-_][A-Za-z0-9]{2,8})?\.json""", RegexOption.IGNORE_CASE)
    private val englishRecords = Regex("""localizedText_en(?:[-_][A-Za-z0-9]{2,8})?\.json""")
    fun koreanCompanion(path: String): String? {
        if (!GameAgent.safe(path)) return null
        val file = path.substringAfterLast('/')
        val directory = path.substringBeforeLast('/', "")
        fun sibling(name: String) = if (directory.isEmpty()) name else "$directory/$name"
        if (englishRecords.matches(file)) return sibling("localizedText_ko.json")
        // Only exact locale filename or a single exact locale directory segment.
        // Matching keys, Korean text and placeholders are checked by fillReference;
        // an unrelated Korean file is never evidence for this English source.
        val extension = file.substringAfterLast('.', "")
        if (extension !in setOf("properties","json","csv","tsv","xml","ini")) return null
        val parts = path.split('/')
        if (parts.dropLast(1).any { it == "ko" }) return null
        val locale = parts.dropLast(1).withIndex().filter { it.value == "en" }
        if (file == "en.$extension") return if (locale.isEmpty()) sibling("ko.$extension") else null
        if (locale.size != 1 || file == "ko.$extension") return null
        return parts.mapIndexed { i, part -> if (i == locale.single().index) "ko" else part }.joinToString("/")
            .takeIf(GameAgent::safe)
    }
    private fun recordFile(path: String) = namedRecords.matches(path.substringAfterLast('/'))
    fun candidate(path: String) = path.substringAfterLast('.').lowercase() in formats &&
        (path.endsWith(".properties",true) || path.endsWith(".po",true) || names.containsMatchIn(path) || recordFile(path))
    private fun header(line: String, sep: Char) =
        line == "key${sep}value" || line == "\"key\"$sep\"value\"" ||
            line == "key$sep\"value\"" || line == "\"key\"${sep}value"

    // Unity Localization 1.5 String Table CSV, single English or English with an existing Korean column.
    private data class UnityLayout(val width: Int, val englishIndex: Int, val koreanIndex: Int? = null)
    private val unityHeaders = mapOf(
        "Key,Id,English(en)" to UnityLayout(3, 2),
        "Key,Id,Shared Comments,English(en)" to UnityLayout(4, 3),
        "Key,Id,English(en),English(en) Comments" to UnityLayout(4, 2),
        "Key,Id,Shared Comments,English(en),English(en) Comments" to UnityLayout(5, 3),
    )
    private val locales = setOf("English(en)", "Korean(ko)", "French(fr)", "Japanese(ja)", "German(de)", "Spanish(es)")
    private fun unityLayout(header: String): UnityLayout? {
        if (header.length > 512) return null
        // Known field names contain neither commas nor quotes. Strip only whole-field quotes.
        val fields = header.split(',').map { it.removeSurrounding("\"") }
        if (fields.size !in 3..15 || fields[0] != "Key" || fields[1] != "Id") return null
        unityHeaders[fields.joinToString(",")]?.let { return it }
        var i = if (fields[2] == "Shared Comments") 3 else 2
        val seen = mutableSetOf<String>()
        while (i < fields.size) {
            val locale = fields[i++]
            if (locale !in locales || !seen.add(locale)) return null
            if (fields.getOrNull(i) == "$locale Comments") i++
        }
        if ("English(en)" !in seen || "Korean(ko)" !in seen) return null
        return UnityLayout(fields.size, fields.indexOf("English(en)"), fields.indexOf("Korean(ko)"))
    }

    fun fillsKorean(path: String, text: String) = path.endsWith(".po",true) || (path.endsWith(".csv",true) &&
        unityLayout(text.take(520).removePrefix("\uFEFF").substringBefore('\n').removeSuffix("\r"))?.koreanIndex != null)

    const val unityProblem = "Unity CSV 열·행 형식을 확인하세요. 다국어 표는 English(en)과 Korean(ko)이 하나씩 필요하며 중복·미지원 열은 제외합니다."

    private val unityId = Regex("[1-9][0-9]{0,18}")
    private data class Cell(val value: String, val span: IntRange)

    // Find the next record in one pass. Doubled quotes toggle twice.
    // unityRow separately validates quoting and the exact column count.
    private fun unityEnd(text: String, start: Int): Int {
        var quoted = false
        for (i in start until text.length) {
            when (text[i]) {
                '"' -> quoted = !quoted
                '\r' -> require(text.getOrNull(i + 1) == '\n')
                '\n' -> if (!quoted) return i
                else -> require(!text[i].isISOControl())
            }
        }
        require(!quoted)
        return text.length
    }

    private fun unityRow(line: String, offset: Int, width: Int): List<Cell> {
        var at = 0
        return List(width) { column ->
            val start = at
            val value = if (line.getOrNull(at) == '"') {
                at++
                buildString {
                    while (true) {
                        require(at < line.length)
                        val c = line[at++]
                        if (c == '"') {
                            if (line.getOrNull(at) != '"') break
                            at++
                        }
                        append(c)
                    }
                }
            } else {
                while (at < line.length && line[at] !in ",\r\n") {
                    require(line[at] != '"')
                    at++
                }
                line.substring(start, at)
            }
            val span = (offset + start) until (offset + at)
            if (column == width - 1) require(at == line.length)
            else {
                require(line.getOrNull(at) == ',')
                at++
            }
            Cell(value, span)
        }
    }

    fun textAssetCharset(raw: ByteArray) = when {
        raw.size < 2 -> Charsets.UTF_8
        raw[0] == 0xff.toByte() && raw[1] == 0xfe.toByte() -> Charsets.UTF_16LE
        raw[0] == 0xfe.toByte() && raw[1] == 0xff.toByte() -> Charsets.UTF_16BE
        else -> Charsets.UTF_8
    }

    // Unity often stores the TextAsset name without its original extension.
    // A header selects a parser only. PackedLanguage still validates the entire payload.
    fun extensionlessPath(name: String, raw: ByteArray): String {
        val charset = textAssetCharset(raw)
        val limit = if (charset == Charsets.UTF_8) 520 else 1040
        val prefix = String(raw, 0, minOf(raw.size, limit), charset).removePrefix("\uFEFF")
        val first = prefix.substringBefore('\n', "").removeSuffix("\r")
        val ext = when {
            header(first, ',') || unityLayout(first) != null -> "csv"
            header(first, '\t') -> "tsv"
            else -> "json"
        }
        return "$name.$ext"
    }

    private val key = Regex("[A-Za-z0-9_.-]{1,256}")
    private val iniSection = Regex("""[ \t]*\[([A-Za-z0-9_.-]{1,256})][ \t]*""")
    private val iniRow = Regex("""[ \t]*([A-Za-z0-9_.-]{1,256})[ \t]*=[ \t]*(.*)""")
    private val iniScalar = Regex("""(?i)(?:true|false|yes|no|on|off|null|[+-]?[0-9]+(?:\.[0-9]+)?)""")
    private val xml = Regex("""<string name="([A-Za-z0-9_.-]{1,256})">([^<>&\r\n]{1,4096})</string>""")

    fun parse(path: String, text: String) = read(path, text, null)

    private fun read(path: String, text: String, targets: MutableMap<String,String>?): List<KoreanProperties.Entry> {
        require(text.length in 1..262144)
        if (text.startsWith('\uFEFF')) {
            require(!text.startsWith("\uFEFF\uFEFF"))
            return read(path,text.drop(1),targets).map { it.copy(range = (it.range.first+1)..(it.range.last+1)) }
        }
        val ext = path.substringAfterLast('.').lowercase()
        if (ext == "properties") return KoreanProperties.parse(text)
        if (ext == "po") return GettextPo.read(text,targets)
        val rows = mutableListOf<KoreanProperties.Entry>()
        val seen = hashSetOf<String>()
        var pos = 0
        fun add(id: String, value: String, span: IntRange, allowEmpty: Boolean = false, insideCsvQuotes: Boolean = false) {
            require(key.matches(id) && seen.add(id) && seen.size <= 2048)
            if (allowEmpty && value.isEmpty()) return
            require(value.length in 1..4096 && value.trim() == value && value.none { it.isISOControl() || it == '\\' })
            rows.add(KoreanProperties.Entry(id,value,span,insideCsvQuotes))
        }
        fun whitespace() {
            while (pos < text.length && text[pos] in " \r\n\t") pos++
        }
        fun expect(c: Char) { whitespace(); require(text.getOrNull(pos) == c); pos++ }
        fun quoted(decodeEscapes: Boolean = false): Pair<String, IntRange> {
            expect('"')
            val start = pos
            val value = StringBuilder()
            while (pos < text.length && text[pos] != '"') {
                val c = text[pos++]
                require(!c.isISOControl())
                if (c != '\\') value.append(c)
                else {
                    require(decodeEscapes && pos < text.length)
                    when (val escape = text[pos++]) {
                        '"', '/' -> value.append(escape)
                        'n' -> value.append('\n')
                        'r' -> value.append('\r')
                        'u' -> {
                            require(pos + 4 <= text.length)
                            val hex = text.substring(pos,pos+4)
                            require(hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' })
                            value.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> error("지원하지 않는 JSON 이스케이프입니다.")
                    }
                }
            }
            require(pos < text.length)
            val decoded = value.toString()
            require(wellFormedUnicode(decoded))
            return decoded to (start until pos++)
        }
        val jsonKeys = hashSetOf<String>()
        val jsonBreak = Regex("""\\r\\n|\\n""")
        fun jsonValue(id: String, value: String, span: IntRange, padded: Boolean = false) {
            // Reserve the original flattened key as well as each derived line key.
            require(key.matches(id) && jsonKeys.add(id) && jsonKeys.size <= 2048)
            fun piece(label: String, decoded: String, rawSpan: IntRange, trimPadding: Boolean) {
                val core = if (trimPadding) decoded.trim(' ') else decoded
                if (core.isEmpty()) {
                    add(label, "", rawSpan, allowEmpty = true)
                    return
                }
                val left = if (trimPadding) decoded.indexOfFirst { it != ' ' } else 0
                val right = if (trimPadding) decoded.length - 1 - decoded.indexOfLast { it != ' ' } else 0
                val raw = text.substring(rawSpan.first, rawSpan.last + 1)
                require(raw.startsWith(" ".repeat(left)) && raw.endsWith(" ".repeat(right)))
                add(label, core, (rawSpan.first + left)..(rawSpan.last - right))
            }
            if ('\n' !in value) {
                piece(id, value, span, padded)
                return
            }
            // Only literal JSON newline escapes are supported. Unicode-escaped
            // control characters, lone CR and unsupported escape sequences stay rejected.
            require(value.length <= 4096 && '\r' !in value.replace("\r\n",""))
            val raw = text.substring(span.first, span.last + 1)
            val rawBreaks = jsonBreak.findAll(raw).toList()
            val decodedBreaks = Regex("\r\n|\n").findAll(value).toList()
            require(rawBreaks.size == decodedBreaks.size && rawBreaks.isNotEmpty())
            var start = 0
            var decodedStart = 0
            for (i in 0..rawBreaks.size) {
                val rawEnd = rawBreaks.getOrNull(i)?.range?.first ?: raw.length
                val decodedEnd = decodedBreaks.getOrNull(i)?.range?.first ?: value.length
                piece("jsonLine.$i.$id", value.substring(decodedStart,decodedEnd),
                    (span.first + start) until (span.first + rawEnd),true)
                if (i < rawBreaks.size) {
                    require(rawBreaks[i].value == if (decodedBreaks[i].value == "\r\n") "\\r\\n" else "\\n")
                    start = rawBreaks[i].range.last + 1
                    decodedStart = decodedBreaks[i].range.last + 1
                }
            }
        }
        fun strings(prefix: String) {
            expect('[')
            whitespace()
            if (text.getOrNull(pos) == ']') {
                pos++
                return
            }
            var index = 0
            while (true) {
                val (value,span) = quoted(decodeEscapes = true)
                jsonValue(prefix + index++,value,span)
                whitespace()
                if (text.getOrNull(pos) != ',') break
                pos++
            }
            expect(']')
        }
        fun keyValueRecords() {
            expect('[')
            whitespace()
            if (text.getOrNull(pos) == ']') {
                pos++
                return
            }
            while (true) {
                expect('{')
                val fields = mutableMapOf<String, Pair<String, IntRange>>()
                repeat(2) { index ->
                    val (tag) = quoted()
                    require((tag == "key" || tag == "value") && tag !in fields)
                    expect(':')
                    fields[tag] = quoted(decodeEscapes = tag == "value")
                    if (index == 0) expect(',')
                }
                expect('}')
                val id = fields.getValue("key").first
                val (value, span) = fields.getValue("value")
                jsonValue(id,value,span,padded = true)
                whitespace()
                if (text.getOrNull(pos) != ',') break
                pos++
            }
            expect(']')
        }
        var recordTable = false
        fun obj(prefix: String, depth: Int) {
            require(depth <= 16)
            expect('{')
            whitespace()
            if (text.getOrNull(pos) == '}') {
                pos++
                return
            }
            val keys = hashSetOf<String>()
            while (true) {
                val (part) = quoted()
                require(key.matches(part) && keys.add(part))
                val id = prefix + part
                require(id.length <= 256)
                expect(':')
                whitespace()
                when (text.getOrNull(pos)) {
                    '{' -> obj("$id.",depth+1)
                    '[' -> {
                        var next = pos + 1
                        while (text.getOrNull(next)?.let { it in " \r\n\t" } == true) next++
                        if (depth == 0 && part == "items" && recordFile(path) && text.getOrNull(next) == '{') {
                            keyValueRecords()
                            recordTable = true
                        } else strings("$id.")
                    }
                    else -> {
                        val (value,span) = quoted(decodeEscapes = true)
                        jsonValue(id,value,span)
                    }
                }
                whitespace()
                if (text.getOrNull(pos) != ',') break
                pos++
            }
            expect('}')
            if (depth == 0 && recordTable) require(keys == setOf("items"))
        }
        when (ext) {
            "json" -> {
                whitespace()
                if (text.getOrNull(pos) == '[') strings("") else obj("",0)
                whitespace()
                require(pos == text.length)
            }
            "xml" -> {
                for (m in xml.findAll(text)) {
                    require(text.substring(pos,m.range.first).trim() == if (rows.isEmpty()) "<resources>" else "")
                    val v = requireNotNull(m.groups[2])
                    add(m.groupValues[1],v.value,v.range)
                    pos = m.range.last + 1
                }
                require(text.substring(pos).trim() == "</resources>")
            }
            "ini" -> {
                require(candidate(path)) { "언어 파일로 식별된 INI 파일만 지원합니다." }
                var section = ""
                val sections = hashSetOf<String>()
                // Plain INI only: no quoted/multiline values or ambiguous inline comments.
                // Comments, separators, BOM, newlines and spacing outside a string are untouched.
                while (pos < text.length) {
                    val end = text.indexOf('\n',pos).let { if (it < 0) text.length else it }
                    val line = text.substring(pos,end).removeSuffix("\r")
                    val first = line.trimStart(' ','\t').firstOrNull()
                    if (first != null && first !in ";#") {
                        if (first == '[') {
                            section = requireNotNull(iniSection.matchEntire(line)).groupValues[1]
                            require(sections.add(section.lowercase(java.util.Locale.ROOT)))
                        } else {
                            val m = requireNotNull(iniRow.matchEntire(line))
                            val raw = requireNotNull(m.groups[2])
                            val value = raw.value.trimEnd(' ','\t')
                            val name = m.groupValues[1]
                            val id = if (section.isEmpty()) name else "$section.$name"
                            require(plainIniValue(value))
                            if (value.isEmpty() || iniScalar.matches(value)) {
                                require(key.matches(id) && seen.add(id.lowercase(java.util.Locale.ROOT)) && seen.size <= 2048)
                            } else {
                                // INI lookups may be case-insensitive, but retain the exact key for the patch.
                                require(seen.add(id.lowercase(java.util.Locale.ROOT)))
                                require(key.matches(id) && seen.size <= 2048)
                                require(value.length in 1..4096 && value.trim() == value && value.none { it.isISOControl() || it == '\\' })
                                val start = pos + raw.range.first
                                rows.add(KoreanProperties.Entry(id,value,start until start + value.length))
                            }
                        }
                    }
                    pos = end+1
                }
            }
            "csv","tsv" -> {
                val layout = if (ext == "csv") unityLayout(text.substringBefore('\n').removeSuffix("\r")) else null
                if (ext == "csv" && text.startsWith("Key,Id,")) require(layout != null) { unityProblem }
                val unityKeys = hashSetOf<String>()
                val unityIds = hashSetOf<Long>()
                var hasHeader = false
                val sep = if (ext == "csv") ',' else '\t'
                while (pos < text.length) {
                    val end = if (layout != null) unityEnd(text,pos) else text.indexOf('\n',pos).let { if (it < 0) text.length else it }
                    val line = text.substring(pos,end).removeSuffix("\r")
                    if (layout != null) {
                        if (pos != 0) {
                            val cells = unityRow(line, pos, layout.width)
                            val name = cells[0].value
                            val id = cells[1].value
                            require(key.matches(name) && unityKeys.add(name))
                            require(unityId.matches(id) && unityIds.add(requireNotNull(id.toLongOrNull())))
                            val english = cells[layout.englishIndex]
                            if (layout.koreanIndex != null) {
                                require(unityKeys.size <= 2048)
                                val target = cells[layout.koreanIndex]
                                val identity = "unityKo.$id.$name"
                                targets?.put(identity,target.value)
                                if (target.value.isEmpty()) {
                                    require('\n' !in english.value) { "빈 한국어 셀에 여러 줄의 영어를 자동 배치할 수 없습니다." }
                                    add(identity, english.value, target.span, allowEmpty = true)
                                }
                            } else if ('\n' !in english.value) {
                                add("unity.$id.$name", english.value, english.span, allowEmpty = true)
                            } else {
                                require(english.value.length <= 4096 && text[english.span.first] == '"')
                                // Use raw offsets so doubled quotes cannot shift later edits.
                                var start = english.span.first + 1
                                var index = 0
                                while (start <= english.span.last) {
                                    val stop = text.indexOf('\n', start).let {
                                        if (it in start until english.span.last) it else english.span.last
                                    }
                                    val raw = text.substring(start, stop).removeSuffix("\r")
                                    add("unityLine.${index++}.$id.$name", raw.replace("\"\"", "\""),
                                        start until start + raw.length, allowEmpty = true, insideCsvQuotes = true)
                                    start = stop + 1
                                }
                            }
                        }
                        pos = end + 1
                        continue
                    }
                    val split = line.indexOf(sep)
                    require(split > 0)
                    val label = line.take(split)
                    val raw = line.substring(split+1)
                    if (header(line,sep)) {
                        require(pos == 0)
                        hasHeader = true
                    } else {
                        val id = if (hasHeader) label.removeSurrounding("\"") else label
                        val quoted = raw.startsWith('"')
                        val value = if (quoted) {
                            require(raw.length >= 2 && raw.endsWith('"'))
                            val body = raw.substring(1,raw.lastIndex)
                            require('"' !in body.replace("\"\"",""))
                            body.replace("\"\"","\"")
                        } else {
                            require(sep !in raw && '"' !in raw)
                            raw
                        }
                        add(id,value,(pos+split+1) until (pos+line.length))
                    }
                    pos = end+1
                }
                if (layout?.koreanIndex != null) {
                    require(unityKeys.isNotEmpty())
                    return rows
                }
            }
            else -> error("언어 파일 형식 미지원")
        }
        require(rows.isNotEmpty())
        return rows
    }

    /** Validate the output before persisting a translation, not only at final installation. */
    fun validateReplacement(path: String, source: String, value: String) {
        KoreanProperties.validate(source, value)
        val ext = path.substringAfterLast('.').lowercase()
        when (ext) {
            "xml" -> require(value.none { it in "<>&" }) { "XML 번역에 <, >, & 문자를 사용할 수 없습니다." }
            "csv", "tsv" -> require(value.first() !in "=+-@") { "표의 번역은 수식 형태로 시작할 수 없습니다." }
            "ini" -> require(plainIniValue(value) && !iniScalar.matches(value)) {
                "INI 번역에 주석 기호, 앞쪽 따옴표 또는 설정 값만 넣을 수 없습니다."
            }
        }
    }

    private fun plainIniValue(value: String) =
        value.none { it == ';' || it == '#' } && !value.startsWith('"') && !value.startsWith('\'')

    fun render(text: String, project: KoreanProperties.Project): String {
        val targets = mutableMapOf<String,String>()
        val entries = read(project.path, text, targets)
        val output = StringBuilder(text)
        val ext = project.path.substringAfterLast('.').lowercase()
        val expected = entries.associate { entry ->
            val row = project.rows[entry.key]?.takeIf { it.fingerprint == KoreanProperties.digest(entry.source) }
            val replacement = row?.value ?: entry.source
            if (row != null) {
                validateReplacement(project.path, entry.source, replacement)
            }
            entry.key to replacement
        }
        for (entry in entries.asReversed()) {
            val value = expected.getValue(entry.key)
            if (value == entry.source) continue
            if (entry.key in targets) targets[entry.key] = value
            val encoded = if (entry.insideCsvQuotes) value.replace("\"", "\"\"")
                else if (ext in setOf("json","po")) value.replace("\"", "\\\"")
                else if (ext in setOf("csv","tsv") &&
                (text.getOrNull(entry.range.first) == '"' || '"' in value || (ext == "csv" && ',' in value)))
                "\"" + value.replace("\"","\"\"") + "\"" else value
            output.replace(entry.range.first, entry.range.last + 1, encoded)
            require(output.length <= 262144)
        }
        val rendered = output.toString()
        if (targets.isEmpty()) {
            require(parse(project.path, rendered).map { it.key to it.source } == expected.toList())
        } else {
            val actual = mutableMapOf<String,String>()
            read(project.path, rendered, actual)
            require(actual == targets)
        }
        return rendered
    }

    private fun wellFormedUnicode(s: String): Boolean {
        var i = 0
        while (i < s.length) {
            val c = s[i++]
            if (c.isHighSurrogate()) {
                if (i == s.length || !s[i++].isLowSurrogate()) return false
            } else if (c.isLowSurrogate()) return false
        }
        return true
    }
}
