package com.droiddeck.launcher.files

import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN

// Synthetic one-section managed DLL, with independently addressable metadata tables.
internal fun eosFixture(name: String, x64: Boolean = false, identity: String = name): ByteArray {
    val pe = ByteBuffer.allocate(1536).order(LITTLE_ENDIAN)
    val optional = if (x64) 240 else 224
    pe.putShort(0,0x5a4d).putInt(60,64).putInt(64,0x4550)
    pe.putShort(68,(if (x64) 0x8664 else 0x14c).toShort()).putShort(70,1)
    pe.putShort(84,optional.toShort()).putShort(86,0x2002)
    pe.putShort(88,if (x64) 0x20b else 0x10b)
    val section = 88 + optional
    pe.putInt(section-132,16).putInt(section-16,0x2000).putInt(section-12,72)
    pe.putInt(section+8,1024).putInt(section+12,0x2000).putInt(section+16,1024).putInt(section+20,512)
    pe.putInt(512,72).putShort(516,2).putShort(518,5).putInt(520,0x2048).putInt(524,512).putInt(528,1)
    pe.position(584)
    pe.putInt(0x424a5342).putShort(1).putShort(1).putInt(0).putInt(12).put("v4.0.30319\u0000\u0000".toByteArray())
    pe.putShort(0).putShort(4)
    pe.putInt(96).putInt(100).put("#~\u0000\u0000".toByteArray())
    pe.putInt(196).putInt(256).put("#Strings\u0000\u0000\u0000\u0000".toByteArray())
    pe.putInt(452).putInt(16).put("#GUID\u0000\u0000\u0000".toByteArray())
    pe.putInt(468).putInt(4).put("#Blob\u0000\u0000\u0000".toByteArray())
    pe.position(781)
    fun string(text: String): Short {
        val offset = pe.position() - 780
        pe.put(text.toByteArray()).put(0)
        return offset.toShort()
    }
    val module = string("$name.dll")
    val assembly = string(identity)
    val global = string("<Module>")
    val type = string("PlatformInterface")
    val namespace = string("Epic.OnlineServices.Platform")
    pe.position(680)
    pe.putInt(0).putInt(0x01000002).putLong(0x100000005L).putLong(0)
    pe.putInt(1).putInt(2).putInt(1)
    pe.putShort(0).putShort(module).putShort(1).putInt(0)
    pe.putInt(0).putShort(global).putInt(0).putShort(1).putShort(1)
    pe.putInt(1).putShort(type).putShort(namespace).putShort(0).putShort(1).putShort(1)
    pe.putInt(0x8004).putLong(1).putInt(0).putShort(0).putShort(assembly).putShort(0)
    return pe.array()
}
