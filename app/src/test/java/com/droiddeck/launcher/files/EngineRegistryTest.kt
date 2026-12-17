package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class EngineRegistryTest {
    @Test fun familiesAndUnknownFallback() {
        val samples = mapOf(
            "UnityPlayer.dll" to "Unity", "Content/Paks/game.utoc" to "Unreal",
            "project.godot" to "Godot", "www/js/rmmz_core.js" to "RPG Maker MV/MZ",
            "game/scripts.rpyc" to "Ren'Py", "data.win" to "GameMaker",
            "game_dir.vpk" to "Source/Source 2", "pak0.pk3" to "id Tech",
            "CrySystem.dll" to "CryEngine", "game.projectc" to "Defold",
            "game.love" to "LÖVE", "MonoGame.Framework.dll" to "MonoGame/XNA",
            "re_chunk_000.pak" to "RE Engine", "assets.ba2" to "Creation/Gamebryo",
            "game.xp3" to "KiriKiri", "game.rpf" to "RAGE"
        )
        for ((path, family) in samples) assertTrue(path, EngineRegistry.hints(path).any { it.family == family })
        val inventory = EngineRegistry.Inventory()
        assertFalse(inventory.add("unknown.bin"))
        assertTrue(inventory.report().contains("알 수 없는 엔진"))
        repeat(20) { inventory.add("folder$it/file.pck") }
        inventory.add("project.godot")
        assertTrue(inventory.report().contains("project.godot"))
    }

    @Test fun headerFactsDoNotClaimExtraction() {
        val godot = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .put("GDPC".toByteArray()).putInt(2).putInt(4).putInt(3).putInt(0).putInt(1).array()
        assertTrue(EngineRegistry.headerFacts(godot, 1000).contains("4.3.0"))
        assertTrue(EngineRegistry.headerFacts(godot, 1000).contains("암호화 표시"))
        val vpk = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x55aa1234).putInt(1).putInt(20).array()
        assertTrue(EngineRegistry.headerFacts(vpk, 32).contains("디렉터리 바이트 20"))
        assertTrue(EngineRegistry.headerFacts(vpk, 12).contains("미검증"))
        val ba2 = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .put("BTDX".toByteArray()).putInt(1).put("GNRL".toByteArray()).putInt(9).putLong(100).array()
        assertTrue(EngineRegistry.headerFacts(ba2, 200).contains("파일 수 9"))
        assertTrue(EngineRegistry.headerFacts(ba2, 24).contains("미검증"))
        assertNull(EngineRegistry.signature(byteArrayOf(1,2,3)))
    }
}
