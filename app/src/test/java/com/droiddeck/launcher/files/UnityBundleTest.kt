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

    @Test fun markedUtf16MenuSurvivesOfflineReviewApplyAndRestore() {
        for (charset in listOf(Charsets.UTF_16LE, Charsets.UTF_16BE)) {
            val game = temp.newFolder()
            val storage = temp.newFolder()
            val file = game.resolve(path).apply { parentFile!!.mkdirs() }
            val menu = raw.replace("Oui", "Oui 🎮")
            val original = menuBundle(menu.toByteArray(charset))
            file.writeBytes(original)
            assertEquals(listOf(path), KoreanBuild.scan(game, "") {}.unityTables)
            val source = PackedLanguage.discovered(game, path, original).single()
            assertEquals("CAB-a/MainMenu.csv", source.name)
            val preview = PackedLanguage.generate(storage, path, original, source, {}, {}) {
                assertEquals("Wait {name} %d", it)
                "대기 {name} %d"
            }
            assertTrue(preview.lines.any { "Wait {name} %d → 대기 {name} %d" in it })
            assertArrayEquals(original, file.readBytes())
            val backup = ContentTransactions.install(storage, game, listOf(preview.edit), "Unity CSV")
            val pack = UnityBundle.read(game, path, file.readBytes())
            assertArrayEquals(audio, pack.entries.last().bytes)
            val output = UnityText.inspect(pack.entries.first().bytes).single().bytes
            assertArrayEquals(menu.replace("🎮,\r", "🎮,대기 {name} %d\r").toByteArray(charset), output)
            ContentTransactions.restore(storage, game, backup)
            assertArrayEquals(original, file.readBytes())
        }
    }

    internal fun menuBundle(bytes: ByteArray = raw.toByteArray(Charsets.UTF_16LE), flag: Int = 4) = EnginePack.buildUnity(listOf(
        EnginePack.Entry("CAB-a", UnityHanpaTest().assetBytes("MainMenu", bytes)),
        EnginePack.Entry("CAB-a.resS", audio)
    ), listOf(flag, 0), 7, "5.x.x", "2020.3.0f1")

    @Test fun rejectMalformedUnmarkedAndUnindexedUtf16() {
        val game = temp.newFolder()
        val file = game.resolve(path).apply { parentFile!!.mkdirs() }
        val valid = raw.toByteArray(Charsets.UTF_16LE)
        val malformed = valid.copyOf().apply { this[lastIndex] = 0xd8.toByte() }
        for (bytes in listOf(menuBundle(valid, 0), menuBundle(valid.drop(2).toByteArray()),
            menuBundle(valid + 0.toByte()), menuBundle(malformed))) {
            file.writeBytes(bytes)
            assertTrue(KoreanBuild.scan(game, "") {}.unityTables.isEmpty())
            assertArrayEquals(bytes, file.readBytes())
        }
    }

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

    @Test fun neutralMenuNeedsIndexedTextAssetAndValidatedLocaleColumns() {
        val game = temp.newFolder()
        val storage = temp.newFolder()
        val file = game.resolve(path).apply { parentFile!!.mkdirs() }
        val original = EnginePack.buildUnity(listOf(
            EnginePack.Entry("CAB-a",UnityHanpaTest().asset("MainMenu.csv",raw)),
            EnginePack.Entry("CAB-a.resS",audio)
        ), listOf(4,0),7,"5.x.x","2020.3.0f1")
        file.writeBytes(original)
        val save = game.resolve("Saves/slot.assets").apply { parentFile!!.mkdirs(); writeBytes(original) }
        assertEquals(listOf(path),KoreanBuild.scan(game,"") {}.unityTables)
        val source = PackedLanguage.discovered(game,path,original).single()
        assertEquals("CAB-a/MainMenu.csv",source.name)
        val preview = PackedLanguage.generate(storage,path,original,source,{},{}) {
            assertEquals("Wait {name} %d",it)
            "대기 {name} %d"
        }
        assertArrayEquals(original,file.readBytes())
        val backup = ContentTransactions.install(storage,game,listOf(preview.edit),"Unity CSV")
        val installed = UnityBundle.read(game,path,file.readBytes())
        assertArrayEquals(audio,installed.entries.last().bytes)
        val output = UnityText.inspect(installed.entries.first().bytes).single().bytes
        assertArrayEquals(raw.replace("Oui,\r","Oui,대기 {name} %d\r").toByteArray(),output)
        ContentTransactions.restore(storage,game,backup)
        assertArrayEquals(original,file.readBytes())
        assertArrayEquals(original,save.readBytes())
        val loose = EnginePack.Pack("UnityFS",listOf(EnginePack.Entry("MainMenu.csv",raw.toByteArray()))) {
            error("unindexed CSV must not be repacked")
        }
        assertTrue(PackedLanguage.sources(loose).isEmpty())
        val unindexed = EnginePack.Pack("UnityFS",installed.entries.mapIndexed { i, entry ->
            if (i == 0) EnginePack.Entry(entry.path,UnityHanpaTest().asset("MainMenu",raw)) else entry
        }) { error("missing serialized entry flag") }
        assertTrue(PackedLanguage.sources(unindexed).isEmpty())
    }
}
