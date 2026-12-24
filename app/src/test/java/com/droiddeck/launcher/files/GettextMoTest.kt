package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.io.ByteArrayOutputStream

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class GettextMoTest {
    @get:Rule val temp=TemporaryFolder()
    private val path="locale/en/LC_MESSAGES/game.mo"
    private val originalRows=listOf("" to "Language: en\nContent-Type: text/plain; charset=UTF-8\n",
        "Wait for {name}" to "Wait for {name}", "menu\u0004Settings" to "기존 설정")
    private fun fixture(order:ByteOrder=ByteOrder.LITTLE_ENDIAN,
                        rows:List<Pair<String,String>> = originalRows):ByteArray {
        val n=rows.size
        val buffers=ByteBuffer.allocate(28+n*16).order(order)
        buffers.putInt(0,0x950412de.toInt())
        buffers.putInt(4,0);buffers.putInt(8,n)
        buffers.putInt(12,28);buffers.putInt(16,28+n*8)
        val data=ByteArrayOutputStream()
        for((table,choose) in listOf(28 to {p:Pair<String,String>->p.first},
                                    (28+n*8) to {p:Pair<String,String>->p.second})) {
            rows.forEachIndexed { i,p ->
                val v=choose(p).toByteArray()
                buffers.putInt(table+i*8,v.size)
                buffers.putInt(table+i*8+4,buffers.capacity()+data.size())
                data.write(v);data.write(0)
            }
        }
        return buffers.array()+data.toByteArray()
    }
    private fun extract(bytes:ByteArray,tableOffset:Int,i:Int,order:ByteOrder):String {
        val b=ByteBuffer.wrap(bytes).order(order)
        val table=b.getInt(tableOffset)
        val length=b.getInt(table+i*8)
        val start=b.getInt(table+i*8+4)
        return String(bytes,start,length,Charsets.UTF_8)
    }

    @Test fun compiledEnglishCatalogScanDraftReviewApplyRestoreAndKeepOtherMessages() {
        for(order in listOf(ByteOrder.LITTLE_ENDIAN,ByteOrder.BIG_ENDIAN)) {
            val root=temp.newFolder("game-"+order.toString())
            val storage=temp.newFolder("storage-"+order.toString())
            val target=root.resolve(path).apply { parentFile!!.mkdirs(); writeBytes(fixture(order)) }
            val save=root.resolve("saves/game.mo").apply { parentFile!!.mkdirs(); writeBytes(fixture(order)) }
            val before=target.readBytes()
            val scan=KoreanBuild.scan(root,"한패 만들어줘",null) {}
            assertEquals(listOf(path),scan.gettextTables)
            assertTrue(scan.details.contains("GNU MO"))
            val source=PackedLanguage.discovered(root,path,before).single()
            val preview=PackedLanguage.generate(storage,path,before,source,{}, {}) {
                assertEquals("Wait for {name}",it)
                "{name} 대기"
            }
            assertArrayEquals(before,target.readBytes())
            val next=preview.edit.next
            assertEquals("Wait for {name}",extract(next,12,1,order))
            assertEquals("{name} 대기",extract(next,16,1,order))
            assertEquals(originalRows.first().second,extract(next,16,0,order))
            assertEquals(originalRows.last().second,extract(next,16,2,order))
            assertEquals(originalRows.last().first,extract(next,12,2,order))
            val backup=ContentTransactions.install(storage,root,listOf(preview.edit),"GNU MO 한패")
            assertArrayEquals(next,target.readBytes())
            assertArrayEquals(before,save.readBytes())
            ContentTransactions.restore(storage,root,backup)
            assertArrayEquals(before,target.readBytes())
            assertArrayEquals(before,save.readBytes())
        }
    }

    @Test fun rejectInvalidMagicOtherLocaleIntegritySidecarAndProtectedPath() {
        val root=temp.newFolder("rejected")
        val file=root.resolve(path).apply { parentFile!!.mkdirs() }
        fun rejected(data:ByteArray):Boolean {
            file.writeBytes(data)
            return runCatching { PackedLanguage.discovered(root,path,data) }.isFailure
        }
        assertTrue(rejected(fixture().apply { this[0]=0 }))
        assertTrue(rejected(fixture(rows=originalRows.mapIndexed { i,p -> if(i==0) "" to p.second.replace("en","fr") else p })))
        assertTrue(rejected(fixture().apply { ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN).putInt(4,1) }))
        file.writeBytes(fixture())
        root.resolve(path+".sig").writeText("signed")
        assertTrue(runCatching { PackedLanguage.discovered(root,path,file.readBytes()) }.isFailure)
        assertFalse(GettextMo.candidate("saves/locale/en/game.mo"))
    }
}
