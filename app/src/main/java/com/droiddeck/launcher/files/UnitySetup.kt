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
    data class Plan(val game: File, val source: Source, val removing: Boolean, val google: Boolean,
                    val clean: Boolean = false, val recovering: Boolean = false, val identity: String = "") {
        val directories get() = (if (clean) listOf("BepInEx", "BepInEx/core", "BepInEx/config", "BepInEx/plugins")
            else emptyList()) + baseDirs + (if (google) listOf(UnityPins.GOOGLE.substringBeforeLast('/')) else emptyList())
        val plugins get() = if (google) UnityPins.plugin else UnityPins.plugin - UnityPins.GOOGLE
        val config get() = "[Service]\r\nEndpoint=${if (google) "GoogleTranslateV2" else ""}\r\nFallbackEndpoint=\r\n\r\n[General]\r\nLanguage=ko\r\nFromLanguage=${source.name}\r\n"
        val hashes get() = mapOf(CONFIG to UnityRelease.sha(config.toByteArray())) + plugins +
            (if (clean) UnityPins.distribution else emptyMap())
        val files get() = hashes.keys.sortedBy { it == "winhttp.dll" }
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
        val final = receipt(files, root)
        val pending = File(final.path + ".pending")
        val record = if (pending.exists()) pending else final
        if (!record.exists()) return null
        require(record.length() in 3L..4L && !Files.isSymbolicLink(record.toPath()))
        val value = record.readText()
        require(value.matches(Regex("(en|ja)[01]L?")))
        return Plan(root, Source.valueOf(value.take(2)), true, value[2] == '1', value.endsWith("L"), record == pending)
    }

    private fun verifyInstalled(plan: Plan) {
        for ((path, hash) in plan.hashes) {
            val file = checked(plan.game, path)
            if (plan.recovering && !file.exists()) continue
            require(matches(file, hash))
        }
        for (dir in plan.directories) {
            val folder = checked(plan.game, dir)
            if (plan.recovering && !folder.exists()) continue
            val expected = (plan.directories + plan.files).filter { it.substringBeforeLast('/', "") == dir }
                .map { it.substringAfterLast('/') }.toSet()
            val generated = if (!plan.removing || !plan.clean) emptySet() else when (dir) {
                "BepInEx" -> setOf("LogOutput.log", "cache", "Translation", "patchers")
                "BepInEx/config" -> setOf("BepInEx.cfg")
                else -> emptySet()
            }
            val actual = requireNotNull(folder.list()).toSet() - generated
            require(if (plan.recovering) expected.containsAll(actual) else actual == expected)
        }
    }

    private fun validImage(file: File, managed: Boolean = false): Boolean {
        if (!file.isFile || file.length() < 128) return false
        return java.io.RandomAccessFile(file, "r").use {
            if (it.readUnsignedShort() != 0x4d5a) return false
            it.seek(60)
            val header = Integer.reverseBytes(it.readInt())
            if (header !in 64..(it.length() - 264)) return false
            it.seek(header.toLong())
            if (it.readInt() != 0x50450000) return false
            val machine = it.readUnsignedShort()
            it.seek(header + 24L)
            val magic = it.readUnsignedShort()
            val x64 = machine == 0x6486 && magic == 0x0b02
            if (!managed) return x64
            if (!x64 && !(machine == 0x4c01 && magic == 0x0b01)) return false
            it.seek(header + 24L + (if (x64) 112 else 96) + 14 * 8)
            it.readInt() != 0 && Integer.reverseBytes(it.readInt()) >= 72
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
        require(validImage(checked(root, "UnityPlayer.dll")))
        require(validImage(checked(root, "MonoBleedingEdge/EmbedRuntime/mono-2.0-bdwgc.dll")))
        val data = requireNotNull(root.listFiles()).single { it.isDirectory && it.name.endsWith("_Data") }
        val exe = checked(root, data.name.removeSuffix("_Data") + ".exe")
        val assembly = checked(root, data.name + "/Managed/Assembly-CSharp.dll")
        require(validImage(exe) && validImage(assembly, managed = true))
        val identity = listOf(exe, assembly, checked(root, "UnityPlayer.dll"),
            checked(root, "MonoBleedingEdge/EmbedRuntime/mono-2.0-bdwgc.dll")).joinToString("|") {
            "${it.name}:${it.length()}:${it.lastModified()}"
        }
        val names = requireNotNull(root.list()).map { it.lowercase(java.util.Locale.ROOT) }.toSet()
        if ("bepinex" !in names) {
            val reserved = UnityPins.distribution.keys.map { it.substringBefore('/').lowercase(java.util.Locale.ROOT) } +
                listOf("version.dll", "dinput8.dll", "dxgi.dll", "doorstop_libs", "melonloader", "mods", "plugins")
            require(reserved.none { it in names })
            require(names.count { it.endsWith(".exe") } == 1)
            return plan.copy(clean = true, identity = identity)
        }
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
        return plan.copy(identity = identity)
    }

    // The exact archive digest pins its central directory, entry attributes and compression methods.
    fun stage(zip: ByteArray, loader: Boolean = false): Map<String, ByteArray> {
        val pins = if (loader) UnityPins.distribution else UnityPins.plugin
        (if (loader) UnityRelease.LOADER else UnityRelease.MONO).verify(zip)
        val staged = linkedMapOf<String, ByteArray>()
        val seen = mutableSetOf<String>()
        var total = 0
        ZipInputStream(ByteArrayInputStream(zip)).use { stream ->
            while (true) {
                val entry = stream.nextEntry ?: break
                val name = entry.name
                require((if (loader) name in pins else name.startsWith("BepInEx/")) && seen.size < 64 && seen.add(name.lowercase()))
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
                if (name in pins) {
                    val data = bytes.toByteArray()
                    require(UnityRelease.sha(data) == pins.getValue(name))
                    staged[name] = data
                }
            }
        }
        require(staged.keys == pins.keys)
        return staged
    }

    fun execute(root: File, files: File, plan: Plan, cached: ByteArray?, offlineConfirmed: Boolean,
                transferConfirmed: Boolean, checkActive: () -> Unit, download: (UnityRelease) -> ByteArray) {
        require(plan.removing || (offlineConfirmed && (!plan.google || transferConfirmed)))
        checkActive()
        check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE, SessionPhase.FAILED))
        require(review(root, files, plan.source, plan.google) == plan)
        val plugin = if (plan.removing) null else cached ?: download(UnityRelease.MONO)
        checkActive()
        val loader = if (plan.clean && !plan.removing) download(UnityRelease.LOADER) else null
        checkActive()
        approve(root, files, plan, plugin, offlineConfirmed, transferConfirmed, loader)
    }

    fun approve(root: File, files: File, plan: Plan, zip: ByteArray?, offlineConfirmed: Boolean, transferConfirmed: Boolean = false,
                loaderZip: ByteArray? = null) {
        require(!plan.google || plan.removing || transferConfirmed)
        require(offlineConfirmed || plan.removing)
        val staged = if (plan.removing) emptyMap() else stage(requireNotNull(zip)) +
            (if (plan.clean) stage(requireNotNull(loaderZip), loader = true) else emptyMap())
        synchronized(SessionState.startLock) {
            check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE, SessionPhase.FAILED))
            require(review(root, files, plan.source, plan.google) == plan)
            val record = receipt(files, root)
            val pending = File(record.path + ".pending")
            if (plan.removing) {
                if (!plan.recovering) Files.move(record.toPath(), pending.toPath())
                for (path in plan.files.asReversed()) {
                    val file = checked(root, path)
                    if (file.exists()) {
                        require(matches(file, plan.hashes.getValue(path)))
                        Files.delete(file.toPath())
                    }
                }
                for (dir in plan.directories.asReversed()) {
                    val folder = checked(root, dir)
                    if (folder.list()?.isEmpty() == true) Files.delete(folder.toPath())
                }
                Files.delete(pending.toPath())
                return
            }
            val created = mutableListOf<File>()
            fun write(file: File, data: ByteArray) {
                Files.newOutputStream(file.toPath(), CREATE_NEW).use {
                    created.add(file)
                    it.write(data)
                }
            }
            val value = plan.source.name + (if (plan.google) "1" else "0") + (if (plan.clean) "L" else "")
            Files.newOutputStream(pending.toPath(), CREATE_NEW).use { it.write(value.toByteArray()) }
            try {
                for (dir in plan.directories) {
                    val file = checked(root, dir)
                    Files.createDirectory(file.toPath())
                    created.add(file)
                }
                for (path in plan.files) {
                    val data = if (path == CONFIG) plan.config.toByteArray() else staged.getValue(path)
                    write(checked(root, path), data)
                }
                verifyInstalled(plan)
                Files.move(pending.toPath(), record.toPath())
            } catch (failure: Exception) {
                created.asReversed().forEach { file ->
                    try { Files.deleteIfExists(file.toPath()) } catch (e: Exception) { failure.addSuppressed(e) }
                }
                if (failure.suppressed.isEmpty()) Files.deleteIfExists(pending.toPath())
                throw failure
            }
        }
    }
}
