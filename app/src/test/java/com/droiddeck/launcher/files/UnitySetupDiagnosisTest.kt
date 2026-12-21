package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UnitySetupDiagnosisTest {
    @get:Rule val temp = TemporaryFolder()

    private fun game(vararg paths: String): File = temp.newFolder().canonicalFile.also { root ->
        paths.forEach { path -> root.resolve(path).apply { parentFile!!.mkdirs(); writeText("fixture") } }
    }

    private fun blocked(root: File): UnitySetup.BlockReason {
        val before = root.walk().filter { it.isFile }.map { it.relativeTo(root).path to it.readText() }.toList()
        val attempt = runCatching { UnitySetup.review(root, temp.newFolder(), UnitySetup.Source.en) }
        val reason = (attempt.exceptionOrNull() as? UnitySetup.Blocked)?.reason
        assertNotNull(reason)
        assertEquals(before, root.walk().filter { it.isFile }.map { it.relativeTo(root).path to it.readText() }.toList())
        return checkNotNull(reason)
    }

    @Test fun diagnosesIl2cppWithoutWritingOrFallingBackToMono() {
        val root = game("UnityPlayer.dll", "GameAssembly.dll", "Example_Data/il2cpp_data/Metadata/global-metadata.dat")
        assertEquals(UnitySetup.BlockReason.IL2CPP, blocked(root))
    }

    @Test fun preservesOnlineProtectionAndLabelsInvalidBinarySeparately() {
        val files = arrayOf("UnityPlayer.dll", "MonoBleedingEdge/EmbedRuntime/mono-2.0-bdwgc.dll",
            "Example_Data/Managed/Assembly-CSharp.dll")
        assertEquals(UnitySetup.BlockReason.BINARY, blocked(game(*files)))
        assertEquals(UnitySetup.BlockReason.ONLINE, blocked(game(*files, "EasyAntiCheat/marker.txt")))
    }
}
