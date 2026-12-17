package com.droiddeck.launcher.files

/** Restricted Ren'Py generated translation scripts, never general game scripts. */
internal object RenpyLanguage {
    private val header = Regex("""translate ([A-Za-z_][A-Za-z0-9_]*) ([A-Za-z0-9_]+):[ \t]*""")
    private val pair = Regex("""([ \t]+)(old|new) "([^"\\\r\n]*)"[ \t]*""")
    private val speech = Regex("""([ \t]+)(?:([A-Za-z_][A-Za-z0-9_]*) )?"([^"\\\r\n]*)"[ \t]*""")
    private val original = Regex("""[ \t]+# (?:([A-Za-z_][A-Za-z0-9_]*) )?"([^"\\\r\n]*)"[ \t]*""")
    private val commands = setOf("jump","call","voice","play","queue","stop","scene","show","hide","with","extend",
        "pause","return","window","python","text","style","image","define","default","label","menu","init","screen",
        "translate","old","new","camera","nvl","say","if","elif","else","while","for","pass","centered","renpy","script")
    fun supports(path: String): Boolean {
        val parts = path.split('/')
        val i = parts.indexOf("tl")
        return i >= 0 && (i == 0 || parts[i-1] == "game") && parts.size >= i+3 &&
            parts[i+1].matches(Regex("[A-Za-z_][A-Za-z0-9_]*")) &&
            parts.drop(i+2).all { it.isNotBlank() && !it.startsWith('.') && '\\' !in it } &&
            parts.last().endsWith(".rpy", true)
    }
    // Interpolation, text tags, escapes and special formatting are deliberately excluded.
    private fun simple(s: String) = s.length in 1..4096 && s == s.trim() &&
        s.none { it.isISOControl() || it in "\"\\[]{}%<>" }

    fun parse(path: String, text: String): List<KoreanProperties.Entry> {
        require(supports(path) && text.length in 1..262144)
        val rows = mutableListOf<KoreanProperties.Entry>()
        var block: String? = null
        var old: String? = null
        var comment: Pair<String,String>? = null
        val blocks = hashSetOf<String>()
        var position = 0
        fun add(line: Int, match: MatchGroup, fallback: String) {
            val value = match.value.ifEmpty { fallback }
            if (!simple(value) || !simple(fallback)) return
            require(rows.size < 2048)
            val key = "rpy-" + KoreanProperties.digest(block + ":" + line)
            rows += KoreanProperties.Entry(key, value,
                (position+match.range.first)..(position+match.range.last), block + " / " + (line+1))
        }
        text.split('\n').forEachIndexed { lineNo, raw ->
            val line = raw.removeSuffix("\r")
            val trimmed = line.trim()
            val h = header.matchEntire(line)
            when {
                h != null -> {
                    require(old == null)
                    block = h.groupValues[1]+"/"+h.groupValues[2]
                    require(blocks.add(requireNotNull(block)) || h.groupValues[2] == "strings")
                    comment = null
                }
                trimmed.isEmpty() -> { comment = null }
                trimmed.startsWith("#") -> {
                    val m = original.matchEntire(line)
                    comment = m?.let { it.groupValues[1] to it.groupValues[2] }
                }
                block?.endsWith("/strings") == true -> {
                    val m = requireNotNull(pair.matchEntire(line)) { "Unsupported Ren'Py strings statement" }
                    if (m.groupValues[2] == "old") {
                        require(old == null)
                        old = m.groupValues[3]
                    } else {
                        val previous = requireNotNull(old)
                        add(lineNo, requireNotNull(m.groups[3]), previous)
                        old = null
                    }
                    comment = null
                }
                block != null -> {
                    require(old == null)
                    if (trimmed == "pass" && line.firstOrNull()?.isWhitespace() == true) {
                        comment = null
                    } else {
                        val m = requireNotNull(speech.matchEntire(line)) { "Unsupported Ren'Py dialogue statement" }
                        val speaker = m.groupValues[2]
                        val source = requireNotNull(comment) { "Generated source comment required" }
                        require(speaker == source.first && speaker !in commands)
                        add(lineNo, requireNotNull(m.groups[3]), source.second)
                        comment = null
                    }
                }
                else -> error("Only generated Ren'Py translation blocks supported")
            }
            position += raw.length + 1
        }
        require(old == null && rows.isNotEmpty())
        return rows
    }

    fun validateValue(value: String) { require(simple(value)) { "Ren'Py interpolation or syntax unsupported" } }

    /** Verify that only the approved quoted text regions changed before any game-file write. */
    fun validateRewrite(path: String, before: String, after: String) {
        val a = parse(path,before)
        val b = parse(path,after)
        require(a.map { it.key } == b.map { it.key })
        fun skeleton(text: String, entries: List<KoreanProperties.Entry>): String {
            val out = StringBuilder(text)
            entries.asReversed().forEach { out.replace(it.range.first,it.range.last+1,"") }
            return out.toString()
        }
        require(skeleton(before,a) == skeleton(after,b)) { "Ren'Py non-dialogue content changed" }
    }
}
