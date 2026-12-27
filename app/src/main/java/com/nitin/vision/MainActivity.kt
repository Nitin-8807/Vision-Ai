package com.nitin.vision

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var visionHud: VisionHudView
    private lateinit var tvPermDiag: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        visionHud = findViewById(R.id.visionHud)
        tvPermDiag = findViewById(R.id.tvPermDiag)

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
        val tvStatus = findViewById<TextView>(R.id.tvStatus)

        val prefs = getSharedPreferences("vision_prefs", Context.MODE_PRIVATE)
        etApiKey.setText(prefs.getString("gemini_api_key", ""))
        etElevenKey.setText(prefs.getString("eleven_api_key", ""))
        swHandsFree.isChecked = prefs.getBoolean("hands_free_mode", true)
        swWakeWord.isChecked = prefs.getBoolean("wake_word_mode", false)

        requestRuntimePermissions()
        updatePermissionStatus()

        btnSaveKey.setOnClickListener {
            val gKey = etApiKey.text.toString().trim()
            val eKey = etElevenKey.text.toString().trim()
            if (gKey.isNotEmpty()) {
                prefs.edit()
                    .putString("gemini_api_key", gKey)
                    .putString("eleven_api_key", eKey)
                    .putBoolean("hands_free_mode", swHandsFree.isChecked)
                    .putBoolean("wake_word_mode", swWakeWord.isChecked)
                    .apply()
                Toast.makeText(this, "Config Saved!", Toast.LENGTH_SHORT).show()
                tvStatus.text = "READY • HANDS-FREE: ${if (swHandsFree.isChecked) "ON" else "OFF"}"
                visionHud.setHudState("CONFIG SAVED", true)
            } else {
                Toast.makeText(this, "Please enter a valid Gemini API Key", Toast.LENGTH_SHORT).show()
            }
        }

        btnOpenChat.setOnClickListener {
            startActivity(Intent(this, VisionChatActivity::class.java))
        }

        btnClearMemory.setOnClickListener {
            VisionMemory.clearAll(this)
            Toast.makeText(this, "Memory Cleared!", Toast.LENGTH_SHORT).show()
            tvStatus.text = "MEMORY CLEARED"
        }

        btnOverlayPerm.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } else {
                Toast.makeText(this, "Overlay permission already ON!", Toast.LENGTH_SHORT).show()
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
            visionHud.setHudState("VISION ACTIVE", true)
            tvStatus.text = "LIVE FLOATING HUD ACTIVE"
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionStatus()
    }

    private fun updatePermissionStatus() {
        val overlayOk = if (Settings.canDrawOverlays(this)) "ON" else "OFF"
        val accOk = if (VisionAccessibilityService.instance != null) "ON" else "OFF"
        val notifOk = if (VisionNotificationService.instance != null) "ON" else "OFF"
        tvPermDiag.text = "Overlay: $overlayOk | Accessibility: $accOk | Notif: $notifOk"
        visionHud.setHudState(if (accOk == "ON") "CONTROL READY" else "ENABLE ACCESSIBILITY", accOk == "ON")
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
