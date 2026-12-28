package com.nitin.vision

import android.content.Context
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    private val onAmplitude: (Float) -> Unit = {},
    private val onSpeakStarted: (String) -> Unit = {},
    private val onSpeakFinished: () -> Unit
) : TextToSpeech.OnInitListener {

    private val client = OkHttpClient()
    private val tts = TextToSpeech(context, this)
    private var mediaPlayer: MediaPlayer? = null
    private val scope = CoroutineScope(Dispatchers.IO)
    private var activeJob: Job? = null

    @Volatile
    var isSpeaking = false
        private set

    @Volatile
    var lastEngineUsed: String = "System TTS"
        private set

    private var systemTtsReady = false

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            systemTtsReady = true
            tts.language = Locale("hi", "IN")
            tts.setSpeechRate(1.05f)
            tts.setPitch(1.02f)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    isSpeaking = true
                    onSpeakStarted("System TTS")
                }

                override fun onDone(utteranceId: String?) {
                    isSpeaking = false
                    onAmplitude(0f)
                    onSpeakFinished()
                }

                override fun onError(utteranceId: String?) {
                    isSpeaking = false
                    onAmplitude(0f)
                    onSpeakFinished()
                }
            })
        }
    }

    /**
     * Speaks text using the configured engine priority:
     * 1) Offline Neural (Sherpa-ONNX Supertonic 3 INT8, 24 kHz, 31 langs incl. Hindi & English)
     * 2) ElevenLabs Cloud (if explicitly selected or key set & neural unavailable)
     * 3) Android System TTS fallback
     */
    fun speak(text: String, elevenApiKey: String = "") {
        stop()
        val prefs = context.getSharedPreferences("vision_prefs", Context.MODE_PRIVATE)
        val engineMode = prefs.getString("voice_engine_mode", OfflineNeuralTtsManager.ENGINE_NEURAL)
            ?: OfflineNeuralTtsManager.ENGINE_NEURAL
        val speakerId = prefs.getInt("neural_speaker_id", OfflineNeuralTtsManager.DEFAULT_SPEAKER_ID)
        val speed = prefs.getFloat("neural_speed", OfflineNeuralTtsManager.DEFAULT_SPEED)
        val numSteps = prefs.getInt("neural_num_steps", OfflineNeuralTtsManager.DEFAULT_NUM_STEPS)
        val langMode = prefs.getString("neural_lang_mode", OfflineNeuralTtsManager.LANG_AUTO)
            ?: OfflineNeuralTtsManager.LANG_AUTO

        val neuralReady = OfflineNeuralTtsManager.isModelReady(context)

        when (engineMode) {
            OfflineNeuralTtsManager.ENGINE_NEURAL -> {
                if (neuralReady) {
                    speakWithOfflineNeural(
                        text = text,
                        speakerId = speakerId,
                        speed = speed,
                        numSteps = numSteps,
                        langMode = langMode,
                        elevenFallbackKey = elevenApiKey
                    )
                } else if (elevenApiKey.isNotBlank()) {
                    speakWithElevenLabs(text, elevenApiKey)
                } else {
                    speakWithSystemTts(text)
                }
            }

            OfflineNeuralTtsManager.ENGINE_ELEVENLABS -> {
                if (elevenApiKey.isNotBlank()) {
                    speakWithElevenLabs(text, elevenApiKey, fallbackToNeural = neuralReady)
                } else if (neuralReady) {
                    speakWithOfflineNeural(text, speakerId, speed, numSteps, langMode, "")
                } else {
                    speakWithSystemTts(text)
                }
            }

            else -> speakWithSystemTts(text)
        }
    }

    /**
     * Forces playback with the offline neural voice (used by the TEST VOICE button).
     */
    fun testOfflineNeural(text: String): Boolean {
        if (!OfflineNeuralTtsManager.isModelReady(context)) return false
        stop()
        val prefs = context.getSharedPreferences("vision_prefs", Context.MODE_PRIVATE)
        speakWithOfflineNeural(
            text = text,
            speakerId = prefs.getInt("neural_speaker_id", OfflineNeuralTtsManager.DEFAULT_SPEAKER_ID),
            speed = prefs.getFloat("neural_speed", OfflineNeuralTtsManager.DEFAULT_SPEED),
            numSteps = prefs.getInt("neural_num_steps", OfflineNeuralTtsManager.DEFAULT_NUM_STEPS),
            langMode = prefs.getString("neural_lang_mode", OfflineNeuralTtsManager.LANG_AUTO)
                ?: OfflineNeuralTtsManager.LANG_AUTO,
            elevenFallbackKey = ""
        )
        return true
    }

    private fun speakWithOfflineNeural(
        text: String,
        speakerId: Int,
        speed: Float,
        numSteps: Int,
        langMode: String,
        elevenFallbackKey: String
    ) {
        activeJob = scope.launch {
            lastEngineUsed = "Offline Neural (Supertonic 3)"
            val ok = OfflineNeuralTtsManager.speakBlocking(
                context = context,
                rawText = text,
                speakerId = speakerId,
                speed = speed,
                numSteps = numSteps,
                langMode = langMode,
                onStarted = {
                    isSpeaking = true
                    onSpeakStarted("OFFLINE NEURAL")
                },
                onAmplitude = onAmplitude,
                onFinished = {
                    isSpeaking = false
                    onSpeakFinished()
                }
            )
            if (!ok) {
                isSpeaking = false
                if (elevenFallbackKey.isNotBlank()) {
                    speakWithElevenLabs(text, elevenFallbackKey)
                } else {
                    speakWithSystemTts(text)
                }
            }
        }
    }

    private fun speakWithElevenLabs(
        text: String,
        apiKey: String,
        fallbackToNeural: Boolean = false
    ) {
        activeJob = scope.launch {
            try {
                lastEngineUsed = "ElevenLabs Cloud"
                val voiceId = "21m00Tcm4TlvDq8ikWAM"
                val url = "https://api.elevenlabs.io/v1/text-to-speech/$voiceId"
                val json = JSONObject().apply {
                    put("text", OfflineNeuralTtsManager.cleanTextForSpeech(text))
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
                        fallbackAfterCloudError(text, fallbackToNeural)
                        return@use
                    }
                    val bytes = resp.body?.bytes()
                    if (bytes == null || bytes.isEmpty()) {
                        fallbackAfterCloudError(text, fallbackToNeural)
                        return@use
                    }
                    val tempFile = File(context.cacheDir, "vision_voice.mp3")
                    FileOutputStream(tempFile).use { it.write(bytes) }

                    mediaPlayer = MediaPlayer().apply {
                        setDataSource(tempFile.absolutePath)
                        setOnCompletionListener {
                            isSpeaking = false
                            onAmplitude(0f)
                            onSpeakFinished()
                        }
                        setOnErrorListener { _, _, _ ->
                            isSpeaking = false
                            onAmplitude(0f)
                            onSpeakFinished()
                            true
                        }
                        prepare()
                        isSpeaking = true
                        onSpeakStarted("ELEVENLABS")
                        start()
                    }
                }
            } catch (_: Exception) {
                fallbackAfterCloudError(text, fallbackToNeural)
            }
        }
    }

    private fun fallbackAfterCloudError(text: String, tryNeuralFirst: Boolean) {
        isSpeaking = false
        if (tryNeuralFirst && OfflineNeuralTtsManager.isModelReady(context)) {
            val prefs = context.getSharedPreferences("vision_prefs", Context.MODE_PRIVATE)
            speakWithOfflineNeural(
                text = text,
                speakerId = prefs.getInt("neural_speaker_id", OfflineNeuralTtsManager.DEFAULT_SPEAKER_ID),
                speed = prefs.getFloat("neural_speed", OfflineNeuralTtsManager.DEFAULT_SPEED),
                numSteps = prefs.getInt("neural_num_steps", OfflineNeuralTtsManager.DEFAULT_NUM_STEPS),
                langMode = prefs.getString("neural_lang_mode", OfflineNeuralTtsManager.LANG_AUTO)
                    ?: OfflineNeuralTtsManager.LANG_AUTO,
                elevenFallbackKey = ""
            )
        } else {
            speakWithSystemTts(text)
        }
    }

    private fun speakWithSystemTts(text: String) {
        lastEngineUsed = "System TTS"
        val clean = OfflineNeuralTtsManager.cleanTextForSpeech(text)
        if (!systemTtsReady || clean.isBlank()) {
            isSpeaking = false
            onAmplitude(0f)
            onSpeakFinished()
            return
        }
        isSpeaking = true
        onSpeakStarted("SYSTEM TTS")
        tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "vision_utt_${System.currentTimeMillis()}")
    }

    fun stop() {
        isSpeaking = false
        onAmplitude(0f)
        activeJob?.cancel()
        activeJob = null
        OfflineNeuralTtsManager.stop()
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
        try {
            tts.shutdown()
        } catch (_: Exception) {}
        // Note: Do NOT release OfflineNeuralTtsManager singleton here so
        // VisionOverlayService keeps using the loaded neural model seamlessly.
    }
}
