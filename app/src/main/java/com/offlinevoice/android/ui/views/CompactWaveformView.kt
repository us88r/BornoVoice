package com.offlinevoice.android.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Lightweight Canvas-based audio waveform bar view shared by VoiceKeyboardIME
 * and FloatingMicOverlayService for crisp, zero-jank real-time audio feedback.
 */
class CompactWaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF34D399.toInt()
        style = Paint.Style.FILL
    }
    private val rect = RectF()
    private var levels: List<Float> = List(20) { 0.1f }

    fun setBarColor(colorInt: Int) {
        if (barPaint.color != colorInt) {
            barPaint.color = colorInt
            invalidate()
        }
    }

    fun updateLevels(newLevels: List<Float>) {
        if (newLevels.isEmpty()) return
        levels = newLevels
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val count = levels.size
        if (count == 0 || width <= 0 || height <= 0) return

        val totalWidth = width.toFloat()
        val totalHeight = height.toFloat()
        val slotWidth = totalWidth / count
        val barWidth = (slotWidth * 0.56f).coerceAtLeast(3f)
        val cornerRadius = barWidth / 2f
        val centerY = totalHeight / 2f
        val maxBarHeight = (totalHeight * 0.88f).coerceAtLeast(4f)
        val minBarHeight = (totalHeight * 0.14f).coerceAtLeast(4f)

        for (i in 0 until count) {
            val amp = levels[i].coerceIn(0.05f, 1f)
            val barH = minBarHeight + (maxBarHeight - minBarHeight) * amp
            val left = i * slotWidth + (slotWidth - barWidth) / 2f
            val top = centerY - barH / 2f
            rect.set(left, top, left + barWidth, top + barH)
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, barPaint)
        }
    }
}
