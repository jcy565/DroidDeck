package com.droiddeck.launcher.files

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.util.zip.ZipFile
import org.json.JSONObject

internal object SteamBridge {
    data class Item(val id: String, val name: String, val mod: String, val deps: List<String>, val data: File?)
    fun workshop(root: File, app: Int): List<Item> {
        require(app>0 && !Files.isSymbolicLink(root.toPath()))
        val common=root.canonicalFile.parentFile ?: return emptyList()
        if (!common.name.equals("common",true) || !common.parentFile!!.name.equals("steamapps",true)) return emptyList()
        val content=File(common.parentFile,"workshop/content/$app")
        if (content.canonicalFile!=content || !content.isDirectory) return emptyList()
        val out=mutableListOf<Item>()
        Files.newDirectoryStream(content.toPath()).use { stream ->
            for (dir in stream.asSequence().take(256)) {
                AiGameGate.check()
                val id=dir.fileName.toString()
                if (!id.matches(Regex("[1-9][0-9]{0,19}")) || !Files.isDirectory(dir,NOFOLLOW_LINKS)) continue
                val files=Files.newDirectoryStream(dir).use { it.asSequence().take(64)
                    .filter { p -> Files.isRegularFile(p,NOFOLLOW_LINKS) }.map { p -> p.toFile() }.toList() }
                val manifest=files.singleOrNull { it.name.endsWith(".ddmod.json",true) }
                val jar=files.singleOrNull { it.extension.equals("jar",true) }
                val meta=if (app==646570 && jar!=null && jar.length() in 1L..67108864L) runCatching {
                    ZipFile(jar).use { zip ->
                        val entry=requireNotNull(zip.getEntry("ModTheSpire.json"))
                        require(entry.size in 2L..65536L)
                        val bytes=ByteArray(entry.size.toInt())
                        zip.getInputStream(entry).use { input -> java.io.DataInputStream(input).readFully(bytes); require(input.read()==-1) }
                        JSONObject(LocalGameAdvisor.decode(bytes))
                    }
                }.getOrNull() else null
                val deps=meta?.optJSONArray("dependencies")
                out+=Item(id,meta?.optString("name")?.take(100) ?: (jar?.name ?: id),
                    meta?.optString("modid")?.take(80).orEmpty(),List(minOf(50,deps?.length() ?: 0)) { deps!!.optString(it).take(80) },manifest)
            }
        }
        return out.sortedBy { it.id }
    }

    fun readMod(root: File, app: Int, item: Item): ModSet.Plan {
        val file=requireNotNull(workshop(root,app).single { it.id==item.id }.data)
        require(file==item.data && file.canonicalFile==file)
        return ModSet.parse(root,LocalGameAdvisor.decode(ContentTransactions.read(file,524288)))
    }

    private val dirs=listOf("saves","moddedSaves","preferences","moddedPreferences")
    private fun slot(root: File, app: Int,path: String): File {
        require(app==646570 && !Files.isSymbolicLink(root.toPath()))
        val parts=path.split('/')
        require(parts.size==2 && parts[0] in dirs && parts[1].matches(Regex("[A-Za-z0-9_-]{1,80}(?:[.]autosave)?")))
        val f=File(root.canonicalFile,path)
        require(f.canonicalFile==f && Files.isRegularFile(f.toPath(),NOFOLLOW_LINKS))
        return f
    }
    fun slots(root: File,app: Int): List<String> {
        if (app!=646570) return emptyList()
        return dirs.flatMap { dir ->
            val d=File(root.canonicalFile,dir)
            if (!Files.isDirectory(d.toPath(),NOFOLLOW_LINKS)) emptyList() else
                Files.newDirectoryStream(d.toPath()).use { entries -> entries.asSequence().take(128)
                    .map { "$dir/${it.fileName}" }.filter { runCatching { slot(root,app,it) }.isSuccess }.toList() }
        }.sorted()
    }
    private fun dir(storage: File,root: File, app: Int,path: String): File =
        File(storage,"slots/"+KoreanProperties.digest("$app\n${root.canonicalPath}\n$path"))

    fun backups(storage: File,root: File,app: Int,path: String) = dir(storage,root,app,path)
        .listFiles().orEmpty().filter { it.name.matches(Regex("[0-9a-f]{64}")) }.sortedByDescending { it.lastModified() }
    private fun read(f: File)=ContentTransactions.read(f,4194304)
    fun fingerprint(root: File,app: Int,path: String)=ContentTransactions.hash(read(slot(root,app,path)))
    @Synchronized fun backup(storage: File,root: File,app: Int,path: String): String {
        val bytes=read(slot(root,app,path))
        val hash=ContentTransactions.hash(bytes)
        val folder=dir(storage,root,app,path)
        require(folder.isDirectory || folder.mkdirs())
        val dest=File(folder,hash)
        if (!dest.exists()) ContentTransactions.atomic(dest,bytes)
        require(read(dest).contentEquals(bytes))
        return hash
    }
    @Synchronized fun restore(storage: File,root: File,app: Int,path: String,copy: File,current: String) {
        require(copy in backups(storage,root,app,path))
        val bytes=read(copy)
        require(ContentTransactions.hash(bytes)==copy.name && current!=copy.name)
        val target=slot(root,app,path)
        require(backup(storage,root,app,path)==current) { "세이브 변경 감지" }
        ContentTransactions.atomic(target,bytes) { require(fingerprint(root,app,path)==current) }
        require(fingerprint(root,app,path)==copy.name)
    }
}
