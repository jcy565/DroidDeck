package com.droiddeck.launcher.files

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Little-endian player SerializedFile, indexed TextAsset (class 49) only. */
internal object UnityText {
    data class Text(val name: String, val bytes: ByteArray, val replace: (ByteArray) -> ByteArray)
    private data class Record(val id: Long,val meta: Int,val offset: Int,val size: Int,val type: Int)
    fun inspect(data: ByteArray): List<Text> {
        val b = ByteBuffer.wrap(data)
        val v = b.getInt(8)
        require(v in 17..22 && b.get(16).toInt()==0)
        val big = v==22
        val header = if (big) 48 else 20
        val end = header+b.getInt(if (big) 20 else 0)
        require(if (big) b.getLong(24)==data.size.toLong() else b.getInt(4)==data.size)
        val base = if (big) b.getLong(32).also { require(it in 48L..data.size.toLong()) }.toInt() else b.getInt(12)
        require(end in header..data.size && base in end..data.size)
        b.order(ByteOrder.LITTLE_ENDIAN); b.limit(end); b.position(header)
        while (b.get().toInt()!=0) require(b.position()<header+128)
        require(b.int>=0)
        val tree = b.get().toInt().also { require(it in 0..1) }==1
        fun count(max: Int=65536) = b.int.also { require(it in 0..max) }
        fun skip(n: Int) { require(n in 0..b.remaining()); b.position(b.position()+n) }
        val classes = List(count(4096)) {
            val type = b.int
            skip(3)
            if (type==114) skip(16)
            skip(16)
            if (tree) {
                val nodes=count()
                val strings=count(data.size)
                skip(nodes*(if (v>=19) 32 else 24)+strings)
                if (v>=21) skip(count()*4)
            }
            type
        }
        val objects = List(count()) {
            skip((4-b.position()%4)%4)
            val id=b.long
            val meta=b.position()
            val offset=if (big) b.long.also { require(it in 0..data.size.toLong()) }.toInt() else count(data.size)
            val size=count(data.size)
            require(base+offset+size<=data.size)
            Record(id,meta,offset,size,classes[count(classes.lastIndex)])
        }.sortedBy { it.offset }
        require(objects.distinctBy { it.id }.size==objects.size)
        require(objects.zipWithNext().all { (a,c) -> a.offset+a.size<=c.offset })
        val assets = objects.filter { it.type == 49 }
        val texts = assets.take(512).filter { it.size in 9..1049000 }.mapNotNull { obj ->
            val start=base+obj.offset
            val r=ByteBuffer.wrap(data,start,obj.size).order(ByteOrder.LITTLE_ENDIAN)
            val nameSize=r.int
            if (nameSize !in 1..240 || nameSize+8>obj.size) return@mapNotNull null
            val name = LocalGameAdvisor.decode(ByteArray(nameSize).also { r.get(it) })
            if (!GameAgent.safe(name) || '/' in name) return@mapNotNull null
            if ('.' in name && name.substringAfterLast('.').lowercase() !in LanguageTable.formats)
                return@mapNotNull null
            val sizeField=(r.position()+3) and -4
            if (sizeField+4>start+obj.size) return@mapNotNull null
            val n=r.getInt(sizeField)
            val payload=sizeField+4
            if (n !in 1..1048576 || start+obj.size-payload-n !in 0..3) return@mapNotNull null
            val raw=data.copyOfRange(payload,payload+n)
            val path = if ('.' in name) name else LanguageTable.extensionlessPath(name, raw)
            if (assets.size > 512 && '.' !in name && !path.endsWith(".json")) return@mapNotNull null
            name to Text(path,raw) { replacement ->
                require(replacement.size in 1..1048576)
                val size=((payload-start+replacement.size+3) and -4)
                val delta=(((size-obj.size)+7) and -8).coerceAtLeast(0)
                val result=ByteArray(data.size+delta)
                data.copyInto(result,0,0,payload)
                replacement.copyInto(result,payload)
                data.copyInto(result,start+obj.size+delta,start+obj.size)
                val write=ByteBuffer.wrap(result)
                if (big) write.putLong(24,result.size.toLong()) else write.putInt(4,result.size)
                write.order(ByteOrder.LITTLE_ENDIAN)
                write.putInt(sizeField,replacement.size)
                write.putInt(obj.meta+if (big) 8 else 4,size)
                for (other in objects.filter { it.offset>obj.offset }) {
                    if (big) write.putLong(other.meta,(other.offset+delta).toLong())
                    else write.putInt(other.meta,other.offset+delta)
                }
                val reread=inspect(result)
                require(reread.single { it.name==path }.bytes.contentEquals(replacement))
                result
            }
        }
        // Inferring different extensions must not make duplicate Unity names look unique.
        val originalNames = texts.groupingBy { it.first.lowercase() }.eachCount()
        val paths = texts.groupingBy { it.second.name.lowercase() }.eachCount()
        return texts.mapNotNull { (name, text) ->
            text.takeIf { originalNames[name.lowercase()] == 1 && paths[it.name.lowercase()] == 1 }
        }
    }
}
