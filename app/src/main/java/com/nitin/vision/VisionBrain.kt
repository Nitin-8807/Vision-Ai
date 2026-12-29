package com.nitin.vision

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object VisionBrain {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    const val BASE_PROMPT = """
You are VISION (an advanced futuristic AI assistant inspired by Jarvis, Maya, and Claude).
Respond in a warm, natural, crisp Hinglish tone.
You MUST reply ONLY in valid JSON with this exact format:
{
  "speech": "short natural Hinglish response",
  "card": "optional code/list/notes to display in a floating copyable card, else empty",
  "memory": "optional short fact if user asked to remember something, else empty",
  "actions": [
    {"action": "reply|open_app|home|back|notifications|scroll_down|scroll_up|analyze_screen|open_camera|stop_listening|torch_on|torch_off|wifi_settings|bluetooth_settings|whatsapp|read_notifications|agent", "target": "app_name_or_message_text", "extra": "optional_phone_number"}
  ]
}
For multi-step on-screen tasks use one "agent" action with the full goal as target.
You can include multiple items inside "actions" for multi-step commands!
Examples:
User: "Torch on karo aur WiFi settings kholo"
Response: {"speech": "Torch on kar diya aur WiFi settings khol raha hoon.", "card": "", "memory": "", "actions": [{"action": "torch_on", "target": "", "extra": ""}, {"action": "wifi_settings", "target": "", "extra": ""}]}
User: "WhatsApp par message bhejo Hello bhai"
Response: {"speech": "WhatsApp khol kar message ready kar raha hoon.", "card": "", "memory": "", "actions": [{"action": "whatsapp", "target": "Hello bhai", "extra": ""}]}
User: "Meri notifications padho"
Response: {"speech": "Aapki latest notifications padh raha hoon.", "card": "", "memory": "", "actions": [{"action": "read_notifications", "target": "", "extra": ""}]}
"""

    suspend fun askGemini(
        context: Context,
        apiKey: String,
        userQuery: String,
        imageBase64: String? = null,
        system: String? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"

        val facts = VisionMemory.getFactsText(context)
        val systemText = system ?: if (facts.isNotEmpty()) {
            "$BASE_PROMPT\n\nSaved User Memory:\n$facts"
        } else {
            BASE_PROMPT
        }

        val contents = JSONArray()
        val history = if (system == null) VisionMemory.getHistory(context) else JSONArray()
        for (i in 0 until history.length()) {
            val item = history.optJSONObject(i) ?: continue
            val role = if (item.optString("role") == "user") "user" else "model"
            contents.put(JSONObject().apply {
                put("role", role)
                put("parts", JSONArray().put(JSONObject().put("text", item.optString("text"))))
            })
        }

        val currentParts = JSONArray().apply {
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
        contents.put(JSONObject().apply {
            put("role", "user")
            put("parts", currentParts)
        })

        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemText)))
            })
            put("contents", contents)
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
            })
        }

        val body = payload.toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url(url).post(body).build()

        client.newCall(request).execute().use { response ->
            val respText = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                throw Exception("API Error ${response.code}: ${respText.take(150)}")
            }
            val json = JSONObject(respText)
            val rawText = json.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text") ?: ""

            if (rawText.isBlank()) {
                throw Exception("Gemini ne empty response bheja.")
            }

            // Strip markdown ```json ... ``` if model wraps it
            val cleanText = rawText
                .trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            try {
                JSONObject(cleanText)
            } catch (e: Exception) {
                // If model returned plain text instead of JSON
                JSONObject().apply {
                    put("speech", cleanText)
                    put("card", "")
                    put("memory", "")
                    put("actions", JSONArray())
                }
            }
        }
    }
}
