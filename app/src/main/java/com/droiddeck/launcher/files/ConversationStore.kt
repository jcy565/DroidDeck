package com.droiddeck.launcher.files

import android.content.Context
import org.json.JSONArray

internal class ConversationStore(context: Context, identity: String) {
    private val prefs = context.getSharedPreferences("ai_chat_v1", Context.MODE_PRIVATE)
    private val key = KoreanProperties.digest(identity)
    var days: Int
        get() = prefs.getInt("days:$key", 7)
        set(value) {
            prefs.edit().putInt("days:$key", value).apply()
            if (value == 0) clear()
        }

    fun load(): List<Pair<String, String>> = runCatching {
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

    fun append(role: String, body: String) {
        if (days == 0) return
        val old = runCatching { JSONArray(prefs.getString(key, "[]") ?: "[]") }.getOrDefault(JSONArray())
        val next = JSONArray()
        for (i in (old.length() - 59).coerceAtLeast(0) until old.length()) next.put(old.get(i))
        next.put(JSONArray().put(System.currentTimeMillis()).put(role).put(body.take(4096)))
        prefs.edit().putString(key, next.toString()).apply()
    }
    fun clear() = prefs.edit().remove(key).apply()
}
