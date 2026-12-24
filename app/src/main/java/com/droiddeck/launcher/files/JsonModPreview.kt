package com.droiddeck.launcher.files

import org.json.JSONArray

/** Strict JSON scanner: preserves every byte of source text outside approved scalar value spans. */
internal object JsonModPreview {
    private data class Scalar(val start: Int, val end: Int, val numeric: Boolean)
    private val number = Regex("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?")
    private fun pointerPart(s: String) = s.replace("~", "~0").replace("/", "~1")

    private class Scanner(val text: String) {
        var i = 0
        var nodes = 0
        val scalars = linkedMapOf<String, Scalar>()
        fun ws() { while (i < text.length && text[i] in " \t\r\n") i++ }
        fun take(c: Char): Boolean {
            ws()
            if (i < text.length && text[i] == c) { i++; return true }
            return false
        }
        fun expect(c: Char) { require(take(c)) { "Invalid JSON syntax" } }
        fun string(): String {
            ws()
            val start = i
            require(i < text.length && text[i++] == '"')
            while (i < text.length) {
                val c = text[i++]
                when {
                    c == '"' -> return JSONArray("[" + text.substring(start, i) + "]").getString(0)
                    c == '\\' -> {
                        require(i < text.length)
                        val e = text[i++]
                        if (e == 'u') {
                            require(i + 4 <= text.length && text.substring(i, i + 4).all { it in "0123456789abcdefABCDEF" })
                            i += 4
                        } else require(e in "\"\\/bfnrt")
                    }
                    else -> require(c.code >= 32)
                }
            }
            error("Unterminated JSON string")
        }
        fun value(path: String, depth: Int) {
            require(depth <= 32 && ++nodes <= 12000)
            ws()
            require(i < text.length)
            val start = i
            when (text[i]) {
                '{' -> {
                    i++
                    if (take('}')) return
                    val seen = hashSetOf<String>()
                    do {
                        val key = string()
                        require(seen.add(key)) { "Duplicate JSON key" }
                        expect(':')
                        value(path + "/" + pointerPart(key), depth + 1)
                    } while (take(','))
                    expect('}')
                }
                '[' -> {
                    i++
                    if (take(']')) return
                    var index = 0
                    do { value(path + "/" + index++, depth + 1) } while (take(','))
                    expect(']')
                }
                '"' -> { string() }
                't', 'f', 'n' -> {
                    val literal = when (text[i]) { 't' -> "true"; 'f' -> "false"; else -> "null" }
                    require(text.startsWith(literal, i))
                    i += literal.length
                    if (literal != "null") scalars[path] = Scalar(start, i, false)
                }
                else -> {
                    val m = number.find(text, i)
                    require(m != null && m.range.first == i) { "Invalid JSON number" }
                    i = m.range.last + 1
                    scalars[path] = Scalar(start, i, true)
                }
            }
        }
    }

    /** Read-only strict scalar inventory; strings are never returned. */
    internal fun scalarValues(original: String): Map<String, String> {
        require(original.length <= 24000)
        val scanner = Scanner(original)
        scanner.ws()
        require(scanner.i < original.length && original[scanner.i] in "{[")
        scanner.value("", 0)
        scanner.ws()
        require(scanner.i == original.length)
        return scanner.scalars.mapValues { (_, span) -> original.substring(span.start, span.end) }
    }

    fun preview(original: String, updates: Map<String, String>): GameConfigPreview.Preview {
        require(original.length <= 24000 && updates.size in 1..20)
        val scanner = Scanner(original)
        scanner.ws()
        require(scanner.i < original.length && original[scanner.i] in "{[")
        scanner.value("", 0)
        scanner.ws()
        require(scanner.i == original.length) { "Trailing JSON content" }
        val edits = updates.map { (path, after) ->
            require(path.startsWith("/") && path.length <= 512 && path.none { it.isISOControl() })
            val span = requireNotNull(scanner.scalars[path]) { "Existing JSON numeric/boolean value not found: $path" }
            val before = original.substring(span.start, span.end)
            require(after.length <= 32 && if (span.numeric) number.matches(after) &&
                after.toDoubleOrNull()?.isFinite() == true else after == "true" || after == "false") {
                "JSON scalar type or value is invalid"
            }
            Triple(span, after, GameConfigPreview.Change(path, before, after))
        }.filter { it.third.before != it.third.after }
        require(edits.isNotEmpty()) { "No changes" }
        val out = StringBuilder(original)
        edits.sortedByDescending { it.first.start }.forEach { (span, after, _) ->
            out.replace(span.start, span.end, after)
        }
        return GameConfigPreview.Preview(original, out.toString(), edits.map { it.third })
    }
}
