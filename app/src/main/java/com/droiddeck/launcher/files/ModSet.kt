package com.droiddeck.launcher.files

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

internal object ModSet {
    data class Plan(val edits: List<ContentTransactions.Edit>, val lines: List<String>, val json: String)
    fun create(root: File, paths: List<String>, propose: (String,String)->String): Plan {
        require(paths.size in 1..12 && paths.distinct().size==paths.size)
        val items = JSONArray()
        paths.forEachIndexed { i,path ->
            val bytes = source(root,path)
            val original = LocalGameAdvisor.decode(bytes)
            GameAgent.allowContent(original)
            val draft = ModStudio.parse(path,original,propose(path,original))
            items.put(JSONObject().put("id","edit$i").put("priority",i).put("requires",JSONArray())
                .put("path",path).put("sha256",ContentTransactions.hash(bytes)).put("proposal",JSONObject(draft.proposal)))
        }
        return parse(root,JSONObject().put("format","DDMOD1").put("items",items).toString())
    }

    private fun source(root: File,path: String): ByteArray {
        require(ModStudio.supports(path))
        return ContentTransactions.read(ContentTransactions.target(root,path),65536)
    }

    fun parse(root: File, raw: String): Plan {
        require(raw.toByteArray().size<=524288)
        val doc=JSONObject(raw)
        require(doc.getString("format")=="DDMOD1")
        val array=doc.getJSONArray("items")
        require(array.length() in 1..12)
        val items=List(array.length()) { array.getJSONObject(it) }.sortedBy { it.getInt("priority") }
        require(items.distinctBy { it.getInt("priority") }.size==items.size) { "모드 우선순위 중복" }
        val original=linkedMapOf<String,ByteArray>()
        val pending=mutableMapOf<String,String>()
        val ids=mutableSetOf<String>()
        val owners=mutableMapOf<Triple<String,String,String>,String>()
        val lines=mutableListOf<String>()
        for (item in items) {
            val id=item.getString("id")
            require(id.matches(Regex("[a-zA-Z0-9_-]{1,64}")) && id !in ids)
            val req=item.getJSONArray("requires")
            require(req.length()<=12)
            val deps=List(req.length()) { req.getString(it) }
            require(ids.containsAll(deps)) { "필수 모드 누락 또는 순서 오류 · $id" }
            ids+=id
            val path=item.getString("path")
            val bytes=original.getOrPut(path) { source(root,path) }
            require(item.getString("sha256")==ContentTransactions.hash(bytes)) { "모드 대상 버전 불일치 · $path" }
            val text=pending[path] ?: LocalGameAdvisor.decode(bytes)
            GameAgent.allowContent(text)
            val proposal=item.getJSONObject("proposal")
            val preview=ModStudio.parse(path,text,proposal.toString()).preview
            for (change in preview.changes) {
                val key=Triple(path,proposal.optString("section").lowercase(),change.key.lowercase())
                val prior=owners.put(key,id)
                require(prior==null || prior in deps) { "설정 충돌 · $path / ${change.key} · $prior → $id" }
                lines+="$id · $path · ${proposal.optString("section")} / ${change.key} · ${change.before} → ${change.after}"
            }
            pending[path]=preview.proposed
        }
        val edits=original.map { (path,bytes) -> ContentTransactions.Edit(path,bytes,pending.getValue(path).toByteArray()) }
        require(edits.distinctBy { it.path.lowercase() }.size==edits.size && edits.none { it.original.contentEquals(it.next) })
        return Plan(edits,lines,doc.toString())
    }
}
