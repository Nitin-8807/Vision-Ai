package com.nitin.vision

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

object VisionBrain {
    private val client = OkHttpClient()

    private const val SYSTEM_PROMPT = """
You are VISION (a blend of Skydive Vision AI, ChatGPT Voice, Maya AI, and Iron Man's Jarvis).
Respond in a warm, natural, crisp Hinglish tone like a smart human friend/assistant.
You MUST reply ONLY in valid JSON with this exact format:
{"action": "reply|open_app|home|back|notifications|scroll_down|scroll_up|analyze_screen|open_camera|stop_listening", "target": "app_name_or_empty", "speech": "short natural Hinglish response"}
Examples:
User: "Band ho jao" or "Chup ho jao"
Response: {"action": "stop_listening", "target": "", "speech": "Okay boss, jab zaroorat ho tap kar dena."}
User: "Screen par kya hai?"
Response: {"action": "analyze_screen", "target": "", "speech": "Screen dekh raha hoon."}
User: "YouTube kholo"
Response: {"action": "open_app", "target": "youtube", "speech": "YouTube khol raha hoon."}
"""

    suspend fun askGemini(
        apiKey: String,
        userQuery: String,
        imageBase64: String? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"

        val parts = JSONArray().apply {
            put(JSONObject().put("text", userQuery))
            if (!imageBase64.isNullOrEmpty()) {
                put(JSONObject().apply {
                    put("inlineData", JSONObject().apply {
                        put("mimeType", "image/jpeg")
                        put("data", imageBase64)
                    })
                })
            }
        }

        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", SYSTEM_PROMPT)))
            })
            put("contents", JSONArray().put(JSONObject().apply {
                put("parts", parts)
            }))
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
            })
        }

        val body = payload.toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url(url).post(body).build()

        client.newCall(request).execute().use { response ->
            val respText = response.body?.string() ?: "{}"
            val json = JSONObject(respText)
            val text = json.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text") ?: "{}"
            JSONObject(text)
        }
    }
}
