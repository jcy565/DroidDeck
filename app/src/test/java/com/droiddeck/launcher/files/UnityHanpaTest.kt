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

    internal fun asset(name: String = "localizedText_en", payload: String = json): ByteArray {
        val body = payload.toByteArray()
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
