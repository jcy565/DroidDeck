package com.droiddeck.launcher.files

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

internal data class UnityToolGuide(val runtime: Runtime, val demoLayout: Boolean) {
    enum class Runtime(val release: UnityRelease?) {
        MONO(UnityRelease.MONO), IL2CPP(UnityRelease.IL2CPP), UNKNOWN(null)
    }

    companion object {
        const val RELEASES = "https://github.com/bbepis/XUnity.AutoTranslator/releases"
        const val GUIDE = "https://github.com/bbepis/XUnity.AutoTranslator#bepinex-plugin"

        fun detect(root: File): UnityToolGuide? {
            if (!Files.isDirectory(root.toPath(), NOFOLLOW_LINKS)) return null
            fun present(relative: String): Boolean {
                var file = root
                for (part in relative.split('/')) {
                    file = File(file, part)
                    if (Files.isSymbolicLink(file.toPath())) return false
                }
                return Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS) && file.length() > 0
            }
            val player = present("UnityPlayer.dll")
            val unknown = UnityToolGuide(Runtime.UNKNOWN, false)
            val dirs = Files.newDirectoryStream(root.toPath()).use { entries ->
                val paths = entries.asSequence().take(1025).toList()
                if (paths.size > 1024) return if (player) unknown else null
                paths.filter { Files.isDirectory(it, NOFOLLOW_LINKS) }.map { it.fileName.toString() }
                    .filter { it.endsWith("_Data", true) && GameAgent.safe(it) }
            }
            if (!player && dirs.none { present("$it/globalgamemanagers") }) return null
            val data = dirs.singleOrNull() ?: return unknown
            val demo = Regex("(?i)(^|[ ._-])demo([ ._-]|$)").containsMatchIn(data)
            val managed = present("$data/Managed/Assembly-CSharp.dll")
            val mono = present("MonoBleedingEdge/EmbedRuntime/mono-2.0-bdwgc.dll")
            val native = present("GameAssembly.dll")
            val metadata = present("$data/il2cpp_data/Metadata/global-metadata.dat")
            val runtime = when {
                !player -> Runtime.UNKNOWN
                managed && mono && !native && !metadata -> Runtime.MONO
                native && metadata && !managed && !mono -> Runtime.IL2CPP
                else -> Runtime.UNKNOWN
            }
            return UnityToolGuide(runtime, demo)
        }
    }
}
