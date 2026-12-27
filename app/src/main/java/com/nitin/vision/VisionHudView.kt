package com.nitin.vision

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

class VisionHudView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private var angle1 = 0f
    private var angle2 = 0f
    private var pulsePhase = 0f
    private var statusText = "SYSTEM ONLINE"
    private var isActive = false

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1A00E5FF")
        strokeWidth = 1.5f
        style = Paint.Style.STROKE
    }

    private val cyanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        strokeWidth = 4f
        style = Paint.Style.STROKE
    }

    private val cyanThinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#8000E5FF")
        strokeWidth = 2f
        style = Paint.Style.STROKE
    }

    private val glowFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        textSize = 26f
        letterSpacing = 0.15f
    }

    fun setHudState(text: String, active: Boolean) {
        statusText = text
        isActive = active
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f

        // Background sci-fi grid
        canvas.drawColor(Color.parseColor("#050A14"))
        val step = 60f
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

        // Center AI Core Glow
        val pulse = (sin(pulsePhase) * 14f)
        val coreRadius = (minOf(w, h) * 0.24f) + pulse
        glowFillPaint.shader = RadialGradient(
            cx, cy, coreRadius * 1.4f,
            intArrayOf(
                Color.parseColor(if (isActive) "#8800E676" else "#6600E5FF"),
                Color.parseColor("#1100E5FF"),
                Color.TRANSPARENT
            ),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, coreRadius * 1.4f, glowFillPaint)

        // Outer Rotating Arcs (Jarvis / Sci-Fi Face Core)
        cyanPaint.color = Color.parseColor(if (isActive) "#00E676" else "#00E5FF")
        val oval1 = RectF(cx - coreRadius, cy - coreRadius, cx + coreRadius, cy + coreRadius)
        canvas.drawArc(oval1, angle1, 90f, false, cyanPaint)
        canvas.drawArc(oval1, angle1 + 140f, 60f, false, cyanPaint)
        canvas.drawArc(oval1, angle1 + 240f, 80f, false, cyanPaint)

        val innerR = coreRadius * 0.72f
        val oval2 = RectF(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
        canvas.drawArc(oval2, -angle2, 110f, false, cyanThinPaint)
        canvas.drawArc(oval2, -angle2 + 180f, 110f, false, cyanThinPaint)

        // Left & Right Mini Radar Gauges
        val sideR = coreRadius * 0.35f
        val leftCx = w * 0.14f
        val rightCx = w * 0.86f
        canvas.drawCircle(leftCx, cy - 110f, sideR, cyanThinPaint)
        canvas.drawArc(
            RectF(leftCx - sideR + 8, cy - 110f - sideR + 8, leftCx + sideR - 8, cy - 110f + sideR - 8),
            angle2 * 1.5f, 120f, false, cyanPaint
        )
        canvas.drawCircle(rightCx, cy - 110f, sideR, cyanThinPaint)
        canvas.drawArc(
            RectF(rightCx - sideR + 8, cy - 110f - sideR + 8, rightCx + sideR - 8, cy - 110f + sideR - 8),
            -angle1 * 1.2f, 160f, false, cyanPaint
        )

        // Live Waveform Bars (Bottom Left & Right)
        val barCount = 12
        for (i in 0 until barCount) {
            val bh = (20f + 50f * kotlin.math.abs(sin(pulsePhase + i * 0.55f)))
            val bxL = 30f + i * 16f
            canvas.drawRect(bxL, h - 30f - bh, bxL + 8f, h - 30f, barPaint)

            val bxR = w - 30f - i * 16f
            canvas.drawRect(bxR - 8f, h - 30f - bh, bxR, h - 30f, barPaint)
        }

        // Center Status Text
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(statusText, cx, cy + 10f, textPaint)

        // Advance Animation
        angle1 = (angle1 + 1.8f) % 360f
        angle2 = (angle2 + 2.4f) % 360f
        pulsePhase += 0.08f
        postInvalidateDelayed(33)
    }
}
