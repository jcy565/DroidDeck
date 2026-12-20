package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.util.zip.ZipInputStream

internal object UnitySetup {
    const val CONFIG = "BepInEx/config/AutoTranslatorConfig.ini"
    private val baseDirs = listOf("BepInEx/plugins/XUnity.AutoTranslator", "BepInEx/plugins/XUnity.ResourceRedirector")
    private val unsafe = Regex("anti.?cheat|battleye|easyanticheat|multiplayer|online|gameguard|denuvo|xigncode|nprotect|\\beac\\b", RegexOption.IGNORE_CASE)
    enum class Source(val title: String) { en("영어"), ja("일본어") }
    data class Plan(val game: File, val source: Source, val removing: Boolean, val google: Boolean) {
        val directories get() = if (google) baseDirs + UnityPins.GOOGLE.substringBeforeLast('/') else baseDirs
        val plugins get() = if (google) UnityPins.plugin else UnityPins.plugin - UnityPins.GOOGLE
        val config get() = "[Service]\r\nEndpoint=${if (google) "GoogleTranslateV2" else ""}\r\nFallbackEndpoint=\r\n\r\n[General]\r\nLanguage=ko\r\nFromLanguage=${source.name}\r\n"
        val files get() = listOf(CONFIG) + plugins.keys
    }

    private fun checked(root: File, path: String): File {
        var file = root
        for (name in path.split('/')) {
            require(name.isNotBlank() && name != "." && name != ".." && '\\' !in name && ':' !in name)
            file = File(file, name)
            require(!Files.isSymbolicLink(file.toPath()))
        }
        return file
    }

    private fun matches(file: File, digest: String) =
        Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS) && file.length() in 1..4_194_304 &&
            UnityRelease.sha(file.readBytes()) == digest

    private fun receipt(files: File, game: File) =
        File(files, "xunity-564-" + UnityRelease.sha(game.canonicalPath.toByteArray()))

    fun installed(root: File, files: File): Plan? {
        val record = receipt(files, root)
        if (!record.exists()) return null
        require(record.length() == 3L && !Files.isSymbolicLink(record.toPath()))
        val value = record.readText()
        require(value.last() in "01")
        return Plan(root, Source.valueOf(value.take(2)), true, value.last() == '1')
    }

    private fun verifyInstalled(plan: Plan) {
        require(matches(checked(plan.game, CONFIG), UnityRelease.sha(plan.config.toByteArray())))
        for ((path, digest) in plan.plugins) require(matches(checked(plan.game, path), digest))
        for (dir in plan.directories) {
            val names = requireNotNull(checked(plan.game, dir).list()).toSet()
            val children = plan.plugins.keys.filter { it.startsWith("$dir/") }
                .map { it.removePrefix("$dir/").substringBefore('/') }.toSet()
            require(names == children)
        }
    }

    private fun isWindows64(file: File): Boolean {
        if (!file.isFile || file.length() < 128) return false
        return java.io.RandomAccessFile(file, "r").use {
            if (it.readUnsignedShort() != 0x4d5a) return false
            it.seek(60)
            val header = Integer.reverseBytes(it.readInt())
            if (header !in 64..(it.length() - 6)) return false
            it.seek(header.toLong())
            it.readInt() == 0x50450000 && it.readUnsignedShort() == 0x6486
        }
    }

    fun review(root: File, files: File, source: Source, google: Boolean = false): Plan {
        require(root.absoluteFile == root.canonicalFile && root.isDirectory)
        val previous = installed(root, files)
        val plan = previous ?: Plan(root, source, false, google)
        if (previous != null) {
            verifyInstalled(plan)
            return plan
        }
        require(UnityToolGuide.detect(root) == UnityToolGuide(UnityToolGuide.Runtime.MONO, false))
        Files.walk(root.toPath()).use { paths ->
            var count = 0
            paths.forEach { path ->
                require(++count <= 20000 && !Files.isSymbolicLink(path) && !unsafe.containsMatchIn(path.fileName.toString()))
            }
        }
        require(isWindows64(checked(root, "UnityPlayer.dll")))
        require(isWindows64(checked(root, "MonoBleedingEdge/EmbedRuntime/mono-2.0-bdwgc.dll")))
        val data = requireNotNull(root.listFiles()).single { it.isDirectory && it.name.endsWith("_Data") }
        require(isWindows64(checked(root, data.name.removeSuffix("_Data") + ".exe")))
        for ((path, digest) in UnityPins.loader) require(matches(checked(root, path), digest))
        val log = checked(root, "BepInEx/LogOutput.log")
        require(log.isFile && log.length() in 1..1048576)
        val logText = log.readText()
        require("BepInEx 5.4.23.6" in logText && "Chainloader startup complete" in logText &&
            !Regex("(?i)\\[(error|fatal)").containsMatchIn(logText))
        require(checked(root, "BepInEx/config/BepInEx.cfg").isFile)
        require(checked(root, "BepInEx/plugins").list()?.isEmpty() == true)
        val patchers = checked(root, "BepInEx/patchers")
        require(!patchers.exists() || patchers.list()?.isEmpty() == true)
        for (path in plan.files) {
            val file = checked(root, path)
            require(!file.exists() && file.parentFile?.list()?.none { it.equals(file.name, true) } != false)
        }
        return plan
    }

    // The exact archive digest pins its central directory, entry attributes and compression methods.
    fun stage(zip: ByteArray): Map<String, ByteArray> {
        UnityRelease.MONO.verify(zip)
        val staged = linkedMapOf<String, ByteArray>()
        val seen = mutableSetOf<String>()
        var total = 0
        ZipInputStream(ByteArrayInputStream(zip)).use { stream ->
            while (true) {
                val entry = stream.nextEntry ?: break
                val name = entry.name
                require(name.startsWith("BepInEx/") && seen.size < 64 && seen.add(name.lowercase()))
                require(name.removeSuffix("/").split('/').all { it !in setOf("", ".", "..") && '\\' !in it && ':' !in it })
                val bytes = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    total += n
                    require(total <= 3_000_000 && bytes.size() + n <= 1_000_000)
                    bytes.write(buffer, 0, n)
                }
                if (name in UnityPins.plugin) {
                    val data = bytes.toByteArray()
                    require(UnityRelease.sha(data) == UnityPins.plugin.getValue(name))
                    staged[name] = data
                }
            }
        }
        require(staged.keys == UnityPins.plugin.keys)
        return staged
    }

    fun approve(root: File, files: File, plan: Plan, zip: ByteArray?, offlineConfirmed: Boolean, transferConfirmed: Boolean = false) {
        require(!plan.google || plan.removing || transferConfirmed)
        require(offlineConfirmed || plan.removing)
        val staged = if (plan.removing) emptyMap() else stage(requireNotNull(zip))
        synchronized(SessionState.startLock) {
            check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE, SessionPhase.FAILED))
            require(review(root, files, plan.source, plan.google) == plan)
            val record = receipt(files, root)
            if (plan.removing) {
                for (path in plan.files.asReversed()) Files.delete(checked(root, path).toPath())
                for (dir in plan.directories.asReversed()) Files.delete(checked(root, dir).toPath())
                Files.delete(record.toPath())
                return
            }
            val created = mutableListOf<File>()
            fun write(file: File, data: ByteArray) {
                Files.newOutputStream(file.toPath(), CREATE_NEW).use {
                    created.add(file)
                    it.write(data)
                }
            }
            try {
                for (dir in plan.directories) {
                    val file = checked(root, dir)
                    Files.createDirectory(file.toPath())
                    created.add(file)
                }
                write(checked(root, CONFIG), plan.config.toByteArray())
                for (path in plan.plugins.keys) write(checked(root, path), staged.getValue(path))
                verifyInstalled(plan)
                write(record, (plan.source.name + if (plan.google) "1" else "0").toByteArray())
            } catch (failure: Exception) {
                created.asReversed().forEach { file ->
                    try { Files.deleteIfExists(file.toPath()) } catch (e: Exception) { failure.addSuppressed(e) }
                }
                throw failure
            }
        }
    }
}
