package com.skydive.agent.service

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.skydive.agent.agent.HighlightAnnotation

/**
 * Non-touchable transparent canvas overlay that draws Skydive-style glowing
 * highlight boxes and callout labels around on-screen UI elements.
 */
class AnnotationOverlayView(context: Context) : View(context) {

    private var annotation: HighlightAnnotation? = null
    private var pulsePhase: Float = 0f

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 18f
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E60B1020")
    }
    private val pillBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 36f
        isFakeBoldText = true
    }

    fun setAnnotation(value: HighlightAnnotation?) {
        annotation = value
        visibility = if (value == null) GONE else VISIBLE
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val item = annotation ?: return

        val accent = runCatching { Color.parseColor(item.colorHex) }
            .getOrDefault(Color.parseColor("#38BDF8"))

        pulsePhase = (pulsePhase + 0.08f) % (2f * Math.PI.toFloat())
        val pad = 12f + (kotlin.math.sin(pulsePhase) * 6f)

        val loc = IntArray(2)
        getLocationOnScreen(loc)

        val rect = RectF(
            item.bounds.left - loc[0] - pad,
            item.bounds.top - loc[1] - pad,
            item.bounds.right - loc[0] + pad,
            item.bounds.bottom - loc[1] + pad,
        )

        fillPaint.color = Color.argb(36, Color.red(accent), Color.green(accent), Color.blue(accent))
        glowPaint.color = Color.argb(95, Color.red(accent), Color.green(accent), Color.blue(accent))
        ringPaint.color = accent
        pillBorderPaint.color = accent

        val radius = 26f
        canvas.drawRoundRect(rect, radius, radius, fillPaint)
        canvas.drawRoundRect(rect, radius, radius, glowPaint)
        canvas.drawRoundRect(rect, radius, radius, ringPaint)

        // Draw floating callout pill above the box (or below if near the top edge).
        val label = item.note.take(36)
        if (label.isNotBlank()) {
            val textW = textPaint.measureText(label)
            val pillW = textW + 44f
            val pillH = 62f
            val pillLeft = rect.centerX() - pillW / 2f
            val clampedLeft = pillLeft.coerceIn(16f, (width - pillW - 16f).coerceAtLeast(16f))
            val pillTop = if (rect.top > pillH + 36f) rect.top - pillH - 14f else rect.bottom + 14f
            val pillRect = RectF(clampedLeft, pillTop, clampedLeft + pillW, pillTop + pillH)
            canvas.drawRoundRect(pillRect, 31f, 31f, pillPaint)
            canvas.drawRoundRect(pillRect, 31f, 31f, pillBorderPaint)
            val textY = pillRect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(label, pillRect.left + 22f, textY, textPaint)
        }

        // Smooth animation while visible.
        postInvalidateDelayed(40L)
    }
}
