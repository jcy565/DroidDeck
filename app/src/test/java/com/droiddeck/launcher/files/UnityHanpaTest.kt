package com.droiddeck.launcher.files

import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class UnityHanpaTest {
    @get:Rule val temp = TemporaryFolder()
    private val json = """{"items":[{"key":"gate","value":"Find {name} %d"}]}"""
    private val tail = "untouched opaque bytes".toByteArray()

    @Test fun standaloneUtf16DraftResumesWithoutRetranslatingSavedRows() {
        val root = temp.newFolder()
        val storage = temp.newFolder()
        val path = "Demo_Data/resources.assets"
        val text = "\uFEFFKey,Id,English(en),Korean(ko)\r\ngate,330,Wait {name} %d,\r\nexit,331,Leave now,\r\n"
        val original = assetBytes("MainMenu", text.toByteArray(Charsets.UTF_16BE))
        val file = root.resolve(path).apply { parentFile!!.mkdirs(); writeBytes(original) }
        assertEquals(listOf(path), KoreanBuild.scan(root, "") {}.unityTables)
        fun draft(translate: (String) -> String) = PackedLanguage.generate(storage, path, original,
            PackedLanguage.discovered(root, path, file.readBytes()).single(), {}, {}, translate)
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            draft {
                if (it == "Leave now") throw java.util.concurrent.CancellationException()
                "대기 {name} %d"
            }
        }
        assertArrayEquals(original, file.readBytes())
        val calls = mutableListOf<String>()
        val preview = draft { calls.add(it); "지금 나가기" }
        assertEquals(listOf("Leave now"), calls)
        assertArrayEquals(original, file.readBytes())
        val backup = ContentTransactions.install(storage, root, listOf(preview.edit), "Unity CSV")
        val expected = text.replace("%d,\r", "%d,대기 {name} %d\r").replace("now,\r", "now,지금 나가기\r")
        assertArrayEquals(expected.toByteArray(Charsets.UTF_16BE), UnityText.inspect(file.readBytes()).single().bytes)
        ContentTransactions.restore(storage, root, backup)
        assertArrayEquals(original, file.readBytes())
    }


    internal fun asset(name: String = "localizedText_en", payload: String = json): ByteArray {
        return assetBytes(name, payload.toByteArray())
    }

    internal fun assetBytes(name: String, body: ByteArray): ByteArray {
        val label = name.toByteArray()
        val aligned = (label.size + 3) and -4
        val size = (8 + aligned + body.size + 3) and -4
        val offset = (size + 7) and -8
        val b = ByteBuffer.allocate(160 + offset + tail.size)
        b.putInt(136).putInt(b.capacity()).putInt(17).putInt(160).putInt(0)
        b.order(LITTLE_ENDIAN)
        b.put(0).putInt(5).put(0).putInt(2)
        for (type in listOf(49, 1)) b.putInt(type).put(ByteArray(19))
        b.putInt(2)
        while (b.position() % 4 != 0) b.put(0)
        b.putLong(1).putInt(0).putInt(size).putInt(0)
        b.putLong(2).putInt(offset).putInt(tail.size).putInt(1)
        b.position(160)
        b.putInt(label.size).put(label)
        b.position(164 + aligned)
        b.putInt(body.size).put(body)
        b.position(160 + offset)
        b.put(tail)
        return b.array()
    }

    @Test fun mixedScanRequiresMatchingLayoutAndNeverTreatsOversizeAssetsAsText() {
        val root = temp.newFolder("oversize")
        root.resolve("UnityPlayer.dll").writeText("fixture")
        val data = root.resolve("Sample_Data")
        data.resolve("StreamingAssets/localizedText_en.json").apply { parentFile!!.mkdirs(); writeText(json) }
        root.resolve("Other_Data/resources.assets").apply { parentFile!!.mkdirs(); writeBytes(asset()) }
        data.resolve("saves/resources.assets").apply { parentFile!!.mkdirs(); writeBytes(asset()) }
        fun scan() = KoreanBuild.scan(root,"") {}
        assertFalse(scan().mixedUnity)
        val size = ContentTransactions.maxSize + 1L
        val file = data.resolve("resources.assets")
        java.io.RandomAccessFile(file,"rw").use { it.setLength(size) }
        val mixed = scan()
        assertTrue(mixed.mixedUnity)
        assertTrue(mixed.unityTables.isEmpty())
        assertEquals(UnityToolGuide.Runtime.UNKNOWN,mixed.tools?.runtime)
        assertEquals(size,file.length())
        root.resolve("other.pck").writeText("conflicting engine")
        assertFalse(scan().mixedUnity)
        assertNull(scan().tools)
    }

    @Test fun smallStreamingExportDoesNotHideSupportedEmbeddedTable() {
        val root = temp.newFolder("mixed")
        root.resolve("UnityPlayer.dll").writeText("fixture")
        val path = "Sample_Data/resources.assets"
        val export = "Sample_Data/StreamingAssets/localizedText_en.json"
        root.resolve(export).apply { parentFile!!.mkdirs(); writeText(json) }
        val file = root.resolve(path).apply { writeBytes(asset()) }
        val scan = KoreanBuild.scan(root,"") {}
        assertEquals(export,KoreanBuild.automaticSources(scan).single().path)
        assertEquals(listOf(path),scan.unityTables)
        assertNull(scan.tools)
        assertTrue(KoreanBuild.scan(root,export) {}.unityTables.isEmpty())
        assertArrayEquals(asset(),file.readBytes())
    }

    @Test fun discoverNestedTextAssetReviewRepackAndRestore() {
        val root = temp.newFolder("synthetic")
        val storage = temp.newFolder("private")
        val path = "Demo_Data/resources.assets"
        val original = asset()
        val file = root.resolve(path).apply { parentFile!!.mkdirs(); writeBytes(original) }
        root.resolve("saves/other.assets").apply { parentFile!!.mkdirs(); writeBytes(original) }
        val scan = KoreanBuild.scan(root, "") {}
        assertTrue(scan.tables.isEmpty())
        assertEquals(listOf(path), scan.unityTables)
        val source = PackedLanguage.sources(EnginePack.read(original)).single()
        assertEquals("SerializedFile/localizedText_en.json", source.name)
        assertTrue(runCatching {
            PackedLanguage.generate(storage, path, original, source, {}, {}) { "찾기 %d {name}" }
        }.isFailure)
        val translated = "목표 찾기 {name} %d"
        val preview = PackedLanguage.generate(storage, path, original, source, {}, {}) {
            assertEquals("Find {name} %d", it)
            translated
        }
        assertArrayEquals(original, file.readBytes())
        assertTrue(preview.lines.last().contains(translated))
        val backup = ContentTransactions.install(storage, root, listOf(preview.edit), "Unity TextAsset")
        val bytes = file.readBytes()
        assertArrayEquals(tail, bytes.takeLast(tail.size).toByteArray())
        assertEquals(json.replace("Find {name} %d", translated), String(UnityText.inspect(bytes).single().bytes))
        ContentTransactions.restore(storage, root, backup)
        assertArrayEquals(original, file.readBytes())
    }

    @Test fun extensionlessQuotedTablesRoundTripThroughOfflineReview() {
        for ((ext, delimiter) in listOf("csv" to ",", "tsv" to "\t")) {
            val root = temp.newFolder("game-$ext")
            val storage = temp.newFolder("private-$ext")
            val path = "Game_Data/resources.assets"
            val raw = "\uFEFF\"key\"$delimiter\"value\"\r\n\"line.1\"$delimiter\"Say \"\"go\"\", {name} %d 🌙\"\r\n\"done\"$delimiter\"기존 번역\"\r\n"
            val original = asset("dialogue_en",raw)
            val file = root.resolve(path).apply { parentFile!!.mkdirs(); writeBytes(original) }
            assertEquals(listOf(path), KoreanBuild.scan(root,"") {}.unityTables)
            val source = PackedLanguage.sources(EnginePack.read(original)).single()
            assertEquals("SerializedFile/dialogue_en.$ext",source.name)
            assertTrue(runCatching {
                PackedLanguage.generate(storage,path,original,source,{},{}) { "누락 {name}" }
            }.isFailure)
            val calls = mutableListOf<String>()
            val preview = PackedLanguage.generate(storage,path,original,source,{},{}) {
                calls.add(it)
                "말해 \"출발\", {name} %d 🌙"
            }
            assertEquals(listOf("Say \"go\", {name} %d 🌙"),calls)
            assertArrayEquals(original,file.readBytes())
            val backup = ContentTransactions.install(storage,root,listOf(preview.edit),"Unity TextAsset")
            val installed = file.readBytes()
            assertArrayEquals(tail,installed.takeLast(tail.size).toByteArray())
            val expected = raw.replace("Say \"\"go\"\"","말해 \"\"출발\"\"")
            assertArrayEquals(expected.toByteArray(),UnityText.inspect(installed).single().bytes)
            ContentTransactions.restore(storage,root,backup)
            assertArrayEquals(original,file.readBytes())
        }
    }

    @Test fun unityCsvCommentsStayPrivateAndStaleRepackCannotInstall() = checkExport(false)

    @Test fun multilineTextAssetPreservesKoreanCommentsAndRejectsStaleInstall() = checkExport(true)

    @Test fun multilingualTextAssetPreservesOtherLocalesAndRejectsStaleInstall() = checkExport(false,true)

    @Test fun duplicateLocaleIsExplainedAndCannotBeSelected() {
        val root = temp.newFolder("ambiguous")
        val file = root.resolve("dialogue.csv")
        val original = "Key,Id,English(en),Korean(ko),Korean(ko)\ngate,101,Wait,,"
        file.writeText(original)
        val scan = KoreanBuild.scan(root,"") {}
        assertTrue(scan.tables.isEmpty())
        assertTrue(scan.details.contains(LanguageTable.unityProblem))
        assertEquals(original,file.readText())
    }

    @Test fun unityLocaleHeaderIdentifiesNeutralTextAssetWithoutLanguageFilename() =
        checkExport(false,true,"MainMenu")

    private fun checkExport(multiline: Boolean, multi: Boolean = false, name: String = "dialogue_en") {
        val root = temp.newFolder("csv-game")
        val storage = temp.newFolder("csv-private")
        val path = "Game_Data/resources.assets"
        val single = "\uFEFFKey,Id,Shared Comments,English(en),English(en) Comments\r\n" +
            "gate,330,\"private, note\",\"Wait, {name} %d 🌙\",internal\r\n" +
            "done,331,,기존 한글,\r\nempty,332,,,\r\n"
        val raw = if (multi) "\uFEFFKey,Id,English(en),English(en) Comments,Japanese(ja),Korean(ko)\r\n" +
            "gate,330,\"Wait, {name} %d 🌙\",private,待つ,\r\ndone,331,Done,internal,完了,완료\r\n"
        else if (multiline) single.replace("private, note","private,\r\nnote")
            .replace("Wait,", "기존 한글\n\r\nWait,").replace("internal","\"internal\ncomment\"") else single
        val original = asset(name,raw)
        val file = root.resolve(path).apply { parentFile!!.mkdirs(); writeBytes(original) }
        assertEquals(listOf(path),KoreanBuild.scan(root,"") {}.unityTables)
        val source = PackedLanguage.sources(EnginePack.read(original)).single()
        assertEquals("SerializedFile/$name.csv",source.name)
        val calls = mutableListOf<String>()
        val preview = PackedLanguage.generate(storage,path,original,source,{},{}) {
            calls.add(it)
            "대기, \"잠깐\" {name} %d 🌙"
        }
        assertEquals(listOf("Wait, {name} %d 🌙"),calls)
        assertFalse(preview.lines.any { "private" in it || "internal" in it })
        assertArrayEquals(original,file.readBytes())
        val changed = asset(name,raw.replace("330","930"))
        file.writeBytes(changed)
        fun install() = ContentTransactions.install(storage,root,listOf(preview.edit),"Unity CSV")
        assertThrows(IllegalArgumentException::class.java) { install() }
        assertArrayEquals(changed,file.readBytes())
        file.writeBytes(original)
        val backup = install()
        val result = file.readBytes()
        assertArrayEquals(tail,result.takeLast(tail.size).toByteArray())
        val expected = if (multi) raw.replace("待つ,\r","待つ,\"대기, \"\"잠깐\"\" {name} %d 🌙\"\r")
            else raw.replace("Wait,", "대기, \"\"잠깐\"\"")
        assertArrayEquals(expected.toByteArray(),UnityText.inspect(result).single().bytes)
        ContentTransactions.restore(storage,root,backup)
        assertArrayEquals(original,file.readBytes())
    }

    @Test fun sameUnityNameCannotBecomeDistinctByGuessingExtensions() {
        val first = asset("dialogue_en","key,value\na,Hello")
        val second = asset("dialogue_en",json)
        val offset = first.size - tail.size
        val combined = first.copyOf(offset) + second.copyOfRange(160,second.size)
        val b = ByteBuffer.wrap(combined)
        b.putInt(4,combined.size)
        b.order(LITTLE_ENDIAN)
        b.putInt(112,ByteBuffer.wrap(second).order(LITTLE_ENDIAN).getInt(92))
        b.putInt(116,0)
        assertTrue(UnityText.inspect(combined).isEmpty())
    }

    @Test fun ambiguousEmbeddedTablesStayUnavailable() {
        val root = temp.newFolder("ambiguous")
        val file = root.resolve("resources.assets")
        val csv = "\"key\",\"value\"\n\"a\",\"Hello\"\n"
        for ((name,table) in listOf("dialogue_en" to "key,en,ko\na,Hello,안녕",
            "dialogue_en" to "\"a\",\"Hello\"\n", "dialogue_en" to csv + "a,Duplicate",
            "dialogue_en" to csv + "b,Hello,other", "dialogue_en" to csv + "b,\"bad\nline\"",
            "dialogue_en" to csv + "key,value", "dialogue_en.json" to csv,
            "dialogue_en.exe" to csv, "inventory" to csv,
            "MainMenu" to "Key,Id,English(en),Korean(ko),Korean(ko)\na,1,Hello,,",
            "MainMenu" to "Key,Id,English(en),Korean(ko)\na,1,Hello,\nb,1,Again,",
            "MainMenu" to "Key,Id,English(en),Korean(ko)\na,1,Hello,완료")) {
            val original = asset(name,table)
            file.writeBytes(original)
            assertTrue(KoreanBuild.scan(root,"") {}.unityTables.isEmpty())
            assertArrayEquals(original,file.readBytes())
        }
    }

    @Test fun unsupportedResourcesDoNotOfferTranslation() {
        val root = temp.newFolder("unknown")
        val target = root.resolve("resources.assets")
        for (bytes in listOf(asset("localizedText_en.exe"), asset(payload = "unrecognized"),
                asset().apply { this[16] = 1 }, ByteArray(256) { 42 })) {
            target.writeBytes(bytes)
            assertTrue(KoreanBuild.scan(root, "") {}.unityTables.isEmpty())
            assertArrayEquals(bytes, target.readBytes())
        }
    }
}
