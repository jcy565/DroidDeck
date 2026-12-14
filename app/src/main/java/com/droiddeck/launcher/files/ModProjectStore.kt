package com.droiddeck.launcher.files

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import org.json.JSONObject

/** Saved AI proposals, not executable mods. Always validate against the current game file. */
internal object ModProjectStore {
    data class Project(val request: String, val draft: ModStudio.Draft)
    private fun file(dir: File, root: File, path: String) =
        File(dir, KoreanProperties.digest(root.canonicalPath + "\u0000" + path) + ".json")

    internal fun encode(request: String, draft: ModStudio.Draft): String {
        require(request.length <= 1000 && draft.proposal.isNotBlank())
        val validated = ModStudio.parse(draft.path, draft.preview.original, draft.proposal)
        require(validated.preview == draft.preview)
        return JSONObject().put("schema", 1).put("path", draft.path)
            .put("sourceSha", KoreanProperties.digest(draft.preview.original))
            .put("request", request).put("proposal", draft.proposal).toString()
    }

    internal fun decode(raw: String, path: String, original: String): Project {
        require(raw.length <= 100000)
        val json = JSONObject(raw)
        require(json.getInt("schema") == 1 && json.getString("path") == path)
        require(json.getString("sourceSha") == KoreanProperties.digest(original)) {
            "게임 원본이 변경되어 저장된 모드를 다시 검토해야 합니다."
        }
        val request = json.getString("request")
        require(request.length <= 1000)
        return Project(request, ModStudio.parse(path, original, json.getString("proposal")).copy(provider = "저장된 초안"))
    }

    fun exists(dir: File, root: File, path: String) = file(dir, root, path).isFile

    fun save(dir: File, root: File, request: String, draft: ModStudio.Draft) {
        val current = ModStudio.readSource(root, draft.path)
        require(current == draft.preview.original) { "원본이 변경되었습니다." }
        check(dir.isDirectory || dir.mkdirs())
        val target = file(dir, root, draft.path)
        val bytes = encode(request, draft).toByteArray(Charsets.UTF_8)
        require(bytes.size <= 100000)
        val tmp = Files.createTempFile(dir.toPath(), "draft-", ".tmp")
        try {
            FileOutputStream(tmp.toFile()).use { it.write(bytes); it.fd.sync() }
            Files.move(tmp, target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally { Files.deleteIfExists(tmp) }
    }

    fun load(dir: File, root: File, path: String): Project {
        val target = file(dir, root, path)
        require(target.isFile && target.length() <= 100000)
        return decode(target.readText(Charsets.UTF_8), path, ModStudio.readSource(root, path))
    }
}
