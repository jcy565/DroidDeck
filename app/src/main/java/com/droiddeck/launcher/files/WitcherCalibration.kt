package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.attribute.BasicFileAttributes

/** Manual evidence only. A Steam build number does not identify a renderer or marketing version. */
internal object WitcherCalibration {
    const val APP = 292030
    private const val LIMIT = 262144
    private val fields = mapOf(
        "Rendering" to setOf("GrassDensity", "TextureMemoryBudget", "TextureMipBias", "CascadeShadowDistanceScale0"),
        "Rendering/SpeedTree" to setOf("FoliageDistanceScale", "GrassDistanceScale")
    )
    private val numeric = Regex("""-?[0-9]{1,7}(?:\.[0-9]{1,8})?""")
    private val heading = Regex("^\"[^\"]+\"$")
    private val pair = Regex("""^"([^"]+)"\s+"([^"]*)"$""")
    data class Location(val root: File, val prefix: File?, val libraries: List<File>, val compat: List<File>)
    data class Snapshot(val identity: String, val build: String, val modified: Long, val values: Map<String,String>)
    private var baseline: Snapshot? = null

    private fun children(dir: File): List<File> {
        require(dir.absoluteFile == dir.canonicalFile && Files.isDirectory(dir.toPath(),NOFOLLOW_LINKS))
        return Files.newDirectoryStream(dir.toPath()).use { stream ->
            stream.asSequence().take(513).map { it.toFile() }.toList().also { require(it.size <= 512) }
        }
    }

    private fun child(parent: File, name: String): File {
        val file = children(parent).single { it.name.equals(name,true) }
        require(file.name == name && !Files.isSymbolicLink(file.toPath()))
        return file
    }

    private fun attributes(file: File) =
        Files.readAttributes(file.toPath(),BasicFileAttributes::class.java,NOFOLLOW_LINKS)

    private fun read(file: File): Pair<String,Long> {
        val before = attributes(file)
        require(before.isRegularFile && before.size() in 1L..LIMIT.toLong() && file.absoluteFile == file.canonicalFile)
        val bytes = ByteArray(before.size().toInt())
        Files.newInputStream(file.toPath(),NOFOLLOW_LINKS).use {
            java.io.DataInputStream(it).readFully(bytes)
            require(it.read() == -1)
        }
        val after = attributes(file)
        require(before.fileKey() == after.fileKey() && before.size() == after.size() &&
            before.lastModifiedTime() == after.lastModifiedTime())
        val text = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
        require('\u0000' !in text)
        return text to after.lastModifiedTime().toMillis()
    }

    // Steam's line-oriented AppState subset. Nested depot values cannot supply identity.
    private fun build(manifest: File, root: File): String {
        val lines = read(manifest).first.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        require(lines.take(2) == listOf("\"AppState\"","{") && lines.last() == "}")
        val values = mutableMapOf<String,String>()
        var depth = 1
        var block = false
        for (line in lines.drop(2).dropLast(1)) {
            require(line.length <= 4096)
            when {
                block -> { require(line == "{" && depth < 12); depth++; block = false }
                line == "}" -> { require(depth > 1); depth-- }
                heading.matches(line) -> block = true
                else -> {
                    val (key,value) = requireNotNull(pair.matchEntire(line)).destructured
                    val name = key.lowercase()
                    if (depth == 1 && name in setOf("appid","installdir","stateflags","buildid"))
                        require(values.put(name,value) == null)
                }
            }
        }
        require(!block && depth == 1 && values["appid"] == APP.toString() && values["stateflags"] == "4")
        require(values["installdir"] == root.name)
        return requireNotNull(values["buildid"]).also { require(it.matches(Regex("[1-9][0-9]{0,11}"))) }
    }

    private fun parse(text: String): Map<String,String> {
        var section = ""
        val seen = mutableSetOf<String>()
        val result = sortedMapOf<String,String>()
        for (raw in text.lineSequence()) {
            require(raw.length <= 4096)
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith(';') || line.startsWith('#')) continue
            if (line.startsWith('[')) {
                require(line.endsWith(']'))
                section = line.drop(1).dropLast(1)
                fields.keys.firstOrNull { it.equals(section.trim(),true) }?.let {
                    require(it == section && seen.add(it))
                }
                continue
            }
            val keys = fields[section] ?: continue
            val key = line.substringBefore('=').trim()
            val field = keys.firstOrNull { it.equals(key,true) } ?: continue
            val value = line.substringAfter('=').trim()
            require(field == key && numeric.matches(value) && result.put(field,value) == null)
        }
        require(result.isNotEmpty())
        return result
    }

    private class Unsupported(val reason: String) : Exception()

    private fun settings(prefix: File): File {
        val users = child(child(prefix,"drive_c"),"users")
        // Inspect names only. Never descend into another Windows profile.
        val profiles = children(users)
        if (profiles.any { it.name !in setOf("steamuser","Public") ||
                !Files.isDirectory(it.toPath(),NOFOLLOW_LINKS) } || profiles.none { it.name == "steamuser" })
            throw Unsupported("Proton에서 steamuser 단일 사용자 프로필을 확인할 수 없어요.")
        val documents = child(child(users,"steamuser"),"Documents")
        val folder = child(documents,"The Witcher 3")
        val candidates = children(folder).filter { it.name.endsWith(".settings",true) }
        if (candidates.any { it.name.equals("dx12user.settings",true) })
            throw Unsupported("dx12user.settings 후보가 있어요. DX11·DX12 중 실제로 사용한 설정을 확인할 수 없어 비교를 중단했어요.")
        if (candidates.size != 1 || candidates.single().name != "user.settings")
            throw Unsupported("단일 user.settings를 확인할 수 없어요. 다른 설정 파일을 대신 읽지 않아요.")
        return child(folder,"user.settings")
    }

    private fun snapshot(loc: Location): Snapshot {
        val root = loc.root.absoluteFile
        val prefix = requireNotNull(loc.prefix).absoluteFile
        require(root == root.canonicalFile && root.isDirectory && prefix == prefix.canonicalFile)
        val apps = requireNotNull(root.parentFile?.parentFile)
        require(apps.name == "steamapps" && root.parentFile.name == "common")
        require(loc.libraries.size in 1..32 && loc.compat.size in 1..32)
        val manifests = loc.libraries.map { File(it,"steamapps") }.filterNot {
            Files.notExists(it.toPath(),NOFOLLOW_LINKS)
        }.flatMap { children(it).filter { f -> f.name.equals("appmanifest_292030.acf",true) } }
        val manifest = manifests.single()
        require(manifest == File(apps,"appmanifest_292030.acf"))
        val buildNumber = build(manifest,root)
        val roots = (loc.compat + loc.libraries.map { File(it,"steamapps/compatdata") }).distinct()
        val data = roots.filterNot { Files.notExists(it.toPath(),NOFOLLOW_LINKS) }
            .flatMap { children(it).filter { f -> f.name == APP.toString() } }.single()
        require(data.parentFile in loc.compat)
        require(data.parentFile.name == "compatdata" && child(data,"pfx") == prefix)
        val file = settings(prefix)
        val folder = requireNotNull(file.parentFile)
        val (text,modified) = read(file)
        require(modified in 1..System.currentTimeMillis())
        require(build(manifest,root) == buildNumber)
        val id = listOf(root,prefix,folder).joinToString("\u0000") { it.path + ":" + attributes(it).fileKey() }
        return Snapshot(KoreanProperties.digest(id),buildNumber,modified,parse(text))
    }

    @Synchronized
    fun clear() { baseline = null }

    @Synchronized
    fun review(appId: Int?, compare: Boolean, resolve: () -> Location): String =
        synchronized(SessionState.startLock) {
            if (appId != APP || SessionState.running || SessionState.phase !in setOf(SessionPhase.IDLE,SessionPhase.FAILED))
                return "위쳐 3을 선택하고 게임 세션을 종료하세요."
            val current = try { snapshot(resolve()) } catch (failure: Exception) {
                baseline = null
                val reason = (failure as? Unsupported)?.reason ?: "설치·빌드·Proton 경로 또는 설정 내용을 확인할 수 없어요."
                return "$reason 수동 검증 자료가 필요해요. 비교 기준을 다시 읽으세요."
            }
            val previous = baseline
            if (compare) {
                if (previous == null || previous.identity != current.identity || previous.build != current.build ||
                    previous.values.keys != current.values.keys) {
                    baseline = null
                    return "기준과 설치·빌드·항목이 다르거나 기준이 없어요. 기준을 다시 읽으세요."
                }
                if (current.modified <= previous.modified) return "기준보다 새로 저장된 설정을 확인할 수 없어요."
            } else baseline = current
            val rows = current.values.map { (key,value) ->
                if (compare) "$key  ${previous!!.values.getValue(key)} → $value" else "$key  $value"
            }
            val count = current.values.count { (key,value) -> previous?.values?.get(key) != value }
            "Steam 빌드 ${current.build} · " + (if (compare) "변경 ${count}개" else "기준 ${rows.size}개") +
                "\n" + rows.joinToString("\n")
        }
}
