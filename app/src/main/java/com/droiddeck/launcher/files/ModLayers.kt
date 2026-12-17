package com.droiddeck.launcher.files

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import org.json.JSONArray
import org.json.JSONObject

internal object ModLayers {
    private fun manifest(dir: File, root: File, path: String) =
        File(dir, KoreanProperties.digest(root.canonicalPath + "\u0000" + path) + ".layers")

    private fun read(dir: File, root: File, path: String, current: String): JSONArray {
        val file = manifest(dir,root,path)
        if (!file.exists()) return JSONArray()
        require(!Files.isSymbolicLink(file.toPath()) && file.length() in 1..2_000_000L)
        val obj = JSONObject(file.readText())
        require(obj.getInt("schema") == 1 && obj.getString("target") == path)
        val layers = obj.getJSONArray("layers")
        val hash = KoreanProperties.digest(current)
        if (layers.length() == 0) return layers
        for (i in layers.length()-1 downTo 0) {
            val layer = layers.getJSONObject(i)
            if (layer.getString("after") == hash) return JSONArray().apply {
                for (j in 0..i) put(layers.getJSONObject(j))
            }
        }
        if (layers.getJSONObject(0).getString("before") == hash) return JSONArray()
        error("게임 파일 버전이 저장된 모드와 다릅니다. 기존 프로젝트와의 충돌을 확인하세요.")
    }

    fun summary(dir: File, root: File, path: String): String {
        val current = ModStudio.readSource(root,path)
        val layers = read(dir,root,path,current)
        return buildString {
            append("대상 SHA-256 ${KoreanProperties.digest(current).take(12)} · 활성 모드 ${layers.length()}개")
            for (i in 0 until layers.length()) {
                val row = layers.getJSONObject(i)
                append("\n${i+1}순위 · ${row.getString("id").take(8)} · ${row.getJSONArray("keys")}")
            }
            if (layers.length() > 0) append("\n나중에 적용한 변경이 우선합니다. 역순으로 제거하세요.")
        }
    }

    @Synchronized
    fun install(dir: File, backups: File, root: File, draft: ModStudio.Draft, id: String): File {
        require(id.matches(Regex("[a-zA-Z0-9-]{1,64}")))
        require(GameAgent.safe(draft.path))
        val source = ModStudio.readSource(root,draft.path)
        GameAgent.allowContent(source)
        require(source == draft.preview.original) { "파일 변경 감지 · 다시 미리보기 하세요." }
        require(ModStudio.parse(draft.path,source,draft.proposal).preview == draft.preview)
        val layers = read(dir,root,draft.path,source)
        require(layers.length() < 32) { "모드 32개 제한 · 기존 모드를 먼저 제거하세요." }
        require((0 until layers.length()).none { layers.getJSONObject(it).getString("id") == id })
        val dependency = if (layers.length() == 0) "" else layers.getJSONObject(layers.length()-1).getString("id")
        val after = draft.preview.proposed
        layers.put(JSONObject().put("id",id).put("requires",dependency).put("priority",layers.length()+1)
            .put("keys",JSONArray(draft.preview.changes.map { it.key }))
            .put("before",KoreanProperties.digest(source)).put("after",KoreanProperties.digest(after))
            .put("patch",JSONObject(draft.proposal)))
        val bytes = JSONObject().put("schema",1).put("target",draft.path).put("layers",layers).toString().toByteArray()
        require(bytes.size <= 2_000_000 && (dir.isDirectory || dir.mkdirs()))
        val tmp = Files.createTempFile(dir.toPath(),"layers-",".tmp")
        try {
            FileOutputStream(tmp.toFile()).use { it.write(bytes); it.fd.sync() }
            Files.move(tmp,manifest(dir,root,draft.path).toPath(),ATOMIC_MOVE,REPLACE_EXISTING)
        } finally { Files.deleteIfExists(tmp) }
        return GamePatchStore.apply(root,draft.path,source.toByteArray(),after.toByteArray(),backups)
    }
}
