package com.glassesremote

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View

/** Transparent layer on the glasses that draws the cursor and short messages. Never takes touches. */
@SuppressLint("ViewConstructor")
class OverlayView(ctx: Context) : View(ctx) {

    private val d = resources.displayMetrics.density
    private var cursorVisible = false
    private var cx = 0f
    private var cy = 0f
    private var label: String? = null
    private var pulseUntil = 0L

    private val cursorFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val cursorEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * d
        strokeJoin = Paint.Join.ROUND
    }
    private val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x8838BDF8.toInt()
        style = Paint.Style.FILL
    }
    private val labelBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xD9111827.toInt() }
    private val labelText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 18f * d
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val clearLabel = Runnable {
        label = null
        invalidate()
    }

    // Classic arrow pointer, tip at (0,0), in units of 1/20 of its height.
    private val arrow = floatArrayOf(0f, 0f, 0f, 17f, 4.2f, 13.2f, 7f, 19.5f, 9.6f, 18.4f, 6.9f, 12.2f, 12.4f, 12.2f)

    fun setCursor(visible: Boolean, x: Float, y: Float) {
        cursorVisible = visible
        cx = x
        cy = y
        invalidate()
    }

    fun pulse() {
        pulseUntil = SystemClock.uptimeMillis() + 180
        invalidate()
        postDelayed({ invalidate() }, 200)
    }

    fun showLabel(text: String, ms: Long) {
        label = text
        removeCallbacks(clearLabel)
        postDelayed(clearLabel, ms)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        label?.let { drawLabel(canvas, it) }
        if (!cursorVisible) return
        if (SystemClock.uptimeMillis() < pulseUntil) canvas.drawCircle(cx, cy, 16f * d, pulsePaint)
        val unit = 1.3f * d
        val path = Path()
        path.moveTo(cx + arrow[0] * unit, cy + arrow[1] * unit)
        var i = 2
        while (i < arrow.size) {
            path.lineTo(cx + arrow[i] * unit, cy + arrow[i + 1] * unit)
            i += 2
        }
        path.close()
        canvas.drawPath(path, cursorFill)
        canvas.drawPath(path, cursorEdge)
    }

    private fun drawLabel(canvas: Canvas, text: String) {
        val lines = text.split("\n")
        val lineHeight = labelText.textSize * 1.4f
        val padX = 22f * d
        val padY = 12f * d
        val w = lines.maxOf { labelText.measureText(it) } + padX * 2
        val h = lineHeight * lines.size + padY * 2
        val left = (width - w) / 2f
        val top = 36f * d
        canvas.drawRoundRect(left, top, left + w, top + h, 14f * d, 14f * d, labelBg)
        lines.forEachIndexed { index, line ->
            val baseline = top + padY + lineHeight * index + labelText.textSize
            canvas.drawText(line, width / 2f, baseline, labelText)
        }
    }
}
