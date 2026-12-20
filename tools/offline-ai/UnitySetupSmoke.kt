package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.SessionState
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile

/** Host-only integration check. Arguments are the official loader, Mono and IL2CPP ZIPs. */
fun main(args: Array<String>) {
    val loader = File(args[0])
    check(UnityRelease.sha(loader.readBytes()) == "6c57a714a892efb4e9e1fef63d608a3391f30ec984031c465404e4ee381a0755")
    val mono = File(args[1]).readBytes()
    UnityRelease.MONO.verify(mono)
    UnityRelease.IL2CPP.verify(File(args[2]).readBytes())
    val temp = Files.createTempDirectory("unity-setup").toFile()
    try {
        val root = temp.resolve("Example").apply { mkdir() }
        val files = temp.resolve("private").apply { mkdir() }
        fun put(path: String, bytes: ByteArray) = root.resolve(path).apply { parentFile!!.mkdirs(); writeBytes(bytes) }
        fun snapshot() = root.walk().associate {
            it.relativeTo(root).path to if (it.isDirectory) "dir" else UnityRelease.sha(it.readBytes())
        }
        fun reject(action: () -> Unit) = check(runCatching(action).isFailure)
        val header = ByteArray(128)
        header[0] = 77; header[1] = 90; header[60] = 64
        header[64] = 80; header[65] = 69; header[68] = 100; header[69] = -122
        listOf("Example.exe", "Example_Data/Managed/Assembly-CSharp.dll", "UnityPlayer.dll",
            "MonoBleedingEdge/EmbedRuntime/mono-2.0-bdwgc.dll").forEach { put(it, header) }
        val setup = UnitySetup
        val source = UnitySetup.Source.en
        reject { setup.review(root, files, source) }
        ZipFile(loader).use { zip ->
            for (path in UnityPins.loader.keys) put(path, zip.getInputStream(zip.getEntry(path)).use { it.readBytes() })
        }
        root.resolve("BepInEx/plugins").mkdir()
        put("BepInEx/config/BepInEx.cfg", "fixture".toByteArray())
        put("BepInEx/LogOutput.log", "BepInEx 5.4.23.6\nChainloader startup complete".toByteArray())
        val original = snapshot()
        val bad = mono.clone().apply { this[100] = (this[100].toInt() xor 1).toByte() }
        reject { setup.stage(bad) }
        val marker = put("EasyAntiCheat.dll", header)
        reject { setup.review(root, files, source) }
        check(marker.delete())
        val link = Files.createSymbolicLink(root.resolve("linked").toPath(), files.toPath())
        reject { setup.review(root, files, source) }
        Files.delete(link)
        for (google in listOf(false, true)) {
            val plan = setup.review(root, files, source, google)
            check(snapshot() == original)
            reject { setup.approve(root, files, plan, mono, false, google) }
            if (google) reject { setup.approve(root, files, plan, mono, true, false) }
            val conflict = put(UnitySetup.CONFIG, "keep".toByteArray())
            reject { setup.approve(root, files, plan, mono, true, google) }
            check(conflict.readText() == "keep" && conflict.delete())
            SessionState.running = true
            try { reject { setup.approve(root, files, plan, mono, true, google) } }
            finally { SessionState.running = false }
            check(snapshot() == original)
            setup.approve(root, files, plan, mono, true, google)
            check(root.resolve(UnityPins.GOOGLE).exists() == google)
            val config = root.resolve(UnitySetup.CONFIG)
            check(config.readText() == plan.config)
            val remove = setup.review(root, files, source)
            check(remove.removing && remove.google == google)
            config.appendText("changed")
            reject { setup.approve(root, files, remove, null, false) }
            config.writeText(plan.config)
            setup.approve(root, files, remove, null, false)
            check(snapshot() == original)
            println("PASS google=$google installed=${plan.files.size} restored=true")
        }
    } finally { temp.deleteRecursively() }
}
