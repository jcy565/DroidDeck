package com.droiddeck.launcher.files

import java.io.File
import java.net.URL
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UnityFallbackTest {
    @get:Rule val temp = TemporaryFolder()
    private fun File.marker(path: String) = resolve(path).apply { parentFile!!.mkdirs(); writeText("fixture") }
    private fun tools(root: File) = KoreanBuild.scan(root, "") {}.tools

    @Test fun offlineTablesAndExistingKoreanAlwaysWin() {
        val root = temp.newFolder("game")
        root.marker("UnityPlayer.dll")
        root.marker("Test_Data/Managed/Assembly-CSharp.dll")
        root.marker("MonoBleedingEdge/EmbedRuntime/mono-2.0-bdwgc.dll")
        assertEquals(UnityRelease.MONO, tools(root)?.runtime?.release)
        val file = root.marker("en.properties").apply { writeText("x=Find {name}") }
        assertNull(tools(root))
        val result = KoreanBuild.draft(root, temp.newFolder("work"), file.name, {}, {}) { error("offline") }
        assertEquals(0, result.ready)
        assertNull(tools(root))
        file.writeText("x=찾기 {name}")
        assertNull(tools(root))
        assertTrue(runCatching { UnitySetup.review(root, temp.newFolder("app"), UnitySetup.Source.en) }.isFailure)
    }

    @Test fun unknownMixedAndDemoStayConservative() {
        val root = temp.newFolder("unknown")
        root.marker("game.bin")
        assertNull(tools(root))
        root.marker("UnityPlayer.dll")
        assertEquals(UnityToolGuide.Runtime.UNKNOWN, tools(root)?.runtime)
        root.marker("GameAssembly.dll")
        assertNull(tools(root)?.runtime?.release)
        root.marker("Game Demo_Data/il2cpp_data/Metadata/global-metadata.dat")
        val guide = requireNotNull(tools(root))
        assertTrue(guide.demoLayout)
        assertEquals(UnityRelease.IL2CPP, guide.runtime.release)
        root.marker("Game Demo_Data/Managed/Assembly-CSharp.dll")
        assertNull(tools(root)?.runtime?.release)
        root.marker("project.godot")
        assertNull(tools(root))
    }

    @Test fun catalogIsPinnedAndDownloadsAreVerified() {
        assertEquals(1, HanpaTools.VERSION)
        assertEquals(listOf("https://github.com/bbepis/XUnity.AutoTranslator/releases",
            "https://github.com/bbepis/XUnity.AutoTranslator#bepinex-plugin",
            "https://docs.bepinex.dev/articles/user_guide/installation/index.html"), HanpaTools.Link.values().map { it.url })
        assertEquals("https://github.com/BepInEx/BepInEx/releases/download/v5.4.23.6/BepInEx_win_x64_5.4.23.6.zip",
            UnityRelease.LOADER.url)
        assertEquals(22, UnityPins.distribution.size)
        val prefix = "https://github.com/bbepis/XUnity.AutoTranslator/releases/download/v5.6.4/"
        assertEquals(prefix + "XUnity.AutoTranslator-BepInEx-5.6.4.zip", UnityRelease.MONO.url)
        assertEquals(prefix + "XUnity.AutoTranslator-BepInEx-IL2CPP-5.6.4.zip", UnityRelease.IL2CPP.url)
        assertTrue(UnityRelease.trustedRedirect(URL("https://release-assets.githubusercontent.com/asset")))
        for (url in listOf("http://objects.githubusercontent.com/file", "https://release-assets.githubusercontent.com.invalid/file",
                "https://user@objects.githubusercontent.com/file", "https://objects.githubusercontent.com:8443/file"))
            assertFalse(UnityRelease.trustedRedirect(URL(url)))
        for (release in UnityRelease.values()) assertTrue(runCatching { release.verify(ByteArray(release.size)) }.isFailure)
        assertTrue(runCatching { UnitySetup.stage(ByteArray(42)) }.isFailure)
    }

    @Test fun cleanReviewCannotDownloadWithoutConsentOrWithStaleEvidence() {
        val root = temp.newFolder("clean")
        val files = temp.newFolder("receipts")
        val plan = UnitySetup.Plan(root, UnitySetup.Source.en, false, false, clean = true)
        assertEquals(30, plan.files.size)
        assertEquals("winhttp.dll", plan.files.last())
        var downloads = 0
        for ((offline, online) in listOf(false to false, true to true, true to false)) {
            assertTrue(runCatching {
                UnitySetup.execute(root, files, plan.copy(google = online), null, offline, false, {}) {
                    downloads++
                    error("unexpected download")
                }
            }.isFailure)
        }
        assertEquals(0, downloads)
        assertTrue(root.listFiles()!!.isEmpty())
        assertTrue(files.listFiles()!!.isEmpty())
    }

    @Test fun offlineDefaultAndSeparateApprovals() {
        val root = temp.newFolder("game")
        val files = temp.newFolder("private")
        val plan = UnitySetup.Plan(root, UnitySetup.Source.en, false, false)
        assertTrue(plan.config.contains("Endpoint=\r\nFallbackEndpoint=\r\n"))
        assertTrue(plan.config.contains("Language=ko\r\nFromLanguage=en"))
        assertFalse(UnityPins.GOOGLE in plan.files)
        assertTrue(runCatching { UnitySetup.approve(root, files, plan, null, false) }.exceptionOrNull() is IllegalArgumentException)
        val external = plan.copy(google = true)
        assertTrue(UnityPins.GOOGLE in external.files)
        assertTrue(runCatching { UnitySetup.approve(root, files, external, null, true) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(root.listFiles()!!.isEmpty())
    }
}
