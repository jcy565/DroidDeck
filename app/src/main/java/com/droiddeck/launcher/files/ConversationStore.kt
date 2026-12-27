package com.droiddeck.launcher.files

import android.content.Context
import org.json.JSONArray

internal class ConversationStore(context: Context, identity: String) {
    private val prefs = context.getSharedPreferences("ai_chat_v1", Context.MODE_PRIVATE)
    val key = KoreanProperties.digest(identity)
    var days: Int
        get() = prefs.getInt("days:$key", 7)
        set(value) = synchronized(prefs) {
            val edit = prefs.edit().putInt("days:$key", value)
            if (value == 0) edit.remove("pending:$key").remove(key)
            edit.apply()
        }

    var pending: Boolean
        get() = prefs.getBoolean("pending:$key",false)
        set(value) { prefs.edit().putBoolean("pending:$key",value).apply() }

    fun load(): List<Pair<String, String>> = synchronized(prefs) { readRows() }

    private fun readRows(): List<Pair<String, String>> = runCatching {
        val rows = JSONArray(prefs.getString(key, "[]") ?: "[]")
        val cutoff = System.currentTimeMillis() - days * 86400000L
        val live = JSONArray()
        val result = buildList<Pair<String, String>> {
            for (i in 0 until rows.length()) {
                val row = rows.getJSONArray(i)
                if (days > 0 && row.getLong(0) >= cutoff) {
                    live.put(row)
                    add(row.getString(1) to row.getString(2))
                }
            }
        }
        if (live.length() != rows.length()) prefs.edit().putString(key, live.toString()).apply()
        result
    }.getOrElse { emptyList() }

    fun append(role: String, body: String) { appendRows(listOf(role to body)) }

    // Return whether the current retention policy accepted this pair. A completed
    // answer remains in the service result when history storage is disabled.
    fun saveReply(question: String, answer: String, role: String = "DroidDeck AI · 답변"): Boolean =
        appendRows(listOf("나" to question,role to answer),complete = true)

    private fun appendRows(rows: List<Pair<String,String>>, complete: Boolean = false): Boolean = synchronized(prefs) {
        if (days == 0) return@synchronized false
        val old = runCatching { JSONArray(prefs.getString(key, "[]") ?: "[]") }.getOrDefault(JSONArray())
        val next = JSONArray()
        for (i in (old.length() + rows.size - 60).coerceAtLeast(0) until old.length()) next.put(old.get(i))
        for ((role,body) in rows) next.put(JSONArray().put(System.currentTimeMillis()).put(role).put(body.take(4096)))
        val edit = prefs.edit().putString(key, next.toString())
        if (complete) edit.remove("pending:$key")
        edit.apply()
        true
    }
    fun clear() = synchronized(prefs) { prefs.edit().remove("pending:$key").remove(key).apply() }
}
