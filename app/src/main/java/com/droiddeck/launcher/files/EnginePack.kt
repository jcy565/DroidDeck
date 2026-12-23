package com.droiddeck.launcher.files

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.InflaterInputStream
import org.apache.commons.compress.compressors.lz4.BlockLZ4CompressorInputStream

/** Bounded in-memory container editor. No archive path is extracted onto disk. */
internal object EnginePack {
    private const val MAX = ContentTransactions.maxSize
    data class Entry(val path: String, val bytes: ByteArray)
    class Pack(val kind: String, val entries: List<Entry>, val serialized: Set<Int> = emptySet(), private val write: (List<Entry>) -> ByteArray) {
        init {
            require(entries.isNotEmpty() && entries.size <= 2048)
            require(entries.map { it.path.lowercase() }.distinct().size == entries.size)
        }
        fun replace(index: Int, data: ByteArray): ByteArray {
            require(index in entries.indices && data.size in 1..MAX)
            val next = entries.toMutableList()
            next[index] = Entry(next[index].path,data)
            require(next.sumOf { it.bytes.size.toLong() } <= MAX)
            val packed = write(next)
            require(packed.size <= MAX)
            val verified = read(packed)
            require(verified.entries.size == next.size && next.indices.all {
                next[it].path == verified.entries[it].path && next[it].bytes.contentEquals(verified.entries[it].bytes)
            }) { "재패킹 검증 실패" }
            return packed
        }
    }
    private fun ByteBuffer.n(max: Int = MAX) = int.also { require(it in 0..max) }
    private fun ByteBuffer.wide() = long.also { require(it in 0..MAX.toLong()) }.toInt()
    private fun ByteBuffer.takeBytes(n: Int): ByteArray {
        require(n in 0..remaining())
        return ByteArray(n).also { get(it) }
    }
    private fun ByteBuffer.cstr(): String {
        val start = position()
        while (get().toInt()!=0) require(position()-start<=512)
        return LocalGameAdvisor.decode(array().copyOfRange(start,position()-1))
    }
    private fun ByteBuffer.fstr(): String {
        val bytes = takeBytes(n(513))
        require(bytes.isNotEmpty() && bytes.last()==0.toByte())
        return LocalGameAdvisor.decode(bytes.copyOf(bytes.size-1))
    }
    private fun ByteBuffer.align() { position((position()+15) and -16) }
    private fun expand(raw: ByteArray, size: Int, mode: Int): ByteArray {
        require(size in 1..MAX && raw.isNotEmpty())
        if (mode==0) { require(size==raw.size); return raw }
        val stream = when (mode) {
            2,3 -> BlockLZ4CompressorInputStream(raw.inputStream())
            10 -> InflaterInputStream(raw.inputStream())
            else -> error("지원하지 않는 압축 방식입니다.")
        }
        return stream.use {
            val result = ByteArray(size)
            java.io.DataInputStream(it).readFully(result)
            require(it.read()==-1)
            result
        }
    }
    fun read(bytes: ByteArray): Pack {
        require(bytes.size in 44..MAX)
        if (String(bytes,0,8,Charsets.US_ASCII)=="UnityFS\u0000") return unity(bytes)
        if (ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(bytes.size-44)==MAGIC) return pak(bytes)
        require(UnityText.inspect(bytes).isNotEmpty()) { "지원되는 Unity TextAsset 또는 Unreal PAK이 없습니다." }
        return Pack("Unity SerializedFile",listOf(Entry("SerializedFile",bytes))) { it.single().bytes }
    }
    private fun unity(bytes: ByteArray): Pack {
        val b = ByteBuffer.wrap(bytes)
        require(b.cstr()=="UnityFS")
        val version = b.int
        require(version in 6..8)
        val engine = b.cstr()
        val revision = b.cstr()
        require(b.wide()==bytes.size)
        val stored = b.n()
        val uncompressed = b.n(2*1024*1024)
        val flags = b.int
        require((flags and 63) in setOf(0,2,3) && flags and 0x40 != 0 && flags and 0x2ff.inv() == 0)
        if (version >= 7) b.align()
        val atEnd = flags and 128 != 0
        val dataStart = b.position()
        if (atEnd) b.position(bytes.size-stored)
        val info = ByteBuffer.wrap(expand(b.takeBytes(stored),uncompressed,flags and 63))
        if (atEnd) { b.position(dataStart); b.limit(bytes.size-stored) }
        if (flags and 512 != 0) b.align()
        val oldHash = info.takeBytes(16)
        require(oldHash.all { it.toInt()==0 }) { "별도 무결성 해시가 설정된 번들입니다." }
        val stream = ByteArrayOutputStream()
        repeat(info.n(1024)) {
            val out = info.n()
            val packed = info.n()
            val method = info.short.toInt() and 65535
            require((method and 63) in setOf(0,2,3) && method and 0x7f.inv()==0 && stream.size()+out<=MAX)
            stream.write(expand(b.takeBytes(packed),out,method and 63))
        }
        require(!b.hasRemaining())
        val data = stream.toByteArray()
        val attributes = mutableListOf<Int>()
        val ranges = mutableListOf<IntRange>()
        var total = 0
        val entries = List(info.n(2048)) {
            val start = info.wide()
            val length = info.wide()
            attributes += info.int
            val name = info.cstr()
            require(start+length<=data.size && length>0 && total+length<=MAX && name.isNotBlank())
            ranges.add(start until start+length)
            total += length
            Entry(name,data.copyOfRange(start,start+length))
        }
        require(!info.hasRemaining())
        var cursor=0
        for (r in ranges.sortedBy { it.first }) {
            require(r.first>=cursor && (cursor until r.first).all { data[it].toInt()==0 })
            cursor = r.last+1
        }
        require((cursor until data.size).all { data[it].toInt()==0 })
        val indexed = if (attributes.all { it == 0 || it == 4 })
            attributes.indices.filterTo(mutableSetOf()) { attributes[it] == 4 } else emptySet()
        return Pack("UnityFS $version",entries,indexed) { next -> buildUnity(next,attributes,version,engine,revision) }
    }

    internal fun buildUnity(entries: List<Entry>, attributes: List<Int>, version: Int, engine: String, revision: String): ByteArray {
        val raw = ByteArrayOutputStream()
        val offsets = entries.map { e ->
            while (raw.size()%16!=0) raw.write(0)
            raw.size().also { raw.write(e.bytes) }
        }
        val info = ByteArrayOutputStream()
        DataOutputStream(info).use { out ->
            out.write(ByteArray(16))
            out.writeInt(1)
            out.writeInt(raw.size()); out.writeInt(raw.size()); out.writeShort(0)
            out.writeInt(entries.size)
            entries.forEachIndexed { i,e ->
                out.writeLong(offsets[i].toLong()); out.writeLong(e.bytes.size.toLong())
                out.writeInt(attributes[i]); out.write(e.path.toByteArray()); out.writeByte(0)
            }
        }
        val result = ByteArrayOutputStream()
        val out = DataOutputStream(result)
        out.writeBytes("UnityFS\u0000"); out.writeInt(version)
        out.write(engine.toByteArray()); out.writeByte(0)
        out.write(revision.toByteArray()); out.writeByte(0)
        val pos = out.size()
        out.writeLong(0); out.writeInt(info.size()); out.writeInt(info.size()); out.writeInt(64)
        if (version>=7) while (out.size()%16!=0) out.writeByte(0)
        info.writeTo(out); raw.writeTo(out)
        return result.toByteArray().also { ByteBuffer.wrap(it).putLong(pos,it.size.toLong()) }
    }

    private fun sha(data: ByteArray) = MessageDigest.getInstance("SHA-1").digest(data)
    private const val MAGIC = 0x5A6F12E1
    private fun pak(bytes: ByteArray): Pack {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        b.position(bytes.size-44)
        require(b.int==MAGIC) { "UnityFS 또는 Unreal PAK 3~7 형식이 아닙니다." }
        val version = b.int
        require(version in 3..7)
        val offset = b.wide()
        val length = b.wide()
        val hash = b.takeBytes(20)
        val footer = if (version==7) 61 else if (version>=4) 45 else 44
        require(offset+length==bytes.size-footer)
        require((offset+length until bytes.size-44).all { bytes[it].toInt()==0 }) { "암호화 PAK 미지원" }
        require(sha(bytes.copyOfRange(offset,offset+length)).contentEquals(hash)) { "PAK 인덱스 손상" }
        b.position(offset); b.limit(offset+length)
        val mount = b.fstr()
        var total = 0
        var previous = 0
        val entries = List(b.n(2048)) {
            val path = b.fstr()
            val record = b.position()
            val pos = b.wide()
            val packed = b.wide()
            val size = b.wide()
            val codec = b.int
            require(codec in 0..1 && total+size<=MAX && pos>=previous)
            val digest = b.takeBytes(20)
            val blocks = if (codec==1) List(b.n(256)) { b.wide() to b.wide() } else emptyList()
            require(b.get().toInt()==0) { "삭제 또는 암호화된 항목" }
            val blockSize = b.n()
            val headerSize = b.position()-record
            val start = pos+headerSize
            require(start+packed<=offset && (pos until pos+8).all { bytes[it].toInt()==0 })
            require((8 until headerSize).all { bytes[record+it]==bytes[pos+it] })
            require((previous until pos).all { bytes[it].toInt()==0 })
            val data = bytes.copyOfRange(start,start+packed)
            require(sha(data).contentEquals(digest))
            previous = start+packed
            total+=size
            val plain = if (codec==0) { require(packed==size); data } else {
                val raw = ByteArrayOutputStream()
                val base = if (version>=5) pos else 0
                var cursor = start
                for ((from,to) in blocks) {
                    require(base+from==cursor && to>from && base+to<=previous)
                    raw.write(expand(bytes.copyOfRange(cursor,base+to),minOf(blockSize,size-raw.size()),10))
                    cursor=base+to
                }
                require(raw.size()==size && cursor==previous)
                raw.toByteArray()
            }
            Entry(path,plain)
        }
        require(!b.hasRemaining() && previous==offset)
        return Pack("Unreal PAK $version",entries) { next -> buildPak(next,version,mount) }
    }
    internal fun buildPak(entries: List<Entry>, version: Int, mount: String): ByteArray {
        val data = ByteArrayOutputStream()
        val index = ByteArrayOutputStream()
        fun ByteArrayOutputStream.number(v: Int) { write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()) }
        fun ByteArrayOutputStream.wide(v: Int) { number(v); number(0) }
        fun ByteArrayOutputStream.name(v: String) { val bytes=v.toByteArray(); number(bytes.size+1); write(bytes);write(0) }
        index.name(mount); index.number(entries.size)
        for (e in entries) {
            val digest=sha(e.bytes)
            fun ByteArrayOutputStream.header(pos: Int) {
                wide(pos);wide(e.bytes.size);wide(e.bytes.size);number(0);write(digest);write(0);number(0)
            }
            index.name(e.path); index.header(data.size())
            data.header(0); data.write(e.bytes)
        }
        val pos = data.size()
        index.writeTo(data)
        if (version==7) data.write(ByteArray(16))
        if (version>=4) data.write(0)
        data.number(MAGIC); data.number(version); data.wide(pos); data.wide(index.size()); data.write(sha(index.toByteArray()))
        return data.toByteArray()
    }
}
