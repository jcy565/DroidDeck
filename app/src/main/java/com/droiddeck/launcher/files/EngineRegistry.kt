package com.droiddeck.launcher.files

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.READ
import java.util.Locale

/** Evidence-based engine families. Path markers are hints, not confirmed identification. */
internal object EngineRegistry {
    data class Hint(val family: String, val path: String, val weight: Int)
    data class Rule(val family: String, val weight: Int, val matches: (String, String) -> Boolean)
    private val rules = listOf(
        Rule("Unity", 3) { p,n -> n == "unityplayer.dll" || n == "globalgamemanagers" || p.contains("_data/managed/") },
        Rule("Unity", 1) { p,n -> n.endsWith(".unity3d") || p.contains("/streamingassets/") },
        Rule("Unreal", 3) { p,n -> n.endsWith(".utoc") || n.endsWith(".ucas") || n.endsWith(".locres") || p.contains("/content/paks/") || n.endsWith(".uproject") },
        Rule("Godot", 3) { _,n -> n == "project.godot" || n.endsWith(".godot") },
        Rule("Godot", 1) { _,n -> n.endsWith(".pck") || n.endsWith(".tscn") || n.endsWith(".tres") },
        Rule("RPG Maker MV/MZ", 3) { p,n -> n in setOf("rpg_core.js","rpg_managers.js","rmmz_core.js","rmmz_managers.js") || p.endsWith("/data/mapinfos.json") },
        Rule("RPG Maker XP/VX/Ace", 3) { _,n -> n.endsWith(".rxdata") || n.endsWith(".rvdata") || n.endsWith(".rvdata2") || n.endsWith(".rgssad") || n.endsWith(".rgss2a") || n.endsWith(".rgss3a") },
        Rule("RPG Maker 2000/2003", 3) { _,n -> n == "rpg_rt.ldb" || n == "rpg_rt.lmt" },
        Rule("Ren'Py", 3) { p,n -> n.endsWith(".rpy") || n.endsWith(".rpyc") || n == "renpy.exe" || p.startsWith("renpy/") },
        Rule("Ren'Py", 1) { _,n -> n.endsWith(".rpa") },
        Rule("GameMaker", 2) { _,n -> n == "data.win" || n == "game.unx" || n == "game.ios" },
        Rule("Source/Source 2", 3) { _,n -> n == "gameinfo.txt" || n == "gameinfo.gi" || n == "tier0.dll" || n.endsWith("_dir.vpk") },
        Rule("id Tech", 2) { _,n -> n.endsWith(".pk3") || n.endsWith(".pk4") || n == "doom3.exe" },
        Rule("CryEngine", 3) { _,n -> n == "cryengine.dll" || n == "crysystem.dll" || n.endsWith(".cryproject") },
        Rule("Amazon Lumberyard/O3DE", 3) { _,n -> n == "azcore.dll" },
        Rule("Cocos2d", 3) { _,n -> n == "libcocos2d.dll" || n == "libcocos2d.so" || n == "cocos2d-x.dll" },
        Rule("Construct", 3) { _,n -> n == "c2runtime.js" || n == "c3runtime.js" },
        Rule("Defold", 3) { _,n -> n == "game.projectc" || n == "game.arci" || n == "game.arcd" },
        Rule("LÖVE", 2) { _,n -> n.endsWith(".love") || n == "love.dll" },
        Rule("MonoGame/XNA", 3) { _,n -> n == "monogame.framework.dll" || n == "microsoft.xna.framework.dll" },
        Rule("libGDX/JVM", 2) { _,n -> n == "gdx.dll" || n == "gdx.jar" || n == "gdx-natives.dll" },
        Rule("Adventure Game Studio", 2) { _,n -> n.endsWith(".ags") || n == "acwin.exe" },
        Rule("KiriKiri", 2) { _,n -> n.endsWith(".xp3") || n == "krkr.exe" },
        Rule("NScripter", 3) { _,n -> n == "nscript.dat" || n == "nscr_sec.dat" },
        Rule("TyranoScript", 3) { p,n -> n == "tyrano.js" || p.startsWith("tyrano/") },
        Rule("WOLF RPG Editor", 2) { _,n -> n.endsWith(".wolf") },
        Rule("RAGE", 2) { _,n -> n.endsWith(".rpf") || n == "rage.dll" },
        Rule("RE Engine", 3) { _,n -> n.startsWith("re_chunk_") && n.endsWith(".pak") },
        Rule("Frostbite", 2) { _,n -> n.endsWith(".sb") || n.endsWith(".toc") },
        Rule("Creation/Gamebryo", 3) { _,n -> n.endsWith(".bsa") || n.endsWith(".ba2") || n.endsWith(".esm") },
        Rule("Anvil", 1) { _,n -> n.endsWith(".forge") },
        Rule("Game archive (generic)", 1) { _,n -> n.endsWith(".jar") || n.endsWith(".zip") }
    )
    val extraExtensions = setOf("godot","tscn","tres","rpy","rpyc","rpa","rxdata","rvdata","rvdata2",
        "rgssad","rgss2a","rgss3a","ldb","lmt","win","unx","ios","vpk","pk3","pk4","cryproject",
        "uproject","arci","arcd","projectc","love","xnb","ags","xp3","wolf","rpf","sb","toc",
        "bsa","ba2","esm","forge","dat","js","gi","txt")
    fun hints(path: String): List<Hint> {
        val lower = path.lowercase(Locale.ROOT)
        val name = lower.substringAfterLast('/')
        return rules.filter { it.matches(lower, name) }.map { Hint(it.family,path,it.weight) }
    }

    /** Keep at most three distinct markers per family, regardless of game size. */
    class Inventory {
        private val found = linkedMapOf<String, MutableList<Hint>>()
        fun add(path: String): Boolean {
            val marks = hints(path)
            for (mark in marks) {
                val list = found.getOrPut(mark.family) { mutableListOf() }
                if (list.none { it.path == path }) {
                    list.add(mark)
                    list.sortByDescending { it.weight }
                    if (list.size > 3) list.removeAt(list.lastIndex)
                }
            }
            return marks.isNotEmpty()
        }
        fun report(): String = found.entries.sortedByDescending { (_, h) -> h.sumOf { it.weight } }
            .take(6).joinToString("; ") { (name, h) ->
                name + " (" + (if (h.sumOf { it.weight } >= 3) "강한 경로 단서" else "약한 경로 단서") +
                    "): " + h.take(2).joinToString(",") { it.path.take(85) }
            }.ifEmpty { "알 수 없는 엔진 · 공통 파일 도구 사용 가능" }
    }

    /** Only recognize signatures from a small bounded header; do not interpret executable code. */
    fun signature(bytes: ByteArray): String? {
        fun starts(s: String) = bytes.size >= s.length &&
            bytes.copyOfRange(0,s.length).contentEquals(s.toByteArray(Charsets.US_ASCII))
        fun little(offset: Int): Int? = if (bytes.size >= offset + 4)
            ByteBuffer.wrap(bytes,offset,4).order(ByteOrder.LITTLE_ENDIAN).int else null
        return when {
            starts("UnityFS\u0000") -> "UnityFS 번들"
            starts("GDPC") -> "Godot PCK 헤더"
            starts("RPA-") -> "Ren'Py RPA 헤더"
            starts("RGSSAD\u0000") -> "RPG Maker RGSS 아카이브"
            starts("FORM") && bytes.size >= 12 && String(bytes,8,4,Charsets.US_ASCII) == "GEN8" -> "GameMaker FORM/GEN8"
            little(0) == 0x55aa1234 -> "Valve VPK 헤더"
            starts("BSA\u0000") -> "Bethesda BSA 헤더"
            starts("BTDX") -> "Bethesda BA2 헤더"
            starts("XNB") && bytes.size >= 6 -> "XNA/MonoGame XNB 헤더"
            starts("PK\u0003\u0004") || starts("PK\u0005\u0006") -> "ZIP 호환 헤더"
            starts("-==--==--==--==-") -> "Unreal IoStore UTOC 헤더"
            bytes.size >= 16 && bytes.copyOfRange(0,16).contentEquals(byteArrayOf(14,20,116,117,103,74,3,-4,74,21,-112,-99,-61,55,127,27)) -> "Unreal LocRes 헤더"
            else -> null
        }
    }

    /** Header fields only, with explicit bounds; unknown versions remain signature-only. */
    fun headerFacts(bytes: ByteArray, fileSize: Long): String {
        val sig = signature(bytes) ?: return "미확인"
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fun u32(offset: Int) = b.getInt(offset).toLong() and 0xffffffffL
        val detail = when {
            sig == "Godot PCK 헤더" && bytes.size >= 20 -> {
                val version = u32(4)
                val engine = listOf(u32(8), u32(12), u32(16))
                if (version in 1L..4L && engine.all { it <= 1000 }) {
                    val flags = if (version >= 2 && bytes.size >= 24) u32(20) else 0L
                    " · 팩 v$version · 엔진 " + engine.joinToString(".") +
                        if (flags and 1L != 0L) " · 디렉터리 암호화 표시 (접근하지 않음)" else ""
                } else " · 헤더 버전 미확인"
            }
            sig == "Valve VPK 헤더" && bytes.size >= 12 -> {
                val version = u32(4)
                val header = when (version) { 1L -> 12L; 2L -> 28L; else -> 0L }
                val tree = u32(8)
                if (header > 0 && fileSize >= header && tree <= fileSize - header)
                    " · v$version · 디렉터리 바이트 $tree" else " · 헤더 구조 미검증"
            }
            sig == "Bethesda BA2 헤더" && bytes.size >= 24 -> {
                val type = String(bytes,8,4,Charsets.US_ASCII)
                val offset = b.getLong(16)
                if (type in setOf("GNRL","DX10") && offset in 24L..fileSize)
                    " · v" + u32(4) + " · $type · 선언 파일 수 " + u32(12) else " · 헤더 구조 미검증"
            }
            sig == "Bethesda BSA 헤더" && bytes.size >= 36 -> {
                val version = u32(4)
                if (version in 103L..105L && u32(8) in 36L..fileSize)
                    " · v$version · 선언 폴더 " + u32(16) + " · 선언 파일 " + u32(20) else " · 헤더 구조 미검증"
            }
            else -> ""
        }
        return sig + detail
    }

    fun inspect(root: File, path: String, checkpoint: () -> Unit): String {
        require(GameAgent.safe(path) && !Files.isSymbolicLink(root.toPath()))
        val file = File(root.canonicalFile,path)
        require(file.canonicalFile == file && Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS))
        val marker = hints(path).joinToString(",") { it.family }.ifEmpty { "없음" }
        return Files.newByteChannel(file.toPath(), READ, NOFOLLOW_LINKS).use { ch ->
            checkpoint()
            val count = minOf(ch.size(),64L).toInt()
            val b = ByteBuffer.allocate(count)
            while (b.hasRemaining()) { checkpoint(); require(ch.read(b) > 0) }
            val sig = headerFacts(b.array(), ch.size())
            "경로 단서: $marker · 헤더: " + sig +
                " · " + ch.size() + " bytes · 식별만 수행, 추출/수정 지원을 의미하지 않음"
        }
    }
}
