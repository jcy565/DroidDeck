package com.droiddeck.launcher.files

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

/** Only local player data. Do not infer a container from an arbitrary extension or edit catalog-managed files. */
internal object UnityBundle {
    private val excluded = setOf("aa","addressables","cache","credentials","accounts","tokens")

    fun candidate(path: String): Boolean {
        if (path.substringAfterLast('.').lowercase() !in setOf("bundle","unity3d")) return false
        val parts = path.split('/')
        return parts.size >= 3 && parts.first().endsWith("_Data",true) &&
            parts[1].equals("StreamingAssets",true) && GameAgent.safe(path) &&
            parts.none { it.lowercase() in excluded }
    }

    fun checkLayout(root: File, path: String) {
        require(candidate(path))
        checkIntegrity(root,path)
    }

    fun isBundle(bytes: ByteArray) =
        bytes.size >= 8 && String(bytes,0,8,Charsets.US_ASCII) == "UnityFS\u0000"

    // Manual chat selections have no discovery list and can use nonstandard filenames.
    fun checkIfBundle(root: File, path: String, original: ByteArray) {
        if (isBundle(original))
            checkIntegrity(root,path)
    }

    private fun checkIntegrity(root: File, path: String) {
        val parts = path.split('/')
        require(parts.none { it.lowercase() in excluded }) { "관리되는 번들 경로는 변경하지 않아요." }
        val file = ContentTransactions.target(root,path)
        val base = if (candidate(path)) root.canonicalFile.resolve(parts.take(2).joinToString("/"))
            else root.canonicalFile
        fun absent(f: File) = Files.notExists(f.toPath(), NOFOLLOW_LINKS)
        require(listOf(".manifest",".sig",".hash",".crc").all {
            absent(File(file.path+it)) && absent(File(file.parentFile,file.nameWithoutExtension+it))
        }) { "외부 무결성 정보가 있는 번들은 지원하지 않아요." }
        var dir = requireNotNull(file.parentFile)
        while (true) {
            require(listOf("catalog.json","catalog.bin","catalog.hash").all { absent(File(dir,it)) }) {
                "카탈로그가 관리하는 번들은 지원하지 않아요."
            }
            if (dir == base) break
            dir = requireNotNull(dir.parentFile)
        }
    }

    fun read(root: File, path: String, bytes: ByteArray): EnginePack.Pack {
        checkLayout(root,path)
        require(bytes.size >= 44 && isBundle(bytes))
        return EnginePack.read(bytes).also { require(it.serialized.isNotEmpty()) }
    }
}
