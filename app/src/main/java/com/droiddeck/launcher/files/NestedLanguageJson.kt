package com.droiddeck.launcher.files

/** Bounded JSON localization reader. Edits only unescaped string values; preserves structural bytes. */
internal object NestedLanguageJson {
    private val number = Regex("""-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?""")
    private val keyPattern = Regex("[A-Za-z0-9_.-]{1,256}")
    fun parse(text: String): List<KoreanProperties.Entry> {
        require(text.length in 1..262144)
        return Reader(text).read()
    }
    private class Reader(val text: String) {
        var pos = 0
        var nodes = 0
        val rows = mutableListOf<KoreanProperties.Entry>()
        val ids = hashSetOf<String>()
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
            require(peek() == '{') { "JSON root object required" }
            value(emptyList(), 0)
            ws()
            require(pos == text.length && rows.isNotEmpty())
            return rows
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
                    // Preserve unsupported escapes, whitespace-sensitive strings and empty values verbatim.
                    if (source.isEmpty() || source.length > 4096 || source.trim() != source ||
                        source.any { it == '\\' || it.isISOControl() }) return
                    val key = if (path.size == 1) path.single().removePrefix("k:")
                        else "nested-" + KoreanProperties.digest(path.joinToString("/"))
                    require(rows.size < 2048 && ids.add(key)) { "Translation row limit or duplicate ID" }
                    rows += KoreanProperties.Entry(key, source, range, path.joinToString(" / ") { it.substring(2) })
                }
                else -> {
                    val start = pos
                    while (pos < text.length && text[pos] !in ",]} \t\r\n") pos++
                    val literal = text.substring(start, pos)
                    require(literal in setOf("true", "false", "null") || number.matches(literal))
                }
            }
        }
    }
}
