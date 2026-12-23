package com.droiddeck.launcher.files

/** OpenTTD 14.1 portable Windows config. Only two reversible, matched windowed presets. */
internal object OpenTtdConfig {
    const val FILE = "openttd.cfg"
    enum class Mode(val width: Int, val height: Int, val rate: Int) {
        LIGHT(1280,720,30), FULL(1920,1080,60);
        val size get() = "$width,$height"
        val label get() = "${width}×$height"
        fun other() = if (this == LIGHT) FULL else LIGHT
    }

    private val section = Regex("""\[([a-zA-Z0-9_.-]+)]""")
    private val key = Regex("""([a-zA-Z0-9_.-]+)[ \t]*=[ \t]*(.*)""")
    private val required = mapOf("version_string" to "version", "fullscreen" to "misc",
        "video_vsync" to "misc", "resolution" to "misc", "refresh_rate" to "gui")

    class Window(val mode: Mode, private val raw: String, private val size: IntRange, private val rate: IntRange) {
        fun render(target: Mode): String {
            val out = StringBuilder(raw)
            for ((range,value) in listOf(size to target.size, rate to target.rate.toString()).sortedByDescending { it.first.first }) {
                out.replace(range.first,range.last+1,value)
            }
            return out.toString()
        }
    }

    fun parse(raw: String): Window {
        require(raw.length in 1..262144 && raw.none { it.isISOControl() && it !in "\r\n\t" })
        var group = ""
        val groups = mutableSetOf<String>()
        val values = mutableMapOf<String,IntRange>()
        var at = 0
        for (record in raw.split('\n')) {
            val start = at
            at += record.length + 1
            val line = if (at <= raw.length) record.removeSuffix("\r") else record
            require(record.toByteArray().size <= 1021 && '\r' !in line)
            val stripped = line.trim(' ','\t')
            if (stripped.isEmpty() || stripped.first() in "#;") continue
            if (stripped.startsWith('[')) {
                group = requireNotNull(section.matchEntire(stripped)).groupValues[1]
                require(groups.add(group.lowercase()))
                continue
            }
            require(group.isNotEmpty())
            if (group !in required.values && group != "patches") continue
            val match = requireNotNull(key.matchEntire(stripped))
            val name = match.groupValues[1]
            val expected = required[name.lowercase()] ?: continue
            require(group == expected && name == name.lowercase() && name !in values)
            val range = requireNotNull(match.groups[2]).range
            val offset = start + line.indexOf(stripped)
            values[name] = (offset+range.first)..(offset+range.last)
        }
        fun value(name: String) = raw.substring(requireNotNull(values[name]))
        require(value("version_string") == "14.1" && value("fullscreen") == "false" && value("video_vsync") == "false")
        val mode = Mode.entries.single { it.size == value("resolution") && it.rate.toString() == value("refresh_rate") }
        return Window(mode, raw, values.getValue("resolution"), values.getValue("refresh_rate"))
    }
}
