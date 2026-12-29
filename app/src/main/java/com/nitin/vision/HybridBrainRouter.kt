package com.nitin.vision

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.*

/** Gemini -> local OpenAI-compatible VLM -> offline rules. */
object HybridBrainRouter {
    private val client = OkHttpClient()

    private fun online(c: Context): Boolean {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }

    suspend fun ask(c: Context, key: String, query: String, image: String? = null, system: String? = null): JSONObject {
        if (key.isNotEmpty() && online(c)) {
            try { return VisionBrain.askGemini(c, key, query, image, system) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) {}
        }
        try { return local(query, image, system ?: VisionBrain.BASE_PROMPT) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) {}
        return rules(query, system != null)
    }

    private suspend fun local(query: String, image: String?, system: String) = withContext(Dispatchers.IO) {
        val content: Any = if (image == null) query else JSONArray()
            .put(JSONObject().put("type", "text").put("text", query))
            .put(JSONObject().put("type", "image_url")
                .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$image")))
        val body = JSONObject().put("model", "qwen3-vl").put("messages", JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", content)))
        val req = Request.Builder().url("http://127.0.0.1:8080/v1/chat/completions")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(req).execute().use { r ->
            check(r.isSuccessful)
            val t = JSONObject(r.body!!.string()).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content")
            JSONObject(t.substring(t.indexOf('{'), t.lastIndexOf('}') + 1))
        }
    }

    private fun rules(q: String, agent: Boolean): JSONObject {
        if (agent) return JSONObject().put("action", "fail").put("target", "Koi AI model available nahi hai")
        val s = q.lowercase()
        val off = Regex("\\b(off|band)\\b").containsMatchIn(s)
        val action = when {
            "torch" in s || "flashlight" in s -> if (off) "torch_off" else "torch_on"
            "wifi" in s || "wi-fi" in s -> "wifi_settings"
            "bluetooth" in s -> "bluetooth_settings"
            "notification" in s -> "read_notifications"
            "home" in s -> "home"
            "back" in s -> "back"
            else -> ""
        }
        val actions = JSONArray()
        if (action.isNotEmpty()) actions.put(JSONObject().put("action", action))
        return JSONObject().put("speech", if (action.isEmpty()) "Offline mode mein ye command samajh nahi aayi." else "Offline mode: try kar raha hoon.")
            .put("actions", actions)
    }
}
