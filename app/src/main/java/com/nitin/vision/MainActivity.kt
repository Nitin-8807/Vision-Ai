package com.nitin.vision

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var visionHolo: VisionHologramView
    private lateinit var tvPermDiag: TextView
    private lateinit var tvLiveResponse: TextView
    private lateinit var tvNeuralStatus: TextView
    private lateinit var pbNeuralDownload: ProgressBar
    private lateinit var btnDownloadNeural: Button
    private lateinit var btnTestVoice: Button
    private lateinit var voiceEngine: VisionVoiceEngine

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val engineModes = listOf(
        OfflineNeuralTtsManager.ENGINE_NEURAL to "Offline Neural (Supertonic 3 • 24 kHz)",
        OfflineNeuralTtsManager.ENGINE_ELEVENLABS to "ElevenLabs Cloud (API Key)",
        OfflineNeuralTtsManager.ENGINE_SYSTEM to "Android System TTS"
    )

    private val langModes = listOf(
        OfflineNeuralTtsManager.LANG_AUTO to "Auto (HI / EN)",
        OfflineNeuralTtsManager.LANG_HI to "Hindi (hi)",
        OfflineNeuralTtsManager.LANG_EN to "English (en)"
    )

    private val qualityPresets = listOf(
        5 to "Fast (5 steps)",
        8 to "Realistic (8 steps)",
        12 to "Ultra Studio (12 steps)"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        visionHolo = findViewById(R.id.visionHolo)
        tvPermDiag = findViewById(R.id.tvPermDiag)
        tvLiveResponse = findViewById(R.id.tvLiveResponse)
        tvNeuralStatus = findViewById(R.id.tvNeuralStatus)
        pbNeuralDownload = findViewById(R.id.pbNeuralDownload)
        btnDownloadNeural = findViewById(R.id.btnDownloadNeural)
        btnTestVoice = findViewById(R.id.btnTestVoice)

        voiceEngine = VisionVoiceEngine(
            context = this,
            onAmplitude = { amp ->
                visionHolo.setVoiceAmplitude(amp)
            },
            onSpeakStarted = { label ->
                runOnUiThread {
                    visionHolo.setHoloState("SPEAKING • $label", true)
                }
            },
            onSpeakFinished = {
                runOnUiThread {
                    visionHolo.setHoloState("HOLOGRAM READY", false)
                }
            }
        )

        val prefs = getSharedPreferences("vision_prefs", Context.MODE_PRIVATE)
        setupNeuralVoicePanel(prefs)

        val etQuickCmd = findViewById<EditText>(R.id.etQuickCmd)
        val btnRunCmd = findViewById<Button>(R.id.btnRunCmd)
        val etApiKey = findViewById<EditText>(R.id.etApiKey)
        val etElevenKey = findViewById<EditText>(R.id.etElevenKey)
        val swHandsFree = findViewById<Switch>(R.id.swHandsFree)
        val swWakeWord = findViewById<Switch>(R.id.swWakeWord)
        val btnSaveKey = findViewById<Button>(R.id.btnSaveKey)
        val btnOpenChat = findViewById<Button>(R.id.btnOpenChat)
        val btnClearMemory = findViewById<Button>(R.id.btnClearMemory)
        val btnOverlayPerm = findViewById<Button>(R.id.btnOverlayPerm)
        val btnAccessibilityPerm = findViewById<Button>(R.id.btnAccessibilityPerm)
        val btnNotifPerm = findViewById<Button>(R.id.btnNotifPerm)
        val btnStartVision = findViewById<Button>(R.id.btnStartVision)

        etApiKey.setText(prefs.getString("gemini_api_key", ""))
        etElevenKey.setText(prefs.getString("eleven_api_key", ""))
        swHandsFree.isChecked = prefs.getBoolean("hands_free_mode", true)
        swWakeWord.isChecked = prefs.getBoolean("wake_word_mode", false)

        requestRuntimePermissions()
        updatePermissionStatus()

        // Warm up neural model silently in background if already downloaded
        if (OfflineNeuralTtsManager.isModelReady(this)) {
            uiScope.launch(Dispatchers.IO) {
                OfflineNeuralTtsManager.ensureLoaded(this@MainActivity)
            }
        }

        // Direct command runner inside main app for instant testing & feedback
        btnRunCmd.setOnClickListener {
            val query = etQuickCmd.text.toString().trim()
            if (query.isEmpty()) return@setOnClickListener
            val apiKey = prefs.getString("gemini_api_key", "") ?: ""
            val elevenKey = prefs.getString("eleven_api_key", "") ?: ""
            if (apiKey.isEmpty()) {
                tvLiveResponse.text = "ERROR: Pehle apni Gemini API Key save karein!"
                Toast.makeText(this, "API Key missing!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            etQuickCmd.setText("")
            visionHolo.setHoloState("PROCESSING...", true)
            tvLiveResponse.text = "Thinking..."

            uiScope.launch {
                try {
                    val res = VisionBrain.askGemini(this@MainActivity, apiKey, query)
                    val speech = res.optString("speech", "Done.")
                    tvLiveResponse.text = speech
                    visionHolo.setHoloState("SYNTHESIZING...", true)
                    voiceEngine.speak(speech, elevenKey)

                    val actions = res.optJSONArray("actions")
                    if (actions != null) {
                        for (i in 0 until actions.length()) {
                            val obj = actions.optJSONObject(i) ?: continue
                            val action = obj.optString("action", "reply")
                            val target = obj.optString("target", "")
                            val extra = obj.optString("extra", "")
                            runLocalAction(action, target, extra)
                        }
                    } else if (res.has("action")) {
                        runLocalAction(res.optString("action"), res.optString("target"), res.optString("extra"))
                    }
                } catch (e: Exception) {
                    val msg = "ERROR: ${e.message}"
                    tvLiveResponse.text = msg
                    visionHolo.setHoloState("ERROR", false)
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                }
            }
        }

        btnSaveKey.setOnClickListener {
            val gKey = etApiKey.text.toString().trim()
            val eKey = etElevenKey.text.toString().trim()
            prefs.edit()
                .putString("gemini_api_key", gKey)
                .putString("eleven_api_key", eKey)
                .putBoolean("hands_free_mode", swHandsFree.isChecked)
                .putBoolean("wake_word_mode", swWakeWord.isChecked)
                .apply()

            if (gKey.isNotEmpty()) {
                Toast.makeText(this, "Settings & API Key Saved!", Toast.LENGTH_SHORT).show()
                tvLiveResponse.text = "API Key saved! Ab neeche 'torch on' likh kar SEND dabayein."
                visionHolo.setHoloState("KEY SAVED", true)
            } else {
                Toast.makeText(this, "Voice & loop settings saved. Enter Gemini key for AI commands.", Toast.LENGTH_SHORT).show()
            }
        }

        btnOpenChat.setOnClickListener {
            startActivity(Intent(this, VisionChatActivity::class.java))
        }

        btnClearMemory.setOnClickListener {
            VisionMemory.clearAll(this)
            Toast.makeText(this, "Memory Cleared!", Toast.LENGTH_SHORT).show()
            tvLiveResponse.text = "Memory cleared."
        }

        btnOverlayPerm.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else {
                Toast.makeText(this, "Overlay already ON!", Toast.LENGTH_SHORT).show()
            }
        }

        btnNotifPerm.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        btnAccessibilityPerm.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        btnStartVision.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Pehle Overlay permission ON karein!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val intent = Intent(this, VisionOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            visionHolo.setHoloState("ORB ACTIVE", true)
        }
    }

    private fun setupNeuralVoicePanel(prefs: android.content.SharedPreferences) {
        val spVoiceEngine = findViewById<Spinner>(R.id.spVoiceEngine)
        val spNeuralVoice = findViewById<Spinner>(R.id.spNeuralVoice)
        val spNeuralLang = findViewById<Spinner>(R.id.spNeuralLang)
        val spNeuralQuality = findViewById<Spinner>(R.id.spNeuralQuality)
        val tvSpeedLabel = findViewById<TextView>(R.id.tvSpeedLabel)
        val sbNeuralSpeed = findViewById<SeekBar>(R.id.sbNeuralSpeed)

        // Engine mode spinner
        spVoiceEngine.adapter = darkAdapter(engineModes.map { it.second })
        val savedEngine = prefs.getString("voice_engine_mode", OfflineNeuralTtsManager.ENGINE_NEURAL)
        spVoiceEngine.setSelection(engineModes.indexOfFirst { it.first == savedEngine }.coerceAtLeast(0))
        spVoiceEngine.onItemSelectedListener = simpleSelectedListener { pos ->
            prefs.edit().putString("voice_engine_mode", engineModes[pos].first).apply()
        }

        // Speaker voice spinner (10 Supertonic 3 voices)
        spNeuralVoice.adapter = darkAdapter(OfflineNeuralTtsManager.VOICES.map { it.label })
        val savedSid = prefs.getInt("neural_speaker_id", OfflineNeuralTtsManager.DEFAULT_SPEAKER_ID)
        spNeuralVoice.setSelection(OfflineNeuralTtsManager.VOICES.indexOfFirst { it.sid == savedSid }.coerceAtLeast(6))
        spNeuralVoice.onItemSelectedListener = simpleSelectedListener { pos ->
            prefs.edit().putInt("neural_speaker_id", OfflineNeuralTtsManager.VOICES[pos].sid).apply()
        }

        // Language spinner
        spNeuralLang.adapter = darkAdapter(langModes.map { it.second })
        val savedLang = prefs.getString("neural_lang_mode", OfflineNeuralTtsManager.LANG_AUTO)
        spNeuralLang.setSelection(langModes.indexOfFirst { it.first == savedLang }.coerceAtLeast(0))
        spNeuralLang.onItemSelectedListener = simpleSelectedListener { pos ->
            prefs.edit().putString("neural_lang_mode", langModes[pos].first).apply()
        }

        // Quality steps spinner
        spNeuralQuality.adapter = darkAdapter(qualityPresets.map { it.second })
        val savedSteps = prefs.getInt("neural_num_steps", OfflineNeuralTtsManager.DEFAULT_NUM_STEPS)
        spNeuralQuality.setSelection(qualityPresets.indexOfFirst { it.first == savedSteps }.coerceAtLeast(1))
        spNeuralQuality.onItemSelectedListener = simpleSelectedListener { pos ->
            prefs.edit().putInt("neural_num_steps", qualityPresets[pos].first).apply()
        }

        // Speed slider (0.75x to 1.45x, step 0.01)
        val savedSpeed = prefs.getFloat("neural_speed", OfflineNeuralTtsManager.DEFAULT_SPEED).coerceIn(0.75f, 1.45f)
        sbNeuralSpeed.progress = ((savedSpeed - 0.75f) * 100f).toInt().coerceIn(0, 70)
        tvSpeedLabel.text = String.format(Locale.US, "Speech Speed: %.2fx", savedSpeed)
        sbNeuralSpeed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val spd = 0.75f + (progress / 100f)
                tvSpeedLabel.text = String.format(Locale.US, "Speech Speed: %.2fx", spd)
                if (fromUser) {
                    prefs.edit().putFloat("neural_speed", spd).apply()
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        btnDownloadNeural.setOnClickListener {
            when {
                OfflineNeuralTtsManager.isDownloading -> {
                    OfflineNeuralTtsManager.cancelDownload()
                    tvNeuralStatus.text = "Cancelling download..."
                }
                OfflineNeuralTtsManager.isModelReady(this) -> {
                    AlertDialog.Builder(this)
                        .setTitle("Delete Offline Voice Model?")
                        .setMessage("Supertonic 3 model (${OfflineNeuralTtsManager.getInstalledSizeMb(this)} MB) delete karne par Android System TTS use hoga jab tak dubara download na karein.")
                        .setPositiveButton("Delete") { _, _ ->
                            OfflineNeuralTtsManager.deleteModel(this)
                            refreshNeuralStatusUi()
                            Toast.makeText(this, "Offline model deleted.", Toast.LENGTH_SHORT).show()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
                else -> startNeuralModelDownload()
            }
        }

        btnTestVoice.setOnClickListener {
            val langMode = prefs.getString("neural_lang_mode", OfflineNeuralTtsManager.LANG_AUTO)
                ?: OfflineNeuralTtsManager.LANG_AUTO
            val sampleText = when (langMode) {
                OfflineNeuralTtsManager.LANG_EN ->
                    "Hello! I am Vision, your offline neural voice assistant running completely on your device with crystal clear studio quality."
                else ->
                    "नमस्ते! मैं विज़न हूँ, आपका ऑफ़लाइन न्यूरल वॉयस असिस्टेंट। अब मेरी आवाज़ बिना इंटरनेट के सीधे आपके फ़ोन पर चल रही है।"
            }
            tvLiveResponse.text = sampleText

            if (OfflineNeuralTtsManager.isModelReady(this)) {
                visionHolo.setHoloState("SYNTHESIZING...", true)
                voiceEngine.testOfflineNeural(sampleText)
            } else {
                Toast.makeText(
                    this,
                    "Offline model downloaded nahi hai — filhal System TTS se play kar raha hoon.",
                    Toast.LENGTH_SHORT
                ).show()
                voiceEngine.speak(sampleText, prefs.getString("eleven_api_key", "") ?: "")
            }
        }

        refreshNeuralStatusUi()
    }

    private fun startNeuralModelDownload() {
        pbNeuralDownload.visibility = View.VISIBLE
        pbNeuralDownload.progress = 0
        btnDownloadNeural.text = "CANCEL"
        btnDownloadNeural.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#DC2626"))
        tvNeuralStatus.setTextColor(Color.parseColor("#00E5FF"))
        tvNeuralStatus.text = "Starting download (~${OfflineNeuralTtsManager.MODEL_APPROX_SIZE_MB} MB)..."
        visionHolo.setHoloState("DOWNLOADING VOICE", true)

        uiScope.launch {
            val result = OfflineNeuralTtsManager.downloadAndInstallModel(this@MainActivity) { pct, msg ->
                runOnUiThread {
                    pbNeuralDownload.progress = pct
                    tvNeuralStatus.text = msg
                }
            }
            pbNeuralDownload.visibility = View.GONE
            if (result.isSuccess) {
                visionHolo.setHoloState("NEURAL VOICE READY", true)
                Toast.makeText(this@MainActivity, "Offline Neural Voice Ready!", Toast.LENGTH_LONG).show()
                tvLiveResponse.text = "Offline Neural Voice ready! Ab 'TEST VOICE' dabayein — 100% bina internet ke hyper-realistic voice!"
            } else {
                visionHolo.setHoloState("HOLOGRAM READY", false)
                val err = result.exceptionOrNull()?.message ?: "Download failed"
                tvNeuralStatus.setTextColor(Color.parseColor("#F87171"))
                tvNeuralStatus.text = "ERROR: $err"
                Toast.makeText(this@MainActivity, err, Toast.LENGTH_LONG).show()
            }
            refreshNeuralStatusUi()
        }
    }

    private fun refreshNeuralStatusUi() {
        if (OfflineNeuralTtsManager.isDownloading) {
            pbNeuralDownload.visibility = View.VISIBLE
            btnDownloadNeural.text = "CANCEL"
            btnDownloadNeural.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#DC2626"))
            return
        }
        pbNeuralDownload.visibility = View.GONE
        if (OfflineNeuralTtsManager.isModelReady(this)) {
            val sizeMb = OfflineNeuralTtsManager.getInstalledSizeMb(this)
            tvNeuralStatus.setTextColor(Color.parseColor("#00E676"))
            tvNeuralStatus.text = "READY • OFFLINE 24 kHz • $sizeMb MB • 31 langs (HI/EN)"
            btnDownloadNeural.text = "DELETE MODEL ($sizeMb MB)"
            btnDownloadNeural.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#334155"))
        } else {
            tvNeuralStatus.setTextColor(Color.parseColor("#FBBF24"))
            tvNeuralStatus.text = "NOT INSTALLED • One-time ${OfflineNeuralTtsManager.MODEL_APPROX_SIZE_MB} MB download, then 100% offline"
            btnDownloadNeural.text = "DOWNLOAD VOICE (${OfflineNeuralTtsManager.MODEL_APPROX_SIZE_MB} MB)"
            btnDownloadNeural.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#00C853"))
        }
    }

    private fun darkAdapter(items: List<String>): ArrayAdapter<String> {
        return ArrayAdapter(this, R.layout.item_spinner_dark, items).apply {
            setDropDownViewResource(R.layout.item_spinner_dark)
        }
    }

    private fun simpleSelectedListener(onSelect: (Int) -> Unit): AdapterView.OnItemSelectedListener {
        return object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                onSelect(position)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun runLocalAction(action: String, target: String, extra: String) {
        val acc = VisionAccessibilityService.instance
        when (action) {
            "torch_on" -> VisionDeviceController.toggleTorch(this, true)
            "torch_off" -> VisionDeviceController.toggleTorch(this, false)
            "wifi_settings" -> VisionDeviceController.openWifiSettings(this)
            "bluetooth_settings" -> VisionDeviceController.openBluetoothSettings(this)
            "whatsapp" -> VisionDeviceController.sendWhatsAppMessage(this, target, extra)
            "read_notifications" -> {
                val summary = VisionNotificationService.instance?.getSummaryText() ?: "Notification Reader OFF hai."
                tvLiveResponse.text = summary
            }
            "home" -> acc?.pressHome() ?: Toast.makeText(this, "Accessibility OFF hai!", Toast.LENGTH_SHORT).show()
            "back" -> acc?.pressBack() ?: Toast.makeText(this, "Accessibility OFF hai!", Toast.LENGTH_SHORT).show()
            "notifications" -> acc?.openNotifications() ?: Toast.makeText(this, "Accessibility OFF hai!", Toast.LENGTH_SHORT).show()
            "scroll_down" -> acc?.performSwipe(500f, 1500f, 500f, 500f)
            "scroll_up" -> acc?.performSwipe(500f, 500f, 500f, 1500f)
            "open_app" -> {
                val pm = packageManager
                val match = pm.getInstalledApplications(0).firstOrNull {
                    pm.getApplicationLabel(it).toString().contains(target, ignoreCase = true)
                }
                match?.let {
                    pm.getLaunchIntentForPackage(it.packageName)?.apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(this)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionStatus()
        refreshNeuralStatusUi()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
        voiceEngine.shutdown()
    }

    private fun updatePermissionStatus() {
        val overlayOk = if (Settings.canDrawOverlays(this)) "ON" else "OFF"
        val accOk = if (VisionAccessibilityService.instance != null) "ON" else "OFF"
        val notifOk = if (VisionNotificationService.instance != null) "ON" else "OFF"
        tvPermDiag.text = "Overlay: $overlayOk | Accessibility: $accOk | Notif: $notifOk"
    }

    private fun requestRuntimePermissions() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
        }
    }
}
