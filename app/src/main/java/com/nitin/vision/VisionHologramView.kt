package com.nitin.vision

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

class VisionHologramView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private var rotAngle = 0f
    private var scanY = 0f
    private var pulse = 0f
    private var stateText = "HOLOGRAM ONLINE"
    private var isSpeaking = false
    @Volatile
    private var voiceAmplitude = 0f

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1800E5FF")
        strokeWidth = 1.2f
    }

    private val holoWirePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CC00E5FF")
        strokeWidth = 2.5f
        style = Paint.Style.STROKE
    }

    private val holoSoftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4400E5FF")
        strokeWidth = 1.5f
        style = Paint.Style.STROKE
    }

    private val scanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#9900E676")
        strokeWidth = 4f
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        textSize = 24f
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.16f
    }

    fun setHoloState(text: String, speaking: Boolean) {
        stateText = text
        isSpeaking = speaking
        if (!speaking) voiceAmplitude = 0f
        invalidate()
    }

    fun setVoiceAmplitude(amp: Float) {
        voiceAmplitude = amp.coerceIn(0f, 1f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val headY = h * 0.24f
        val accentColor = if (isSpeaking) Color.parseColor("#00E676") else Color.parseColor("#00E5FF")
        holoWirePaint.color = accentColor
        nodePaint.color = accentColor

        // Deep dark sci-fi background
        canvas.drawColor(Color.parseColor("#030712"))

        // Subtle perspective grid
        val step = 65f
        var x = 0f
        while (x < w) {
            canvas.drawLine(x, 0f, x, h, gridPaint)
            x += step
        }
        var y = 0f
        while (y < h) {
            canvas.drawLine(0f, y, w, y, gridPaint)
            y += step
        }

        // Core Hologram Glow behind head
        val glowR = 190f + sin(pulse) * 18f
        glowPaint.shader = RadialGradient(
            cx, headY + 40f, glowR,
            intArrayOf(
                Color.parseColor(if (isSpeaking) "#6600E676" else "#5500E5FF"),
                Color.parseColor("#1100E5FF"),
                Color.TRANSPARENT
            ),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, headY + 40f, glowR, glowPaint)

        // 3D Rotating Wireframe Humanoid Head (Oval + Horizontal & Vertical Meridian Rings)
        val headRx = 82f
        val headRy = 108f
        val headRect = RectF(cx - headRx, headY - headRy, cx + headRx, headY + headRy)
        canvas.drawOval(headRect, holoWirePaint)

        // 3D Vertical rotating meridian lines
        for (i in 0 until 4) {
            val a = Math.toRadians((rotAngle + i * 45f).toDouble())
            val mx = (headRx * sin(a)).toFloat()
            val mRect = RectF(cx - kotlin.math.abs(mx), headY - headRy, cx + kotlin.math.abs(mx), headY + headRy)
            canvas.drawOval(mRect, holoSoftPaint)
        }

        // 3D Horizontal contour rings on face
        val yLevels = listOf(-60f, -20f, 20f, 55f, 82f)
        for (dy in yLevels) {
            val factor = kotlin.math.sqrt(maxOf(0f, 1f - (dy / headRy) * (dy / headRy)))
            val rx = headRx * factor
            canvas.drawOval(RectF(cx - rx, headY + dy - 10f, cx + rx, headY + dy + 10f), holoSoftPaint)
        }

        // Glowing AI Eyes
        val eyeY = headY - 14f
        val liveBoost = if (voiceAmplitude > 0.01f) voiceAmplitude * 6f else if (isSpeaking) kotlin.math.abs(sin(pulse * 2)) * 4f else 0f
        val eyePulse = 7f + liveBoost
        canvas.drawCircle(cx - 32f, eyeY, eyePulse, nodePaint)
        canvas.drawCircle(cx + 32f, eyeY, eyePulse, nodePaint)

        // Dynamic Voice Waveform Mouth (driven by real neural audio RMS when available)
        val mouthY = headY + 46f
        for (i in -5..5) {
            val centerWeight = 1f - (kotlin.math.abs(i) / 6f) * 0.55f
            val amp = when {
                voiceAmplitude > 0.01f -> 4f + (40f * voiceAmplitude * centerWeight * (0.6f + 0.4f * kotlin.math.abs(sin(pulse * 3.2f + i * 0.9f))))
                isSpeaking -> 10f + 22f * kotlin.math.abs(sin(pulse * 2.5f + i)) * centerWeight
                else -> 3f
            }
            val bx = cx + i * 10f
            canvas.drawLine(bx, mouthY - amp / 2f, bx, mouthY + amp / 2f, holoWirePaint)
        }

        // Neck & Cyber Shoulders Wireframe
        val neckTop = headY + headRy
        val shoulderY = neckTop + 55f
        canvas.drawLine(cx - 26f, neckTop - 8f, cx - 34f, shoulderY, holoWirePaint)
        canvas.drawLine(cx + 26f, neckTop - 8f, cx + 34f, shoulderY, holoWirePaint)
        canvas.drawLine(cx - 34f, shoulderY, cx - 165f, shoulderY + 48f, holoWirePaint)
        canvas.drawLine(cx + 34f, shoulderY, cx + 165f, shoulderY + 48f, holoWirePaint)
        canvas.drawLine(cx - 165f, shoulderY + 48f, cx - 125f, shoulderY + 135f, holoSoftPaint)
        canvas.drawLine(cx + 165f, shoulderY + 48f, cx + 125f, shoulderY + 135f, holoSoftPaint)

        // Chest Arc Reactor / Core Node
        val chestY = shoulderY + 45f
        canvas.drawCircle(cx, chestY, 26f + sin(pulse) * 3f, holoWirePaint)
        canvas.drawCircle(cx, chestY, 12f, nodePaint)

        // Scanning laser line across hologram
        val scanMin = headY - headRy - 20f
        val scanMax = shoulderY + 130f
        val sy = scanMin + ((scanY % (scanMax - scanMin)))
        canvas.drawLine(cx - 150f, sy, cx + 150f, sy, scanPaint)

        // Orbital Halo Rings around the Hologram
        canvas.drawArc(RectF(cx - 150f, headY - 140f, cx + 150f, headY + 140f), rotAngle, 75f, false, holoWirePaint)
        canvas.drawArc(RectF(cx - 150f, headY - 140f, cx + 150f, headY + 140f), rotAngle + 180f, 75f, false, holoWirePaint)

        // Status label
        canvas.drawText(stateText, cx, headY - headRy - 32f, textPaint)

        // Advance Animation
        rotAngle = (rotAngle + 1.6f) % 360f
        scanY += 3.2f
        pulse += 0.1f
        postInvalidateDelayed(33)
    }
}
