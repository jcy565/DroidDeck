package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class UnityBundleTest {
    @get:Rule val temp = TemporaryFolder()
    private val path = "Game_Data/StreamingAssets/Offline Text/dialogue.bundle"
    private val raw = "\uFEFFKey,Id,English(en),French(fr),Korean(ko)\r\ngate,330,Wait {name} %d,Oui,\r\ndone,331,Done,Non,완료\r\n"
    private val audio = "opaque resource".toByteArray()

    internal fun bundle(flag: Int = 4) = EnginePack.buildUnity(listOf(
        EnginePack.Entry("CAB-a", UnityHanpaTest().asset("dialogue_en", raw)),
        EnginePack.Entry("CAB-a.resS", audio)
    ), listOf(flag, 0), 7, "5.x.x", "2020.3.0f1")

    @Test fun discoverAndRestoreNestedTable() {
        val game = temp.newFolder()
        val storage = temp.newFolder()
        val bytes = bundle()
        val file = game.resolve(path)
        file.parentFile!!.mkdirs()
        file.writeBytes(bytes)
        assertEquals(listOf(path), FolderUsage.inspect(game).assets)
        val pack = EnginePack.read(bytes)
        val table = UnityText.inspect(pack.entries.first().bytes).single()
        val project = KoreanProperties.Project(table.name,mapOf("unityKo.330.gate" to KoreanProperties.Translation(
            KoreanProperties.digest("Wait {name} %d"),"대기 {name} %d")))
        val next = pack.replace(0, table.replace(LanguageTable.render(raw,project).toByteArray()))
        fun install() = ContentTransactions.install(storage,game,listOf(ContentTransactions.Edit(path,bytes,next)),"csv")
        file.writeBytes(bytes+1.toByte())
        assertThrows(IllegalArgumentException::class.java) { install() }
        file.writeBytes(bytes)
        val backup = install()
        val result = EnginePack.read(file.readBytes())
        assertArrayEquals(audio, result.entries.last().bytes)
        assertArrayEquals(raw.replace("Oui,\r","Oui,대기 {name} %d\r").toByteArray(),
            UnityText.inspect(result.entries.first().bytes).single().bytes)
        ContentTransactions.restore(storage,game,backup)
        assertArrayEquals(bytes,file.readBytes())
    }

    @Test fun largeUnrelatedAssetCannotConsumeDialogueBundleDiscoveryBudget() {
        val root = temp.newFolder("packed-budget")
        val file = root.resolve(path).apply { parentFile!!.mkdirs(); writeBytes(bundle()) }
        val big = root.resolve("Game_Data/resources.assets")
        java.io.RandomAccessFile(big,"rw").use { it.setLength(ContentTransactions.maxSize.toLong()) }
        val original = file.readBytes()
        val candidates = FolderUsage.inspect(root).assets
        assertTrue("Game_Data/resources.assets" in candidates)
        assertTrue(path in candidates)
        assertEquals(listOf(path),PackedLanguage.unityTables(root,candidates) {})
        assertEquals(ContentTransactions.maxSize.toLong(),big.length())
        assertArrayEquals(original,file.readBytes())
        // The same source remains subject to sidecar integrity checks.
        file.resolveSibling("catalog.json").writeText("{}")
        assertTrue(PackedLanguage.unityTables(root,candidates) {}.isEmpty())
    }

    @Test fun automaticSelectionRequiresIndexedTextAndRechecksSidecars() {
        val root = temp.newFolder()
        val file = root.resolve(path)
        file.parentFile!!.mkdirs()
        fun scan() = PackedLanguage.unityTables(root,FolderUsage.inspect(root).assets) {}
        file.writeBytes(bundle(0))
        assertTrue(scan().isEmpty())
        file.writeBytes(UnityHanpaTest().asset())
        assertTrue(scan().isEmpty())
        file.writeBytes(bundle())
        for (p in listOf("aa/text.bundle","../other.bundle","saves/strings.bundle")) {
            assertFalse(UnityBundle.candidate("Game_Data/StreamingAssets/$p"))
        }
        assertEquals(listOf(path),scan())
        file.resolveSibling("catalog.json").writeText("{}")
        assertTrue(scan().isEmpty())
        assertThrows(IllegalArgumentException::class.java) { UnityBundle.checkLayout(root,path) }
        assertArrayEquals(bundle(),file.readBytes())
    }
}
