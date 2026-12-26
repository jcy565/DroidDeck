package com.droiddeck.launcher.files

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN

/** Read-only recognition of Unity's managed EOS wrapper. Metadata identifies a layout,
 * not publisher authenticity or whether the game uses multiplayer. ECMA-335 II.22–25. */
internal object EosAssembly {
    fun matches(file: File): Boolean {
        if (file.name !in setOf("Epic.OnlineServices.dll", "com.Epic.OnlineServices.dll")) return false
        return try {
            val image = ByteBuffer.wrap(ContentTransactions.read(file, 8 * 1024 * 1024)).order(LITTLE_ENDIAN)
            metadata(image).hasIdentity(file.name)
        } catch (_: Exception) { false }
    }

    private fun ByteBuffer.u16(at: Int) = getShort(at).toInt() and 65535
    private fun ByteBuffer.region(start: Int, size: Int): ByteBuffer {
        require(start >= 0 && size in 1..(limit() - start))
        val view = duplicate()
        view.position(start)
        view.limit(start + size)
        return view.slice().order(LITTLE_ENDIAN)
    }

    private fun metadata(pe: ByteBuffer): ByteBuffer {
        val header = pe.getInt(60)
        require(header >= 64 && pe.getInt(header) == 0x4550 && pe.u16(header + 22) and 0x2000 != 0)
        val count = pe.u16(header + 6).also { require(it in 1..96) }
        val optional = pe.region(header + 24, pe.u16(header + 20))
        val dirs = if (optional.u16(0) == 0x20b) 112 else 96
        require(optional.getInt(dirs - 4) >= 15 && optional.getInt(dirs + 116) == 72)
        val sections = header + 24 + optional.limit()
        fun mapped(rva: Int, size: Int): ByteBuffer {
            require(rva > 0 && size > 0)
            val offset = (0 until count).mapNotNull { index ->
                val section = sections + 40 * index
                val base = pe.getInt(section + 12)
                val bytes = pe.getInt(section + 16)
                val raw = pe.getInt(section + 20)
                require(base > 0 && bytes >= 0)
                if (rva < base || rva.toLong() + size > base.toLong() + pe.getInt(section + 8)) null
                else {
                    require(raw >= sections + 40 * count && bytes <= pe.limit() - raw && rva - base <= bytes - size)
                    raw + (rva - base)
                }
            }.single()
            return pe.region(offset, size)
        }
        val cli = mapped(optional.getInt(dirs + 112), 72)
        require(cli.getInt(0) == 72 && cli.getInt(16) and 3 == 1)
        return mapped(cli.getInt(8), cli.getInt(12))
    }

    private fun ByteBuffer.hasIdentity(filename: String): Boolean {
        require(getInt(0) == 0x424a5342)
        val version = getInt(12)
        require(version in 4..256 && version % 4 == 0)
        var pos = 16 + version
        val count = u16(pos + 2).also { require(it in 2..16) }
        pos += 4
        val streams = mutableMapOf<String, IntRange>()
        repeat(count) {
            val start = getInt(pos)
            val size = getInt(pos + 4)
            require(start in 0 until limit() && size in 0..(limit() - start))
            pos += 8
            val end = (pos until pos + 32).first { get(it).toInt() == 0 }
            val name = (pos until end).map { get(it).toInt().toChar() }.joinToString("")
            require(streams.put(name, start until start + size) == null)
            pos = (end + 4) and -4
        }
        for (range in streams.values.sortedBy { it.first }) {
            require(range.first >= pos)
            pos = range.last + 1
        }
        fun stream(name: String) = streams.getValue(name).let { region(it.first, it.last + 1 - it.first) }
        val strings = stream("#Strings")
        val tables = stream("#~")
        val flags = tables.get(6).toInt()
        require(flags in 0..7)
        val s = 2 + 2 * (flags and 1)
        val g = 2 + (flags and 2)
        val b = 2 + ((flags and 4) shr 1)
        val valid = tables.getLong(8)
        var cursor = 24
        val rows = IntArray(64) { i ->
            if (valid and (1L shl i) == 0L) 0
            else tables.getInt(cursor).also { require(it in 0..500000); cursor += 4 }
        }
        require(rows[0] == 1 && rows[32] == 1 && rows[2] in 2..50000)
        fun width(bits: Int, vararg ids: Int) = if (ids.any { rows[it] >= (65536 shr bits) }) 4 else 2
        fun index(id: Int) = width(0, id)
        val type = width(2, 2, 1, 27)
        val method = width(1, 6, 10)
        val parent = width(2, 4, 8, 23)
        // Physical row sizes in table-id order through Assembly. Wide heaps and coded
        // indices are common in generated SDKs even when individual tables are small.
        val sizes = intArrayOf(
            2+s+3*g, width(2,0,26,35,1)+2*s, 4+2*s+type+index(4)+index(6), index(4),
            2+s+b, index(6), 8+s+b+index(8), index(8), 4+s, index(2)+type,
            width(3,2,1,26,6,27)+s+b, 2+parent+b,
            width(5,6,4,1,2,8,9,10,0,14,23,20,17,26,27,32,35,38,39,40,42,44,43)+width(3,6,10)+b,
            width(1,4,8)+b, 2+width(2,2,6,32)+b, 6+index(2), 4+index(4), b,
            index(2)+index(20), index(20), 2+s+type, index(2)+index(23), index(23), 2+s+b,
            2+index(6)+width(1,20,23), index(2)+2*method, s, b, 2+width(1,4,6)+s+index(26),
            4+index(4), 8, 4, 16+b+2*s
        )
        val offsets = IntArray(sizes.size) { i ->
            val start = cursor
            cursor += rows[i] * sizes[i]
            require(cursor <= tables.limit())
            start
        }
        fun equalsString(at: Int, expected: String): Boolean {
            val p = if (s == 2) tables.u16(at) else tables.getInt(at)
            return p in 1 until (strings.limit() - expected.length) && strings.get(p + expected.length).toInt() == 0 &&
                expected.indices.all { strings.get(p + it).toInt() == expected[it].code }
        }
        return equalsString(offsets[0] + 2, filename) &&
            equalsString(offsets[32] + 16 + b, filename.removeSuffix(".dll")) &&
            (1 until rows[2]).any {
                val name = offsets[2] + it * sizes[2] + 4
                equalsString(name, "PlatformInterface") && equalsString(name + s, "Epic.OnlineServices.Platform")
            }
    }
}
