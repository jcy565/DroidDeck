package com.droiddeck.launcher.files

internal object LanguageTable {
    private val xml = Regex("""<string name="([A-Za-z0-9_.-]{1,256})">([^<>&\r\n]{1,4096})</string>""")
    private val csv = Regex("""([A-Za-z0-9_.-]{1,256}),([^,"\r\n]{1,4096})""")

    private val tsv = Regex("""([A-Za-z0-9_.-]{1,256})\t([^\t"\r\n]{1,4096})""")

    fun parse(path: String, text: String): List<KoreanProperties.Entry> {
        val ext = path.substringAfterLast('.').lowercase()
        if (ext == "properties") return KoreanProperties.parse(text)
        if (ext == "rpy") return RenpyLanguage.parse(path, text)
        if (ext == "json") return NestedLanguageJson.parse(text, RpgMakerLanguage.kind(path))
        require(text.length in 1..262144)
        val pattern = when (ext) {
            "xml" -> xml
            "csv" -> csv
            "tsv" -> tsv
            else -> error("언어 파일 형식 미지원")
        }
        val rows = mutableListOf<KoreanProperties.Entry>()
        val seen = hashSetOf<String>()
        var pos = 0
        for (m in pattern.findAll(text)) {
            val gap = text.substring(pos, m.range.first)
            require(when (ext) {
                "xml" -> gap.trim() == if (rows.isEmpty()) "<resources>" else ""
                else -> if (rows.isEmpty()) gap in if (ext == "tsv") setOf("", "key\tvalue\n", "key\tvalue\r\n") else setOf("", "key,value\n", "key,value\r\n")
                    else gap == "\n" || gap == "\r\n"
            }) { "단순 문자열 표만 지원합니다." }
            val key = m.groupValues[1]
            val value = requireNotNull(m.groups[2])
            require(seen.add(key) && rows.size < 2048 && value.value.trim() == value.value)
            require(value.value.none { it.isISOControl() || it == '\\' })
            rows.add(KoreanProperties.Entry(key, value.value, value.range))
            pos = m.range.last + 1
        }
        require(rows.isNotEmpty())
        require(text.substring(pos).trim() == when (ext) { "xml" -> "</resources>"; else -> "" })
        return rows
    }

    fun render(text: String, project: KoreanProperties.Project): String {
        val entries = parse(project.path, text)
        val output = StringBuilder(text)
        val expected = entries.associate { entry ->
            val row = project.rows[entry.key]?.takeIf { it.fingerprint == KoreanProperties.digest(entry.source) }
            val replacement = row?.value ?: entry.source
            if (row != null) {
                KoreanProperties.validate(entry.source, replacement)
                if (project.path.endsWith(".rpy", true)) RenpyLanguage.validateValue(replacement)
                if (project.path.endsWith(".csv", true) || project.path.endsWith(".tsv", true)) require(replacement.first() !in "=+-@")
                if (project.path.endsWith(".json", true)) require(replacement.none { it == '"' })
            }
            entry.key to replacement
        }
        for (entry in entries.asReversed()) {
            if (project.rows[entry.key]?.fingerprint == KoreanProperties.digest(entry.source))
                output.replace(entry.range.first, entry.range.last + 1, expected.getValue(entry.key))
            require(output.length <= 262144)
        }
        val rendered = output.toString()
        require(parse(project.path, rendered).map { it.key to it.source } == expected.toList())
        if (project.path.endsWith(".rpy", true)) RenpyLanguage.validateRewrite(project.path, text, rendered)
        return rendered
    }
}
