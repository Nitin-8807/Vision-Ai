package com.nitin.vision

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class VisionOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var orbView: ImageView
    private var cardView: View? = null
    private lateinit var voiceEngine: VisionVoiceEngine
    private var speechRecognizer: SpeechRecognizer? = null
    private val scope = CoroutineScope(Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var isLongPress = false
    private var isConversationActive = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        voiceEngine = VisionVoiceEngine(
            context = this,
            onSpeakStarted = {
                updateOrbColor("#CC00E676")
            },
            onSpeakFinished = {
                if (isConversationActive && isHandsFreeEnabled()) {
                    handler.postDelayed({ startListening() }, 350)
                } else {
                    updateOrbColor("#CC00E5FF")
                }
            }
        )
        if (OfflineNeuralTtsManager.isModelReady(this)) {
            scope.launch(Dispatchers.IO) {
                OfflineNeuralTtsManager.ensureLoaded(this@VisionOverlayService)
            }
        }
        setupFloatingOrb()
        registerReceiver(batteryLow, android.content.IntentFilter(Intent.ACTION_BATTERY_LOW))
    }

    private fun isHandsFreeEnabled(): Boolean {
        return getSharedPreferences("vision_prefs", Context.MODE_PRIVATE)
            .getBoolean("hands_free_mode", true)
    }

    private fun startForegroundNotification() {
        val channelId = "vision_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "VISION AI", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
            val notification = Notification.Builder(this, channelId)
                .setContentTitle("VISION AI Active")
                .setContentText("Tap: Talk/Interrupt | Long-Press: Camera")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .build()
            startForeground(1, notification)
        }
    }

    private fun setupFloatingOrb() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        orbView = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_btn_speak_now)
            setPadding(28, 28, 28, 28)
        }
        updateOrbColor("#CC00E5FF")

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            150, 150, layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 100
            y = 400
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        val longPressRunnable = Runnable {
            isLongPress = true
            voiceEngine.stop()
            triggerCameraVision()
        }

        orbView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    isLongPress = false
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    handler.postDelayed(longPressRunnable, 700)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (Math.abs(dx) + Math.abs(dy) > 20) {
                        handler.removeCallbacks(longPressRunnable)
                    }
                    params.x = initialX + dx.toInt()
                    params.y = initialY + dy.toInt()
                    windowManager.updateViewLayout(orbView, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPressRunnable)
                    val moved = Math.abs(event.rawX - initialTouchX) + Math.abs(event.rawY - initialTouchY)
                    if (!isLongPress && moved < 20) {
                        if (voiceEngine.isSpeaking) {
                            voiceEngine.stop()
                        }
                        isConversationActive = true
                        startListening()
                    }
                    true
                }
                else -> false
            }
        }

        windowManager.addView(orbView, params)
    }

    private fun showArtifactCard(content: String) {
        handler.post {
            removeArtifactCard()

            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(28, 22, 28, 22)
                background = GradientDrawable().apply {
                    cornerRadius = 32f
                    setColor(Color.parseColor("#E6111827"))
                    setStroke(3, Color.parseColor("#00E5FF"))
                }
            }

            val title = TextView(this).apply {
                text = "VISION Artifact Card"
                setTextColor(Color.parseColor("#00E5FF"))
                textSize = 14f
                setPadding(0, 0, 0, 10)
            }

            val scroll = ScrollView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 300
                )
            }
            val tvBody = TextView(this).apply {
                text = content
                setTextColor(Color.WHITE)
                textSize = 13f
            }
            scroll.addView(tvBody)

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, 12, 0, 0)
            }
            val btnCopy = Button(this).apply {
                text = "Copy"
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#0284C7"))
                setOnClickListener {
                    val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("VISION Artifact", content))
                    Toast.makeText(this@VisionOverlayService, "Copied!", Toast.LENGTH_SHORT).show()
                }
            }
            val btnClose = Button(this).apply {
                text = "Close"
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#334155"))
                setOnClickListener { removeArtifactCard() }
            }
            btnRow.addView(btnCopy)
            btnRow.addView(btnClose)

            container.addView(title)
            container.addView(scroll)
            container.addView(btnRow)

            val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                (resources.displayMetrics.widthPixels * 0.85).toInt(),
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = 140
            }

            cardView = container
            windowManager.addView(cardView, params)
        }
    }

    private fun removeArtifactCard() {
        cardView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        cardView = null
    }

    private fun updateOrbColor(hex: String) {
        handler.post {
            val bg = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(hex))
                setStroke(6, Color.parseColor("#FFFFFF"))
            }
            orbView.background = bg
        }
    }

    private fun startListening() {
        handler.post {
            updateOrbColor("#CC00E676")
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { updateOrbColor("#CCA855F7") }
                    override fun onError(error: Int) {
                        updateOrbColor("#CC00E5FF")
                        isConversationActive = false
                    }
                    override fun onResults(results: Bundle?) {
                        val query = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!query.isNullOrEmpty()) {
                            processCommand(query)
                        } else {
                            isConversationActive = false
                            updateOrbColor("#CC00E5FF")
                        }
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            }
            speechRecognizer?.startListening(intent)
        }
    }

    private var agentJob: kotlinx.coroutines.Job? = null

    private val batteryLow = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { speak("Battery kam hai, charger laga lijiye.", "") }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra("cmd")?.let { processCommand(it) }
        return START_STICKY
    }

    private fun processCommand(query: String, imageBase64: String? = null) {
        if (imageBase64 == null) VisionSkills.handle(this, query)?.let { speak(it, ""); return }
        val prefs = getSharedPreferences("vision_prefs", Context.MODE_PRIVATE)
        val apiKey = prefs.getString("gemini_api_key", "") ?: ""
        val elevenKey = prefs.getString("eleven_api_key", "") ?: ""
        if (Regex("\\b(stop|ruko|cancel)\\b", RegexOption.IGNORE_CASE).containsMatchIn(query)) agentJob?.cancel()

        VisionMemory.addMessage(this, "user", query)
        scope.launch {
            try {
                val res = HybridBrainRouter.ask(this@VisionOverlayService, apiKey, query, imageBase64)
                val speech = res.optString("speech", "")
                val card = res.optString("card", "")
                val mem = res.optString("memory", "")

                if (mem.isNotEmpty()) {
                    VisionMemory.saveFact(this@VisionOverlayService, mem)
                }

                val finalSpeech = if (speech.isNotEmpty()) speech else "Samajh nahi aaya, dubara bolna."
                VisionMemory.addMessage(this@VisionOverlayService, "assistant", if (card.isNotEmpty()) "$finalSpeech\n$card" else finalSpeech)

                if (card.isNotEmpty()) {
                    showArtifactCard(card)
                }
                speak(finalSpeech, elevenKey)

                val actions = res.optJSONArray("actions")
                if (actions != null && actions.length() > 0) {
                    for (i in 0 until actions.length()) {
                        val obj = actions.optJSONObject(i) ?: continue
                        val action = obj.optString("action", "reply")
                        val target = obj.optString("target", "")
                        val extra = obj.optString("extra", "")
                        if (action == "stop_listening") {
                            isConversationActive = false
                        }
                        handler.postDelayed({
                            executeAction(action, target, extra, query)
                        }, (i * 450).toLong())
                    }
                } else if (res.has("action")) {
                    // Fallback agar Gemini ne single "action" format bheja ho
                    executeAction(
                        res.optString("action", "reply"),
                        res.optString("target", ""),
                        res.optString("extra", ""),
                        query
                    )
                }
            } catch (e: Exception) {
                isConversationActive = false
                handler.post {
                    Toast.makeText(this@VisionOverlayService, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                }
                speak("Error aa gaya: ${e.localizedMessage}", elevenKey)
            }
        }
    }

    private fun executeAction(action: String, target: String, extra: String, originalQuery: String) {
        val acc = VisionAccessibilityService.instance
        if (acc == null && action in listOf("home", "back", "notifications", "scroll_down", "scroll_up", "analyze_screen")) {
            handler.post {
                Toast.makeText(this, "Accessibility Service OFF hai! Settings se ON karein.", Toast.LENGTH_SHORT).show()
            }
            return
        }
        when (action) {
            "home" -> acc?.pressHome()
            "back" -> acc?.pressBack()
            "notifications" -> acc?.openNotifications()
            "scroll_down" -> acc?.performSwipe(500f, 1500f, 500f, 500f)
            "scroll_up" -> acc?.performSwipe(500f, 500f, 500f, 1500f)
            "open_app" -> launchAppByName(target)
            "agent" -> {
                agentJob?.cancel()
                agentJob = scope.launch {
                    val prefs = getSharedPreferences("vision_prefs", Context.MODE_PRIVATE)
                    val result = AgentLoop.run(this@VisionOverlayService, prefs.getString("gemini_api_key", "") ?: "", target) { launchAppByName(it) }
                    Toast.makeText(this@VisionOverlayService, result, Toast.LENGTH_LONG).show()
                    speak(result, prefs.getString("eleven_api_key", "") ?: "")
                }
            }
            "analyze_screen" -> triggerScreenVision(originalQuery)
            "open_camera" -> triggerCameraVision()
            "torch_on" -> VisionDeviceController.toggleTorch(this, true)
            "torch_off" -> VisionDeviceController.toggleTorch(this, false)
            "wifi_settings" -> VisionDeviceController.openWifiSettings(this)
            "bluetooth_settings" -> VisionDeviceController.openBluetoothSettings(this)
            "whatsapp" -> VisionDeviceController.sendWhatsAppMessage(this, target, extra)
            "read_notifications" -> {
                val summary = VisionNotificationService.instance?.getSummaryText() ?: "Notification Reader OFF hai. Settings se enable karein."
                showArtifactCard(summary)
                val elevenKey = getSharedPreferences("vision_prefs", Context.MODE_PRIVATE).getString("eleven_api_key", "") ?: ""
                speak(summary.take(200), elevenKey)
            }
        }
    }

    private fun triggerScreenVision(query: String) {
        val acc = VisionAccessibilityService.instance
        val elevenKey = getSharedPreferences("vision_prefs", Context.MODE_PRIVATE).getString("eleven_api_key", "") ?: ""
        if (acc == null) {
            speak("Screen vision ke liye Accessibility service on karein.", elevenKey)
            return
        }
        acc.captureScreenBase64 { base64 ->
            if (base64 != null) {
                processCommand("Is screenshot ko dekh kar Hinglish mein chhota aur exact jawab do: $query", base64)
            } else {
                speak("Screen capture nahi ho paya.", elevenKey)
            }
        }
    }

    private fun triggerCameraVision() {
        val elevenKey = getSharedPreferences("vision_prefs", Context.MODE_PRIVATE).getString("eleven_api_key", "") ?: ""
        CameraVisionActivity.onImageCaptured = { base64 ->
            if (base64 != null) {
                speak("Photo mil gayi, analyze kar raha hoon.", elevenKey)
                processCommand("Is camera photo ko dekh kar batao kya hai, short Hinglish mein.", base64)
            } else {
                speak("Camera cancel ho gaya.", elevenKey)
            }
        }
        val intent = Intent(this, CameraVisionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    private fun launchAppByName(name: String): Boolean {
        if (name.isBlank()) return false
        val pm = packageManager
        val match = pm.getInstalledApplications(0).firstOrNull {
            pm.getApplicationLabel(it).toString().contains(name, ignoreCase = true)
        } ?: return false
        val intent = pm.getLaunchIntentForPackage(match.packageName) ?: return false
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    private fun speak(text: String, elevenKey: String) {
        updateOrbColor("#CC00E5FF")
        voiceEngine.speak(text, elevenKey)
    }

    override fun onDestroy() {
        unregisterReceiver(batteryLow)
        super.onDestroy()
        isConversationActive = false
        removeArtifactCard()
        if (::orbView.isInitialized) windowManager.removeView(orbView)
        speechRecognizer?.destroy()
        voiceEngine.shutdown()
    }
}
