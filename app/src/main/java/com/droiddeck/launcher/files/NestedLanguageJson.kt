package com.droiddeck.launcher.files

/** Bounded JSON localization reader. Edits only unescaped string values; preserves structural bytes. */
internal object NestedLanguageJson {
    private val number = Regex("""-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?""")
    private val keyPattern = Regex("[A-Za-z0-9_.-]{1,256}")
    fun parse(text: String, rpgKind: String? = null): List<KoreanProperties.Entry> {
        require(text.length in 1..262144)
        return Reader(text, rpgKind).read()
    }
    private class Reader(val text: String, val rpgKind: String?) {
        var pos = 0
        var nodes = 0
        val rows = mutableListOf<KoreanProperties.Entry>()
        val ids = hashSetOf<String>()
        val codes = hashMapOf<List<String>, Int>()
        val rowPaths = mutableListOf<List<String>>()
        fun ws() { while (pos < text.length && text[pos] in " \t\r\n") pos++ }
        fun peek(): Char { ws(); require(pos < text.length); return text[pos] }
        fun eat(ch: Char) { require(peek() == ch) { "JSON syntax error" }; pos++ }
        fun quoted(): IntRange {
            eat('"')
            val start = pos
            while (pos < text.length) {
                val ch = text[pos++]
                if (ch == '"') return start until pos - 1
                require(ch >= ' ')
                if (ch == '\\') {
                    require(pos < text.length)
                    val escape = text[pos++]
                    require(escape in "\"\\/bfnrtu")
                    if (escape == 'u') repeat(4) {
                        require(pos < text.length && text[pos] in "0123456789abcdefABCDEF")
                        pos++
                    }
                }
            }
            error("Unclosed JSON string")
        }
        fun read(): List<KoreanProperties.Entry> {
            require(peek() == '{' || (rpgKind != null && peek() == '[')) { "JSON root object required" }
            value(emptyList(), 0)
            ws()
            require(pos == text.length)
            val filtered = if (rpgKind == null) rows else rows.filterIndexed { i, _ -> RpgMakerLanguage.allowed(rpgKind, rowPaths[i], codes) }
            require(filtered.size in 1..2048)
            return filtered
        }
        fun value(path: List<String>, depth: Int) {
            require(depth <= 24 && ++nodes <= 16000) { "JSON analysis limit" }
            when (peek()) {
                '{' -> {
                    eat('{')
                    val keys = hashSetOf<String>()
                    if (peek() == '}') { eat('}'); return }
                    while (true) {
                        val key = text.substring(quoted())
                        require(keyPattern.matches(key) && keys.add(key)) { "Unsupported or duplicate JSON key" }
                        eat(':')
                        value(path + "k:$key", depth + 1)
                        if (peek() == '}') { eat('}'); break }
                        eat(',')
                    }
                }
                '[' -> {
                    eat('[')
                    var index = 0
                    if (peek() == ']') { eat(']'); return }
                    while (true) {
                        value(path + ("i:" + index++), depth + 1)
                        if (peek() == ']') { eat(']'); break }
                        eat(',')
                    }
                }
                '"' -> {
                    val range = quoted()
                    val source = text.substring(range)
                    if (rpgKind != null && !RpgMakerLanguage.candidate(rpgKind, path)) return
                    // Preserve unsupported escapes, whitespace-sensitive strings and empty values verbatim.
                    if (source.isEmpty() || source.length > 4096 || source.trim() != source ||
                        source.any { it == '\\' || it.isISOControl() }) return
                    val key = if (path.size == 1) path.single().removePrefix("k:")
                        else "nested-" + KoreanProperties.digest(path.joinToString("/"))
                    require(rows.size < (if (rpgKind == null) 2048 else 16000) && ids.add(key)) { "Translation row limit or duplicate ID" }
                    rows += KoreanProperties.Entry(key, source, range, path.joinToString(" / ") { it.substring(2) })
                    if (rpgKind != null) rowPaths += path
                }
                else -> {
                    val start = pos
                    while (pos < text.length && text[pos] !in ",]} \t\r\n") pos++
                    val literal = text.substring(start, pos)
                    require(literal in setOf("true", "false", "null") || number.matches(literal))
                    if (rpgKind != null && path.lastOrNull() == "k:code" && path.getOrNull(path.size-2)?.startsWith("i:") == true && path.getOrNull(path.size-3) == "k:list") {
                        literal.toIntOrNull()?.let { codes[path.dropLast(1)] = it }
                    }
                }
            }
        }
    }
}
