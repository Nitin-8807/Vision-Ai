package com.nitin.vision

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object VisionMemory {
    private const val PREF_NAME = "vision_memory_prefs"
    private const val KEY_HISTORY = "chat_history"
    private const val KEY_FACTS = "saved_facts"
    private const val MAX_HISTORY = 20

    fun addMessage(context: Context, role: String, text: String) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(KEY_HISTORY, "[]"))
        arr.put(JSONObject().apply {
            put("role", role)
            put("text", text)
        })
        while (arr.length() > MAX_HISTORY) {
            arr.remove(0)
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    fun getHistory(context: Context): JSONArray {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return JSONArray(prefs.getString(KEY_HISTORY, "[]"))
    }

    fun saveFact(context: Context, fact: String) {
        if (fact.isBlank()) return
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(KEY_FACTS, "[]"))
        arr.put(fact.trim())
        prefs.edit().putString(KEY_FACTS, arr.toString()).apply()
    }

    fun getFactsText(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(KEY_FACTS, "[]"))
        if (arr.length() == 0) return ""
        val sb = StringBuilder()
        for (i in 0 until arr.length()) {
            sb.append("- ").append(arr.optString(i)).append("\n")
        }
        return sb.toString()
    }

    fun clearAll(context: Context) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
