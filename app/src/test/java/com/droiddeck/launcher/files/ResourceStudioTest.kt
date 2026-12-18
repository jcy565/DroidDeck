package com.droiddeck.launcher.files

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN
import java.nio.file.Files
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry
import org.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
class ResourceStudioTest {
    private fun fixture(action:(File,File)->Unit) {
        val base=Files.createTempDirectory("studio").toFile()
        try { action(File(base,"steamapps/common/SlayTheSpire").apply { mkdirs() },File(base,"private").apply { mkdir() }) }
        finally { base.deleteRecursively() }
    }
    private val table="""{"play":"Start game"}""".toByteArray()

    @Test fun unitySerializedTextAndCompressedBlock() = fixture { root,storage ->
        val size=(16+table.size+3) and -4
        val b=ByteBuffer.allocate(128+size)
        b.putInt(80).putInt(b.capacity()).putInt(17).putInt(128).putInt(0)
        b.order(LITTLE_ENDIAN)
        b.put(0).putInt(5).put(0).putInt(1).putInt(49).put(ByteArray(19)).putInt(1)
        while (b.position()%4!=0) b.put(0)
        b.putLong(1).putInt(0).putInt(size).putInt(0)
        b.position(128)
        b.putInt(7).put("en.json".toByteArray()).put(0).putInt(table.size).put(table)
        val raw=EnginePack.buildUnity(listOf(EnginePack.Entry("CAB-a",b.array())),listOf(4),7,"5","2020")
        val compressed=raw.copyOf(raw.size-b.capacity())+byteArrayOf(0xf0.toByte(),(b.capacity()-15).toByte())+b.array()
        ByteBuffer.wrap(compressed).putLong(19,compressed.size.toLong()).putInt(48+24,b.capacity()+2).putShort(48+28,2)
        val source=PackedLanguage.sources(EnginePack.read(compressed)).single()
        val preview=PackedLanguage.generate(storage,"menu.bundle",compressed,source,{},{},{ error("glossary") })
        val file=File(root,"menu.bundle").apply { writeBytes(compressed) }
        val backup=ContentTransactions.install(storage,root,listOf(preview.edit),"Unity")
        val edited=PackedLanguage.sources(EnginePack.read(file.readBytes())).single()
        assertTrue(String(edited.data).contains("게임 시작"))
        ContentTransactions.restore(storage,root,backup)
        assertArrayEquals(compressed,file.readBytes())
    }
    @Test fun unrealPreservesOtherEntriesAndRejectsDamage() = fixture { root,_ ->
        val sibling=byteArrayOf(0,1,2)
        for (v in 3..7) {
            val pak=EnginePack.buildPak(listOf(EnginePack.Entry("Content/en.json",table),EnginePack.Entry("other.bin",sibling)),v,"../../../")
            val updated=PackedLanguage.sources(EnginePack.read(pak)).single().pack("""{"play":"게임 시작"}""".toByteArray())
            assertArrayEquals(sibling,EnginePack.read(updated).entries.last().bytes)
            pak[54]=0
            assertTrue(runCatching { EnginePack.read(pak) }.isFailure)
            updated[updated.lastIndex]=0
            updated[updated.lastIndex-1]=(updated[updated.lastIndex-1].toInt() xor 1).toByte()
            assertTrue(runCatching { EnginePack.read(updated) }.isFailure)
        }
        File(root,"game.pak").writeBytes(table)
        File(root,"game.sig").writeText("signed")
        assertTrue(runCatching { ContentTransactions.target(root,"game.pak") }.isFailure)
    }

    @Test fun dependencyPriorityAndAtomicUndo() = fixture { root,storage ->
        val a=File(root,"a.ini").apply { writeText("hp=10\n") }
        val b=File(root,"b.cfg").apply { writeText("hp=20\n") }
        val plan=ModSet.create(root,listOf(a.name,b.name)) { _,_ -> """{"section":null,"updates":{"hp":"30"}}""" }
        val manifest=JSONObject(plan.json)
        val entries=manifest.getJSONArray("items")
        val more=JSONObject(entries.getJSONObject(0).toString()).put("priority",2).put("id","more")
        more.getJSONObject("proposal").getJSONObject("updates").put("hp","40")
        entries.put(more)
        assertTrue(runCatching { ModSet.parse(root,manifest.toString()) }.isFailure)
        more.put("requires",JSONArray().put("edit0"))
        val checked=ModSet.parse(root,manifest.toString())
        b.writeText("hp=22")
        assertTrue(runCatching { ContentTransactions.install(storage,root,checked.edits,"mod") }.isFailure)
        assertEquals("hp=10\n",a.readText())
        b.writeText("hp=20\n")
        val backup=ContentTransactions.install(storage,root,checked.edits,"mod")
        assertEquals("hp=40\n",a.readText())
        assertTrue(runCatching { ModSet.parse(root,manifest.toString()) }.isFailure)
        a.writeText("hp=42")
        assertTrue(runCatching { ContentTransactions.restore(storage,root,backup) }.isFailure)
        assertEquals("hp=30\n",b.readText())
        a.writeText("hp=40\n")
        ContentTransactions.restore(storage,root,backup)
        assertEquals("hp=10\n",a.readText())
        assertEquals("hp=20\n",b.readText())
    }

    @Test fun workshopAndSaveIsolation() = fixture { root,storage ->
        val id=646570
        val workshop=File(root.parentFile!!.parentFile,"workshop/content/646570/123").apply { mkdirs() }
        ZipOutputStream(File(workshop,"mod.jar").outputStream()).use {
            it.putNextEntry(ZipEntry("ModTheSpire.json"))
            it.write("""{"modid":"m","name":"Example","dependencies":["basemod"]}""".toByteArray())
            it.closeEntry()
        }
        assertEquals(listOf("basemod"),SteamBridge.workshop(root,id).single().deps)
        assertTrue(SteamBridge.workshop(root,1).isEmpty())
        val path="saves/IRONCLAD.autosave"
        val file=File(root,path).apply { parentFile!!.mkdirs();writeText("A") }
        assertEquals(listOf(path),SteamBridge.slots(root,id))
        assertTrue(runCatching { ContentTransactions.target(root,path) }.isFailure)
        SteamBridge.backup(storage,root,id,path)
        val copy=SteamBridge.backups(storage,root,id,path).single()
        file.writeText("B")
        val hash=SteamBridge.fingerprint(root,id,path)
        file.writeText("C")
        assertTrue(runCatching { SteamBridge.restore(storage,root,id,path,copy,hash) }.isFailure)
        assertEquals("C",file.readText())
        SteamBridge.restore(storage,root,id,path,copy,SteamBridge.fingerprint(root,id,path))
        assertEquals("A",file.readText())
        assertTrue(SteamBridge.backups(storage,root,id,path).any { it.readText()=="C" })
        assertTrue(runCatching { SteamBridge.backup(storage,root,2,path) }.isFailure)
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun pngCompositionOnlyTouchesApprovedRegion() {
        val bitmap=Bitmap.createBitmap(240,100,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK); setPixel(12,12,Color.WHITE) }
        val line=PosterPatch.Line(Rect(10,10,220,80),"Play","시작")
        val output=PosterPatch.decode(PosterPatch.encode(PosterPatch.render(bitmap,listOf(line))))
        assertEquals(Color.BLACK,output.getPixel(0,0))
        assertEquals(Color.WHITE,bitmap.getPixel(12,12))
        assertFalse(bitmap.sameAs(output))
        assertTrue(runCatching { PosterPatch.render(bitmap,listOf(line,line)) }.isFailure)
    }

    @Test fun selectionUsesOnlyIssuedIdsAndMatchingTool() {
        assertEquals(StudioTool.IMAGE,StudioTool.route("이미지 한패 만들어줘"))
        val paths=listOf("a.png","b.png")
        assertEquals("b.png",StudioTool.IMAGE.choose(paths) { """{"tool":"propose_translation","id":2}""" })
        assertTrue(runCatching { StudioTool.IMAGE.choose(paths) { """{"tool":"read_text","id":1}""" } }.isFailure)
        assertTrue(runCatching { StudioTool.IMAGE.choose(paths) { """{"tool":"propose_translation","id":3}""" } }.isFailure)
    }
}
