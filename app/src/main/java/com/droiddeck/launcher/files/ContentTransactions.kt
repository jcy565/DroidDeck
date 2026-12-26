package com.droiddeck.launcher.files

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.*
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/** Fixed targets, journaled backups and verified recovery for resource patches and mod sets. */
internal object ContentTransactions {
    const val maxSize = 16 * 1024 * 1024
    val formats = setOf("png","bundle","unity3d","assets","pak","ini","cfg","json","sjson","settings","mo")
    data class Edit(val path: String, val original: ByteArray, val next: ByteArray)
    fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun target(root: File, path: String): File {
        require(root.isDirectory && !Files.isSymbolicLink(root.toPath()) && GameAgent.safe(path))
        val base = root.canonicalFile
        var file = base
        for (segment in path.split('/')) {
            file = File(file,segment)
            require(!Files.isSymbolicLink(file.toPath()))
        }
        require(file.canonicalFile == file && file.extension.lowercase() in formats &&
            Files.isRegularFile(file.toPath(),NOFOLLOW_LINKS))
        if (file.extension.equals("pak",true)) require(!File(file.parentFile,file.nameWithoutExtension+".sig").exists()) {
            "서명된 PAK은 변경할 수 없습니다."
        }
        return file
    }

    fun read(file: File, limit: Int = maxSize): ByteArray {
        val n = file.length()
        require(n in 1..limit.toLong() && Files.isRegularFile(file.toPath(),NOFOLLOW_LINKS))
        val data = ByteArray(n.toInt())
        Files.newInputStream(file.toPath(),NOFOLLOW_LINKS).use {
            java.io.DataInputStream(it).readFully(data)
            require(it.read() == -1)
        }
        return data
    }

    internal fun atomic(file: File, bytes: ByteArray, checkBefore: () -> Unit = {}) {
        val tmp = Files.createTempFile(file.parentFile!!.toPath(),".ddedit-",".tmp")
        try {
            FileOutputStream(tmp.toFile()).use { it.write(bytes); it.fd.sync() }
            if (file.exists() && Files.getFileStore(file.toPath()).supportsFileAttributeView("posix"))
                Files.setPosixFilePermissions(tmp,Files.getPosixFilePermissions(file.toPath(),NOFOLLOW_LINKS))
            checkBefore()
            Files.move(tmp,file.toPath(),ATOMIC_MOVE,REPLACE_EXISTING)
        } finally { Files.deleteIfExists(tmp) }
    }

    private fun replace(root: File, path: String, from: String, bytes: ByteArray, beforeWrite: () -> Unit = {}) {
        val f = target(root,path)
        atomic(f,bytes) {
            check(target(root,path) == f && hash(read(f)) == from) { "파일 변경 감지 · 다시 검토하세요." }
            beforeWrite()
        }
        check(read(target(root,path)).contentEquals(bytes)) { "저장 검증 실패" }
    }

    fun history(storage: File, root: File) = File(storage,"resource-" + KoreanProperties.digest(root.canonicalPath))
    fun records(storage: File, root: File): List<File> = history(storage,root).listFiles().orEmpty()
        .filter { it.isDirectory && !Files.isSymbolicLink(it.toPath()) && File(it,"record").isFile && !File(it,"restored").exists() }
        .sortedByDescending { File(it,"record").lastModified() }

    @Synchronized fun install(storage: File, root: File, edits: List<Edit>, title: String): File {
        require(edits.size in 1..12 && edits.distinctBy { it.path.lowercase() }.size == edits.size)
        require(edits.sumOf { it.original.size.toLong()+it.next.size } <= 2L*maxSize)
        edits.forEach { UnityBundle.checkIfBundle(root,it.path,it.original) }
        val history = history(storage,root)
        require((history.isDirectory || history.mkdirs()) && !Files.isSymbolicLink(history.toPath()))
        check(history.usableSpace > edits.sumOf { it.original.size.toLong()+it.next.size }+16777216)
        val folder = Files.createTempDirectory(history.toPath(),"change-").toFile()
        val rows = JSONArray()
        try {
            edits.forEachIndexed { i,e ->
                require(e.next.size in 1..maxSize && !e.original.contentEquals(e.next))
                require(read(target(root,e.path)).contentEquals(e.original)) { "원본이 바뀌었습니다." }
                val backup = File(folder,"$i.bak")
                atomic(backup,e.original)
                check(read(backup).contentEquals(e.original))
                rows.put(JSONObject().put("path",e.path).put("before",hash(e.original)).put("after",hash(e.next)))
            }
            val record = JSONObject().put("root",root.canonicalPath).put("title",title.take(128)).put("files",rows)
            atomic(File(folder,"record"),record.toString().toByteArray())
        } catch (e: Exception) { folder.deleteRecursively(); throw e }
        try {
            edits.forEach { edit ->
                replace(root,edit.path,hash(edit.original),edit.next) {
                    UnityBundle.checkIfBundle(root,edit.path,edit.original)
                }
            }
        } catch (e: Exception) {
            if (runCatching { restore(storage,root,folder) }.isFailure)
                throw IllegalStateException("적용 중 파일이 바뀌었습니다. 백업 보존 · 변경 기록 확인 필요",e)
            throw e
        }
        return folder
    }

    fun record(storage: File, root: File, folder: File): JSONObject {
        require(folder.canonicalFile.parentFile == history(storage,root).canonicalFile &&
            !Files.isSymbolicLink(folder.toPath()) && !File(folder,"restored").exists())
        return JSONObject(String(read(File(folder,"record"),32768),Charsets.UTF_8)).also {
            require(it.getString("root")==root.canonicalPath && it.getJSONArray("files").length() in 1..12)
        }
    }

    @Synchronized fun restore(storage: File, root: File, folder: File) {
        val rows = record(storage,root,folder).getJSONArray("files")
        val pending = mutableListOf<Int>()
        for (i in 0 until rows.length()) {
            val r = rows.getJSONObject(i)
            require(hash(read(File(folder,"$i.bak"))) == r.getString("before"))
            val digest = hash(read(target(root,r.getString("path"))))
            if (digest == r.getString("after")) pending.add(i)
            else require(digest == r.getString("before")) { "적용 후 변경됨 · 나중에 설치한 모드부터 제거하세요." }
        }
        for (i in pending.asReversed()) {
            val r = rows.getJSONObject(i)
            val bytes = read(File(folder,"$i.bak"))
            require(hash(bytes)==r.getString("before"))
            replace(root,r.getString("path"),r.getString("after"),bytes)
        }
        atomic(File(folder,"restored"),byteArrayOf(1))
    }
}
