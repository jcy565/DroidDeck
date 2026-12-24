package com.droiddeck.launcher.files

import java.io.File
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

/**
 * GNU gettext MO revision 0 only: preserve original lookup keys, metadata and all
 * existing bytes, append changed translations and repoint only their descriptors.
 * https://www.gnu.org/software/gettext/manual/html_node/MO-Files.html
 */
internal object GettextMo {
    private data class Message(val original: String, val translation: String, val descriptor: Int)
    private data class Catalog(val order: ByteOrder, val language: String, val messages: List<Message>)
    private val localeDirs=setOf("locale","locales","lang","languages","i18n","l10n","translations","lc_messages")
    internal fun candidate(path: String): Boolean = path.endsWith(".mo",true) &&
        GameAgent.safe(path) && path.split('/').any { it.lowercase() in localeDirs } &&
        path.split('/').none { it.lowercase() in setOf("save","saves","savegames","userdata","credentials","accounts","auth","tokens","profiles","cache") }

    fun checkLayout(root: File, path: String) {
        require(candidate(path))
        val file=ContentTransactions.target(root,path)
        fun absent(f:File)=Files.notExists(f.toPath(),NOFOLLOW_LINKS)
        require(listOf(".sig",".hash",".crc",".manifest").all {
            absent(File(file.path+it)) && absent(File(file.parentFile,file.nameWithoutExtension+it))
        }) { "외부 무결성 정보가 있는 MO는 변경하지 않아요." }
    }

    private fun decode(bytes: ByteArray): String =
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()

    private fun inspect(bytes: ByteArray): Catalog {
        require(bytes.size in 28..ContentTransactions.maxSize)
        val raw=ByteBuffer.wrap(bytes)
        val magic=0x950412de.toInt()
        val order=when(raw.getInt(0)) {
            magic -> ByteOrder.BIG_ENDIAN
            Integer.reverseBytes(magic) -> ByteOrder.LITTLE_ENDIAN
            else -> error("GNU MO 매직 불일치")
        }
        val b=raw.order(order)
        require(b.getInt(4)==0) { "GNU MO revision 0만 지원해요." }
        val n=b.getInt(8)
        val originalTable=b.getInt(12)
        val translatedTable=b.getInt(16)
        val hashSize=b.getInt(20)
        val hashOffset=b.getInt(24)
        require(n in 2..2048 && hashSize in 0..8192)
        data class Region(val start:Int,val end:Int)
        val areas=mutableListOf(Region(0,28))
        fun addRegion(offset:Int,length:Int) {
            require(offset>=28 && length>=0 && offset.toLong()+length<=bytes.size)
            val r=Region(offset,offset+length)
            require(areas.none { it.start<r.end && r.start<it.end })
            areas+=r
        }
        addRegion(originalTable,n*8)
        addRegion(translatedTable,n*8)
        if(hashSize>0) {
            addRegion(hashOffset,hashSize*4)
            repeat(hashSize) { require(b.getInt(hashOffset+it*4) in 0..n) }
        }
        fun get(descriptor:Int): ByteArray {
            val size=b.getInt(descriptor)
            val offset=b.getInt(descriptor+4)
            require(size in 0..1048576 && offset>=28 && offset.toLong()+size<bytes.size)
            val end=offset+size+1
            require(bytes[end-1].toInt()==0 && areas.none { it.start<end && offset<it.end })
            return bytes.copyOfRange(offset,end-1)
        }
        fun less(a:ByteArray,c:ByteArray):Boolean {
            for(i in 0 until minOf(a.size,c.size)) {
                val x=a[i].toInt() and 255
                val y=c[i].toInt() and 255
                if(x!=y) return x<y
            }
            return a.size<c.size
        }
        val originals=List(n){get(originalTable+it*8)}
        require(originals.first().isEmpty() && originals.zipWithNext().all { (a,c)->less(a,c) })
        val messages=originals.mapIndexed { i,o ->
            val descriptor=translatedTable+i*8
            Message(decode(o),decode(get(descriptor)),descriptor)
        }
        val header=messages.first().translation.split('\n')
        val langs=header.filter { it.startsWith("Language:",true) }
        val ct=header.filter { it.startsWith("Content-Type:",true) }
        require(langs.size==1 && ct.size==1 &&
            ct.single().substringAfter(':').trim().equals("text/plain; charset=UTF-8",true))
        val lang=langs.single().substringAfter(':').trim().lowercase()
        require(lang in setOf("en","en_us","en_gb","en-us","en-gb","ko","ko_kr","ko-kr"))
        return Catalog(order,lang,messages)
    }

    fun source(root:File,path:String,bytes:ByteArray):List<PackedLanguage.Source> {
        checkLayout(root,path)
        val catalog=inspect(bytes)
        val rows=linkedMapOf<String,Pair<Message,String>>()
        for(m in catalog.messages.drop(1)) {
            // Preserve plural forms and existing Korean, and never use binary controls as text.
            if('\u0000' in m.original || '\u0000' in m.translation) continue
            val source=if(catalog.language.startsWith("ko")) {
                if(m.translation.isNotEmpty()) continue
                m.original.substringAfter('\u0004')
            } else m.translation.ifEmpty { m.original.substringAfter('\u0004') }
            if(source.length !in 1..4096 || source.trim()!=source ||
                source.any { it.isISOControl() || it=='\\' || it in '가'..'힣' } ||
                !source.any { it in 'a'..'z' || it in 'A'..'Z' }) continue
            val key="mo."+KoreanProperties.digest(m.original)
            require(rows.put(key,m to source)==null)
        }
        if(rows.isEmpty()) return emptyList()
        val text=org.json.JSONObject(rows.mapValues { it.value.second }).toString()
        val parsed=LanguageTable.parse("strings.json",text)
        require(parsed.associate { it.key to it.source }==rows.mapValues { it.value.second })
        return listOf(PackedLanguage.Source("gettext/messages.json",text.toByteArray()) { replacement ->
            val changes=LanguageTable.parse("strings.json",decode(replacement)).associate { it.key to it.source }
            require(changes.keys==rows.keys)
            val out=ByteArrayOutputStream()
            out.write(bytes)
            val updated=mutableMapOf<Int,Pair<Int,Int>>()
            val expected=mutableMapOf<String,String>()
            for((key,pair) in rows) {
                val (message,source)=pair
                val next=changes.getValue(key)
                if(next==source) continue
                require(next.any { it in '가'..'힣' })
                KoreanProperties.validate(source,next)
                val data=next.toByteArray()
                require(out.size().toLong()+data.size+1<=ContentTransactions.maxSize)
                updated[message.descriptor]=data.size to out.size()
                expected[message.original]=next
                out.write(data);out.write(0)
            }
            require(updated.isNotEmpty())
            val result=out.toByteArray()
            val writer=ByteBuffer.wrap(result).order(catalog.order)
            updated.forEach { (p,d)->writer.putInt(p,d.first).putInt(p+4,d.second) }
            val reread=inspect(result)
            require(reread.language==catalog.language && reread.order==catalog.order &&
                reread.messages.map { it.original }==catalog.messages.map { it.original })
            require(reread.messages.map { it.translation }==catalog.messages.map { expected[it.original] ?: it.translation })
            result
        })
    }

    fun find(root:File,paths:List<String>,check:()->Unit):List<String> {
        var remaining=ContentTransactions.maxSize.toLong()
        val found=mutableListOf<String>()
        for(path in paths.filter(::candidate).take(4)) {
            check()
            try {
                val f=ContentTransactions.target(root,path)
                if(f.length() !in 28L..remaining) continue
                val data=ContentTransactions.read(f,remaining.toInt())
                remaining-=data.size
                if(source(root,path,data).isNotEmpty()) found+=path
            } catch(e:java.util.concurrent.CancellationException) { throw e }
            catch(_:Exception) { continue }
        }
        return found
    }
}
