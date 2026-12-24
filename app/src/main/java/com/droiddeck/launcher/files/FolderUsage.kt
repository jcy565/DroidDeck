package com.droiddeck.launcher.files

import java.io.File
import java.io.IOException
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes

internal object FolderUsage {
    data class Report(val files: Int, val bytes: Long, val temporaryBytes: Long,
                      val candidates: List<String>, val partial: Boolean, val inputs: List<String>,
                      val languages: List<String> = emptyList(), val engines: Set<String> = emptySet(),
                      val assets: List<String> = emptyList(), val unityAssetRoots: Set<String> = emptySet(),
                      val gettextAssets: List<String> = emptyList())

    fun inspect(root: File, limit: Int = 10000, checkActive: () -> Unit = {}): Report {
        val start = root.toPath()
        require(Files.isDirectory(start, LinkOption.NOFOLLOW_LINKS))
        var visited = 0
        var files = 0
        var bytes = 0L
        var temporary = 0L
        var partial = false
        val names = mutableMapOf<Pair<String, Long>, String>()
        val candidates = mutableListOf<String>()
        val languages = mutableListOf<String>()
        val engines = linkedSetOf<String>()
        val assets = mutableListOf<String>()
        val gettextAssets = mutableListOf<String>()
        val bundles = sortedSetOf(compareByDescending<String> {
            LanguageTable.candidate(it.substringBeforeLast('.') + ".csv")
        }.thenBy { it })
        val unityAssetRoots = mutableSetOf<String>()
        val inputs = mutableListOf<String>()
        fun next(): FileVisitResult {
            checkActive()
            if (++visited <= limit) return FileVisitResult.CONTINUE
            partial = true
            return FileVisitResult.TERMINATE
        }
        Files.walkFileTree(start, emptySet(), 32, object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes) = next()
            override fun visitFile(path: Path, attrs: BasicFileAttributes): FileVisitResult {
                val step = next()
                if (attrs.isDirectory) partial = true
                if (step == FileVisitResult.TERMINATE || !attrs.isRegularFile) return step
                val relative = start.relativize(path)
                val name = path.fileName.toString()
                val protected = relative.any { it.toString().lowercase() in setOf("save", "saves", "savegames", "userdata", "credentials", "accounts", "auth", "tokens", "profiles") }
                val dataCandidate = attrs.size() in 1L..96000L && relative.any { it.toString().lowercase() in setOf("data", "gamedata", "config", "configs", "balance", "items", "mods") } &&
                    name.substringAfterLast('.').lowercase() in setOf("ini", "cfg", "json") &&
                    listOf("token", "secret", "password", "account", "credential", "auth", "license", "save").none { it in name.lowercase() }
                val rel = relative.toString()
                // Record layout only, including files too large for the bounded parser.
                if (!protected && relative.nameCount == 2 && relative.first().toString().endsWith("_Data",true) &&
                    name.endsWith(".assets",true) && attrs.size() >= 44 && unityAssetRoots.size < 5 && GameAgent.safe(rel))
                    unityAssetRoots.add(relative.first().toString())
                if (!protected && assets.size < 5 && name.endsWith(".assets", true) &&
                    attrs.size() in 44L..ContentTransactions.maxSize.toLong() && GameAgent.safe(rel)) assets.add(rel)
                if (!protected && attrs.size() in 44L..ContentTransactions.maxSize.toLong() && UnityBundle.candidate(rel)) {
                    bundles.add(rel)
                    if (bundles.size > 4) bundles.remove(bundles.last())
                    if (unityAssetRoots.size < 5) unityAssetRoots.add(relative.first().toString())
                }
                if (!protected && GettextMo.candidate(rel) && attrs.size() in 28L..ContentTransactions.maxSize.toLong()) {
                    if (gettextAssets.size < 8) gettextAssets.add(rel) else partial = true
                }
                val language = !protected && GameAgent.safe(rel) && LanguageTable.candidate(rel)
                if (language) {
                    if (languages.size < 256) languages.add(rel) else partial = true
                }
                when {
                    name.equals("UnityPlayer.dll",true) || name == "globalgamemanagers" -> engines.add("Unity")
                    name.endsWith(".utoc",true) || rel.contains("/Content/Paks/",true) -> engines.add("Unreal")
                    name.endsWith(".pck",true) || name == "project.godot" -> engines.add("Godot")
                    name.endsWith(".rpyc",true) || name.endsWith(".rpa",true) -> engines.add("Ren’Py")
                    name in setOf("rpg_core.js","rmmz_core.js") -> engines.add("RPG Maker")
                }
                if (!protected && (language || name.endsWith(".log", true) || name.equals("GameUserSettings.ini", true) ||
                        name.equals("re7_config.ini", true) || name.equals("strings.properties", true) || dataCandidate)) {
                    if (inputs.size < 64) inputs.add(relative.toString()) else partial = true
                }
                files++
                bytes += attrs.size()
                if (name.endsWith(".tmp", true) || relative.any { it.toString().equals("cache", true) }) temporary += attrs.size()
                if (attrs.size() > 0 && candidates.size < 5) {
                    val previous = names.putIfAbsent(name to attrs.size(), relative.toString())
                    if (previous != null) candidates.add("$previous ↔ $relative")
                }
                return step
            }
            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                partial = true
                return next()
            }
            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                if (exc != null) partial = true
                return FileVisitResult.CONTINUE
            }
        })
        return Report(files, bytes, temporary, candidates, partial, inputs.sorted(), languages.sorted(), engines, bundles.toList() + assets.sorted(), unityAssetRoots, gettextAssets.sorted())
    }
}
