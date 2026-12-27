package com.nitin.vision

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class VisionChatActivity : AppCompatActivity() {

    private lateinit var llMessages: LinearLayout
    private lateinit var scrollChat: ScrollView
    private val scope = CoroutineScope(Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chat)

        llMessages = findViewById(R.id.llMessages)
        scrollChat = findViewById(R.id.scrollChat)
        val etMessage = findViewById<EditText>(R.id.etMessage)
        val btnSend = findViewById<Button>(R.id.btnSend)
        val btnClearChat = findViewById<Button>(R.id.btnClearChat)

        loadHistory()

        btnClearChat.setOnClickListener {
            VisionMemory.clearAll(this)
            llMessages.removeAllViews()
            Toast.makeText(this, "Chat & Memory cleared", Toast.LENGTH_SHORT).show()
        }

        btnSend.setOnClickListener {
            val msg = etMessage.text.toString().trim()
            if (msg.isEmpty()) return@setOnClickListener

            val apiKey = getSharedPreferences("vision_prefs", Context.MODE_PRIVATE)
                .getString("gemini_api_key", "") ?: ""
            if (apiKey.isEmpty()) {
                Toast.makeText(this, "Pehle main screen mein Gemini API key save karein", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            etMessage.setText("")
            addBubble("user", msg)
            VisionMemory.addMessage(this, "user", msg)

            scope.launch {
                try {
                    val res = VisionBrain.askGemini(this@VisionChatActivity, apiKey, msg)
                    val speech = res.optString("speech", "Done.")
                    val card = res.optString("card", "")
                    val mem = res.optString("memory", "")

                    if (mem.isNotEmpty()) {
                        VisionMemory.saveFact(this@VisionChatActivity, mem)
                    }

                    val displayText = if (card.isNotEmpty()) "$speech\n\n$card" else speech
                    addBubble("assistant", displayText)
                    VisionMemory.addMessage(this@VisionChatActivity, "assistant", displayText)
                } catch (e: Exception) {
                    addBubble("assistant", "Connection error aa gaya hai.")
                }
            }
        }
    }

    private fun loadHistory() {
        val history = VisionMemory.getHistory(this)
        for (i in 0 until history.length()) {
            val item = history.optJSONObject(i) ?: continue
            addBubble(item.optString("role", "user"), item.optString("text", ""))
        }
    }

    private fun addBubble(role: String, text: String) {
        val isUser = role == "user"
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (isUser) Gravity.END else Gravity.START
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 8, 0, 8)
            }
        }

        val tv = TextView(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(28, 18, 28, 18)
            background = GradientDrawable().apply {
                cornerRadius = 28f
                setColor(Color.parseColor(if (isUser) "#0284C7" else "#1E293B"))
            }
            setOnLongClickListener {
                val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("VISION", text))
                Toast.makeText(this@VisionChatActivity, "Copied!", Toast.LENGTH_SHORT).show()
                true
            }
        }

        container.addView(tv)
        llMessages.addView(container)
        scrollChat.post { scrollChat.fullScroll(View.FOCUS_DOWN) }
    }
}
