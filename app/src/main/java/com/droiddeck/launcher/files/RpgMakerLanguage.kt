package com.droiddeck.launcher.files

/** Conservative RPG Maker MV/MZ database profile; never translate scripts or asset identifiers. */
internal object RpgMakerLanguage {
    private val tables = setOf("actors","classes","skills","items","weapons","armors","enemies","states",
        "commonevents","troops","system","mapinfos")
    private val map = Regex("map[0-9]{3,6}")
    private val fields = mapOf(
        "actors" to setOf("name","nickname","profile"),
        "classes" to setOf("name"),
        "skills" to setOf("name","description","message1","message2"),
        "items" to setOf("name","description"),
        "weapons" to setOf("name","description"),
        "armors" to setOf("name","description"),
        "enemies" to setOf("name"),
        "states" to setOf("name","message1","message2","message3","message4")
    )
    fun kind(path: String): String? {
        val parts = path.lowercase(java.util.Locale.ROOT).split('/')
        if (parts.size < 2 || parts[parts.lastIndex - 1] != "data") return null
        val name = parts.last()
        if (!name.endsWith(".json")) return null
        val stem = name.removeSuffix(".json")
        return stem.takeIf { it in tables || map.matches(it) }
    }
    fun candidate(kind: String, path: List<String>): Boolean {
        if (kind in fields) return path.size == 2 && path[0].startsWith("i:") &&
            path[1].removePrefix("k:") in fields.getValue(kind)
        if (kind == "mapinfos") return path.size == 2 && path[0].startsWith("i:") && path[1] == "k:name"
        if (kind == "system") return path == listOf("k:gameTitle") ||
            (path.size >= 2 && path.first() == "k:terms" &&
                path.getOrNull(1) in setOf("k:basic","k:commands","k:params","k:messages") &&
                path.size == 3)
        if (map.matches(kind) && path == listOf("k:displayName")) return true
        if (kind !in setOf("commonevents","troops") && !map.matches(kind)) return false
        val i = path.indexOfLast { it == "k:parameters" }
        return i >= 2 && path[i-2] == "k:list" && path[i-1].startsWith("i:") &&
            path.size in (i+2)..(i+3) && path.drop(i+1).all { it.startsWith("i:") }
    }
    fun allowed(kind: String, path: List<String>, codes: Map<List<String>,Int>): Boolean {
        if (!candidate(kind,path)) return false
        val i = path.indexOfLast { it == "k:parameters" }
        if (i < 0) return true
        val suffix = path.drop(i+1)
        return when (codes[path.take(i)]) {
            401,405 -> suffix == listOf("i:0") // message and scrolling text continuation
            101 -> suffix == listOf("i:4") // MZ speaker name, not face asset
            102 -> suffix.size == 2 && suffix[0] == "i:0" // choice labels
            402 -> false // choice branch label is not displayed; kept unchanged
            320,324,325 -> suffix == listOf("i:1") // actor name/nickname/profile
            else -> false // scripts, comments, plugin commands, filenames, etc.
        }
    }
}
