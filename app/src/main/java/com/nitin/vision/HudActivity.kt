package com.nitin.vision

import android.Manifest
import android.content.*
import android.net.*
import android.os.*
import android.provider.Settings
import android.speech.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.*
import kotlin.math.*

class HudActivity : ComponentActivity() {
    private var state by mutableStateOf("IDLE")
    private var level by mutableStateOf(0f)
    private var heard by mutableStateOf("Orb ko tap karke boliye")
    private var tick by mutableStateOf(0)
    private var recognizer: SpeechRecognizer? = null
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        ask.launch(perms.toTypedArray())
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFFF3B3B))) { Hud() } }
    }

    override fun onResume() { super.onResume(); tick++ }
    override fun onDestroy() { recognizer?.destroy(); super.onDestroy() }

    private fun open(action: String, pkg: Boolean = false) {
        try { startActivity(Intent(action).apply { if (pkg) data = Uri.parse("package:$packageName") }) } catch (_: Exception) {}
    }

    private fun send(cmd: String) {
        if (!Settings.canDrawOverlays(this)) { heard = "Pehle Overlay permission dein"; return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != 0) { heard = "Pehle Mic permission dein"; return }
        heard = cmd
        state = "THINKING"
        startForegroundService(Intent(this, VisionOverlayService::class.java).putExtra("cmd", cmd))
        Handler(Looper.getMainLooper()).postDelayed({ if (state == "THINKING") state = "IDLE" }, 4000)
    }

    private fun listen() {
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) { state = "LISTENING" }
                override fun onRmsChanged(r: Float) { level = (r / 10f).coerceIn(0f, 1f) }
                override fun onResults(b: Bundle?) {
                    level = 0f
                    b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { send(it) }
                }
                override fun onError(e: Int) { state = "ERROR"; level = 0f; heard = "Sunai nahi diya, dobara tap karein" }
                override fun onBeginningOfSpeech() {}
                override fun onEndOfSpeech() { state = "THINKING" }
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onPartialResults(b: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN"))
        }
    }

    @Composable
    private fun Hud() {
        val t by rememberInfiniteTransition(label = "orb").animateFloat(0f, (2 * PI).toFloat(),
            infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "t")
        val color = when (state) { "LISTENING" -> Color(0xFFFF6A3D); "THINKING" -> Color(0xFFFFB020); "ERROR" -> Color.Gray; else -> Color(0xFFFF2D3F) }
        Column(Modifier.fillMaxSize().background(Color(0xFF07030A)).systemBarsPadding().imePadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("V I S I O N", color = color, fontSize = 20.sp)
                TextButton({ startActivity(Intent(this@HudActivity, MainActivity::class.java)) }) { Text("SETTINGS") }
            }
            Canvas(Modifier.fillMaxWidth().weight(1f).clickable { listen() }) {
                val radius = size.minDimension * (0.34f + level * 0.1f)
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .35f), Color.Transparent), center, radius * 1.5f), radius * 1.5f)
                val n = 700
                for (i in 0 until n) {
                    val y = 1 - 2f * (i + .5f) / n
                    val ring = sqrt(1 - y * y)
                    val a = i * 2.39996f + t
                    val wave = 1 + (.06f + level * .25f) * sin(y * 7 + t * 4)
                    val z = sin(a) * ring
                    drawCircle(color.copy(alpha = .25f + .7f * (z + 1) / 2), 2f + 2f * (z + 1),
                        center + Offset(cos(a) * ring * radius * wave, y * radius * wave))
                }
            }
            Text(state, color = color)
            Text(heard, color = Color.White, modifier = Modifier.padding(8.dp))
            key(tick) { Badges() }
            var text by remember { mutableStateOf("") }
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Command type karein…") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) { send(text); text = "" } }))
        }
    }

    @Composable
    private fun Badges() {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: ""
        val cm = getSystemService(ConnectivityManager::class.java)
        val items = listOf(
            Triple("Access", VisionAccessibilityService.instance != null) { open(Settings.ACTION_ACCESSIBILITY_SETTINGS) },
            Triple("Notify", enabled.contains(packageName)) { open("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS") },
            Triple("Overlay", Settings.canDrawOverlays(this)) { open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true) },
            Triple("Battery", getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) { open(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) },
            Triple("Mic", checkSelfPermission(Manifest.permission.RECORD_AUDIO) == 0) { open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true) },
            Triple("Online", cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true) { open(Settings.ACTION_WIRELESS_SETTINGS) })
        items.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                row.forEach { (name, ok, fix) -> TextButton(fix) { Text("● $name", color = if (ok) Color(0xFF35E07A) else Color(0xFFFF5566)) } }
            }
        }
    }
}
