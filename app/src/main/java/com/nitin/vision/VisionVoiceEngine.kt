package com.nitin.vision

import android.content.Context
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

class VisionVoiceEngine(
    private val context: Context,
    private val onSpeakFinished: () -> Unit
) : TextToSpeech.OnInitListener {

    private val client = OkHttpClient()
    private val tts = TextToSpeech(context, this)
    private var mediaPlayer: MediaPlayer? = null
    private val scope = CoroutineScope(Dispatchers.IO)
    var isSpeaking = false
        private set

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale("hi", "IN")
            tts.setSpeechRate(1.05f)
            tts.setPitch(1.02f)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { isSpeaking = true }
                override fun onDone(utteranceId: String?) {
                    isSpeaking = false
                    onSpeakFinished()
                }
                override fun onError(utteranceId: String?) {
                    isSpeaking = false
                    onSpeakFinished()
                }
            })
        }
    }

    fun speak(text: String, elevenApiKey: String) {
        stop()
        if (elevenApiKey.isNotEmpty()) {
            speakWithElevenLabs(text, elevenApiKey)
        } else {
            isSpeaking = true
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vision_utt_${System.currentTimeMillis()}")
        }
    }

    private fun speakWithElevenLabs(text: String, apiKey: String) {
        scope.launch {
            try {
                // Default multilingual expressive voice (Rachel) - supports Hinglish well
                val voiceId = "21m00Tcm4TlvDq8ikWAM"
                val url = "https://api.elevenlabs.io/v1/text-to-speech/$voiceId"
                val json = JSONObject().apply {
                    put("text", text)
                    put("model_id", "eleven_multilingual_v2")
                }
                val body = json.toString().toRequestBody("application/json".toMediaType())
                val req = Request.Builder()
                    .url(url)
                    .addHeader("xi-api-key", apiKey)
                    .post(body)
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        // Fallback to native TTS
                        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vision_fb")
                        return@use
                    }
                    val bytes = resp.body?.bytes() ?: return@use
                    val tempFile = File(context.cacheDir, "vision_voice.mp3")
                    FileOutputStream(tempFile).use { it.write(bytes) }

                    mediaPlayer = MediaPlayer().apply {
                        setDataSource(tempFile.absolutePath)
                        setOnCompletionListener {
                            isSpeaking = false
                            onSpeakFinished()
                        }
                        prepare()
                        isSpeaking = true
                        start()
                    }
                }
            } catch (e: Exception) {
                isSpeaking = false
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vision_err")
            }
        }
    }

    fun stop() {
        isSpeaking = false
        try {
            tts.stop()
            mediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
            mediaPlayer = null
        } catch (_: Exception) {}
    }

    fun shutdown() {
        stop()
        tts.shutdown()
    }
}
