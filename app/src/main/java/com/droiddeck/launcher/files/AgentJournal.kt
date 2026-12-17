package com.droiddeck.launcher.files

import android.content.Context
import java.io.File
import org.json.JSONObject

internal class AgentJournal(context: Context, identity: String) {
    enum class State {
        QUEUED, SCANNING, PLANNING, WAITING_APPROVAL, APPLYING, VERIFYING,
        SUCCEEDED, FAILED, CANCELED, ROLLED_BACK
    }
    data class Pending(val id: String, val draft: ModStudio.Draft)
    private val prefs = context.getSharedPreferences("ai_chat_v1", Context.MODE_PRIVATE)
    private val key = KoreanProperties.digest(identity)
    private val slot = "task:$key"
    private fun enabled() = prefs.getInt("days:$key",7) > 0

    fun write(id: String, state: State, draft: ModStudio.Draft? = null) {
        if (!enabled()) return
        val data = JSONObject().put("id",id).put("state",state.name).put("time",System.currentTimeMillis())
        if (draft != null) {
            data.put("path",draft.path)
            data.put("after",KoreanProperties.digest(draft.preview.proposed))
            data.put("project",ModProjectStore.encode("",draft))
        }
        prefs.edit().putString(slot,data.toString()).apply()
    }

    fun resume(root: File): Pending? {
        val raw = prefs.getString(slot,null) ?: return null
        val data = JSONObject(raw)
        val id = data.getString("id")
        val state = State.valueOf(data.getString("state"))
        if (data.getLong("time") < System.currentTimeMillis() - prefs.getInt("days:$key",7)*86400000L || !enabled()) {
            clear()
            return null
        }
        if (state in setOf(State.QUEUED,State.SCANNING,State.PLANNING)) {
            write(id,State.CANCELED)
            return null
        }
        if (state !in setOf(State.WAITING_APPROVAL,State.APPLYING,State.VERIFYING)) return null
        if (!data.has("project")) {
            write(id,State.CANCELED)
            return null
        }
        val path = data.getString("path")
        require(GameAgent.safe(path))
        val current = ModStudio.readSource(root,path)
        if (state != State.WAITING_APPROVAL && KoreanProperties.digest(current) == data.getString("after")) {
            write(id,State.SUCCEEDED)
            return null
        }
        val draft = ModProjectStore.decode(data.getString("project"),path,current).draft
        write(id,State.WAITING_APPROVAL,draft)
        return Pending(id,draft)
    }

    fun clear() = prefs.edit().remove(slot).apply()
}
