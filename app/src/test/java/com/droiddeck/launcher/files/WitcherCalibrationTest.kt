package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.SessionState
import java.io.File
import java.nio.file.Files
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder

internal class WitcherFixture(val library: File) {
    val apps = library.resolve("steamapps").apply { mkdirs() }
    val manifest = apps.resolve("appmanifest_292030.acf")
    val root = apps.resolve("common/Fixture").apply { mkdirs() }
    val compat = apps.resolve("compatdata")
    val prefix = compat.resolve("292030/pfx")
    val folder = prefix.resolve("drive_c/users/steamuser/Documents/The Witcher 3").apply { mkdirs() }
    val settings = folder.resolve("user.settings")
    val location = WitcherCalibration.Location(root,prefix,listOf(library),listOf(compat))
    init {
        manifest.writeText(""""AppState"
{
    "appid" "292030"
    "StateFlags" "4"
    "installdir" "Fixture"
    "buildid" "123456"
    "InstalledDepots"
    {
        "Example" "ignored"
    }
}
""")
        settings.writeText("[Rendering]\r\nGrassDensity=2400\r\nUnknown=private-fixture\r\n[Other]\r\nGrassDensity=5\r\n")
        check(settings.setLastModified(1000000L))
    }
    fun read(compare: Boolean = false, where: WitcherCalibration.Location = location) =
        WitcherCalibration.review(292030,compare) { where }
}

class WitcherCalibrationTest {
    @get:Rule val temp = TemporaryFolder()
    @Before fun reset() = WitcherCalibration.clear()
    @After fun clear() = WitcherCalibration.clear()
    @Test fun competingWindowsProfileBlocksComparisonAndInvalidatesBaseline() {
        val f = WitcherFixture(temp.newFolder())
        val other = f.prefix.resolve("drive_c/users/second")
        assertTrue(f.read().contains("기준 1개"))
        check(other.mkdir())
        f.settings.writeText("[Rendering]\nGrassDensity=1200")
        val result = f.read(true)
        assertTrue(result, result.contains("프로필") && !result.contains("1200"))
        check(other.delete())
        assertTrue(f.read(true).contains("기준이 없어요"))
    }

    @Test fun changedBuildCannotReuseBaselineEvenAfterSwitchingBack() {
        val f = WitcherFixture(temp.newFolder())
        val manifest = f.manifest.readText()
        f.read()
        f.settings.writeText("[Rendering]\nGrassDensity=1100")
        f.manifest.writeText(manifest.replace("123456","500"))
        assertTrue(f.read(true).contains("다시 읽으세요"))
        f.manifest.writeText(manifest)
        val stale = f.read(true)
        assertTrue(stale, stale.contains("기준이 없어요"))
    }


    @Test fun manualComparisonRequiresFreshMatchingBuildAndFields() {
        val f = WitcherFixture(temp.newFolder())
        val original = f.settings.readBytes()
        assertEquals("Steam 빌드 123456 · 기준 1개\nGrassDensity  2400",f.read())
        assertArrayEquals(original,f.settings.readBytes())
        assertTrue(f.read(true).contains("새로 저장"))
        f.settings.writeText("[Rendering]\nGrassDensity=1000")
        assertEquals("Steam 빌드 123456 · 변경 1개\nGrassDensity  2400 → 1000",f.read(true))
        f.settings.appendText("\nTextureMemoryBudget=800")
        assertTrue(f.read(true).contains("다시 읽으세요"))
        f.manifest.writeText(f.manifest.readText().replace("123456","654321"))
        f.settings.writeText("[Rendering]\nGrassDensity=1000")
        assertTrue(f.read(true).contains("다시 읽으세요"))
        WitcherCalibration.clear()
        assertTrue(f.read(true).contains("기준이 없어요"))
    }

    @Test fun rendererCandidatesAndRedirectedProfilesNeverBecomeEvidence() {
        val f = WitcherFixture(temp.newFolder())
        val users = f.prefix.resolve("drive_c/users")
        check(users.resolve("Public").mkdir())
        val settings = f.settings.readBytes()
        val save = f.folder.resolve("gamesaves").apply { mkdir() }.resolve("slot.sav").apply { writeText("keep") }
        assertTrue(f.read().contains("기준 1개"))
        val dx = f.folder.resolve("dx12user.settings").apply { writeText("[Rendering]\nGrassDensity=900") }
        val result = f.read(true)
        assertTrue(result.contains("DX11·DX12") && !result.contains("900") && !result.contains("2400"))
        assertArrayEquals(settings,f.settings.readBytes())
        assertEquals("[Rendering]\nGrassDensity=900",dx.readText())
        check(f.settings.renameTo(f.folder.resolve("original.bak")))
        assertTrue(f.read().contains("dx12user.settings"))
        Files.createSymbolicLink(users.resolve("alias").toPath(),users.resolve("steamuser").toPath())
        assertTrue(f.read().contains("프로필"))
        assertEquals("keep",save.readText())
    }

    @Test fun ambiguousOrRedirectedPathsNeverBecomeEvidence() {
        val f = WitcherFixture(temp.newFolder())
        fun reject(loc: WitcherCalibration.Location = f.location) =
            assertTrue(f.read(where = loc).contains("수동 검증"))
        reject(f.location.copy(prefix=null))
        val other = WitcherFixture(temp.newFolder())
        reject(f.location.copy(prefix=other.prefix))
        reject(f.location.copy(compat=listOf(f.compat,other.compat)))
        reject(f.location.copy(libraries=listOf(f.library,other.library)))
        val second = f.folder.resolve("other.settings").apply { writeText("ignored") }
        reject()
        check(second.delete())
        val alias = f.folder.parentFile.resolve("the witcher 3").apply { mkdir() }
        reject()
        check(alias.delete())
        check(f.settings.delete())
        Files.createSymbolicLink(f.settings.toPath(),other.settings.toPath())
        reject()
        check(f.settings.delete())
        check(f.folder.delete())
        Files.createSymbolicLink(f.folder.toPath(),other.folder.toPath())
        reject()
    }

    @Test fun strictNumericKeysAndIdentityOnly() {
        val f = WitcherFixture(temp.newFolder())
        val good = f.manifest.readText()
        fun rejected() = assertTrue(f.read().contains("수동 검증"))
        for (bad in listOf(good.replace("292030","42"),good.replace("Fixture","Other"),
            good.replace("123456","unknown"),good.replace("\"4\"","\"6\""),
            good.replace("\"buildid\"","\"buildid\" \"7\"\n\"buildid\""))) {
            f.manifest.writeText(bad)
            rejected()
        }
        f.manifest.writeText(good)
        for (bad in listOf("GrassDensity=1\ngrassdensity=2","GrassDensity=NaN","GrassDensity=2;ignored",
            "GrassDensity=1\n[Rendering]\nTextureMipBias=1","Unknown=1","GrassDensity="+"1".repeat(270000))) {
            f.settings.writeText("[Rendering]\n$bad")
            rejected()
        }
        f.settings.writeText("[Rendering]\nTextureMipBias=-0.5\n[Rendering/SpeedTree]\nGrassDistanceScale=1.25")
        assertEquals("Steam 빌드 123456 · 기준 2개\nGrassDistanceScale  1.25\nTextureMipBias  -0.5",f.read())
        val before = SessionState.running
        try {
            SessionState.running = true
            assertTrue(f.read().contains("종료"))
        } finally { SessionState.running = before }
        assertTrue(WitcherCalibration.review(42,false) { error("wrong scope") }.contains("종료"))
    }
}
