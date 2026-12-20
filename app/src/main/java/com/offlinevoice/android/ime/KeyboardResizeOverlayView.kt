package com.offlinevoice.android.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import com.offlinevoice.core.keyboard.KeyboardSettings
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Native Gboard-style interactive Drag-to-Resize and Drag-to-Move overlay rendered directly
 * over the active BornoVoice keyboard container (`clipChildren = false`).
 *
 * Visual Architecture:
 * - Glowing Material-3 accent outer border box with subtle translucent scrim so keys remain visible
 * - 4 thick L-shaped corner brackets extending slightly outside the border corners (width + height)
 * - Top & Bottom centered horizontal pill drag handles + Left/Right edge resize bands:
 *     * Top edge pill adjusts keyboard height (`180dp .. 55% screen height`)
 *     * Bottom edge pill adjusts bottom floating lift (`0dp .. safe screen height`)
 * - Always-visible centered 3-button control bar (Left -> Center -> Right, each >= 48dp touch target):
 *     1. Reset  (Refresh icon + "Reset" label — immediately restores defaults & clears saved offsets)
 *     2. Move   (4-way icon + "Move" label — drag handle AND tap-to-toggle free reposition mode)
 *     3. Done   (Checkmark icon + "Done" label — saves customized size/position permanently & exits)
 * - Strict single-pointer tracking (`activePointerId`) preventing multi-finger jitter
 */
class KeyboardResizeOverlayView(
    context: Context,
    private val listener: ResizeOverlayListener
) : View(context) {

    interface ResizeOverlayListener {
        fun currentGeometry(): KeyboardGeometrySnapshot
        fun onLiveGeometryChange(
            keyboardHeightDp: Int,
            widthFraction: Float,
            offsetXDp: Int,
            bottomLiftDp: Int
        )
        fun onDragEnded()
        fun onResetRequested()
        fun onDoneRequested()
    }

    data class KeyboardGeometrySnapshot(
        val keyboardHeightDp: Int,
        val minHeightDp: Int,
        val maxHeightDp: Int,
        val widthFraction: Float,
        val offsetXDp: Int,
        val bottomLiftDp: Int,
        val screenWidthPx: Int,
        val maxBottomLiftDp: Int
    )

    private enum class DragTarget {
        NONE,
        MOVE,
        EDGE_TOP,
        EDGE_BOTTOM,
        EDGE_LEFT,
        EDGE_RIGHT,
        CORNER_TOP_LEFT,
        CORNER_TOP_RIGHT,
        CORNER_BOTTOM_LEFT,
        CORNER_BOTTOM_RIGHT,
        BUTTON_RESET,
        BUTTON_DONE
    }

    /**
     * Overhang margin outside keyboardCardContainer so glowing border and L-shaped corner brackets
     * extending slightly outside the corners are never clipped by this View's own Canvas bounds.
     */
    val frameOutsetPx: Int
        get() = dp(10f).roundToInt()

    private var accentColor: Int = 0xFF4C8DF6.toInt()
    private var isAtFullWidth: Boolean = true
    private var isDockedAtBottom: Boolean = false
    private var isMoveModeActive: Boolean = false
    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var activeDrag: DragTarget = DragTarget.NONE
    private var pressedMoveButton: Boolean = false
    private var hasDragged: Boolean = false
    private var startRawX = 0f
    private var startRawY = 0f
    private var startSnapshot: KeyboardGeometrySnapshot? = null
    private var liveBadgeText: String? = null
    private var statusBadgeText: String? = null

    private val clearStatusBadgeRunnable = Runnable {
        statusBadgeText = null
        invalidate()
    }

    // Computed layout rects (in this View's local coordinates)
    private val frameRect = RectF()
    private val pillRect = RectF()
    private val resetBtnRect = RectF()
    private val moveBtnRect = RectF()
    private val doneBtnRect = RectF()
    private val topPillRect = RectF()
    private val bottomPillRect = RectF()

    // Reusable paints & paths (zero allocations in onDraw)
    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val bracketShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0x66000000
    }
    private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val handleShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x5E000000
    }
    private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x7A000000
    }
    private val buttonFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val buttonStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val iconStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val workPath = Path()
    private val workArcRect = RectF()

    init {
        setWillNotDraw(false)
        outlineProvider = null
        isClickable = true
        isFocusable = true
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) {
            requestLayout()
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            invalidate()
        }
    }

    fun setAccentColor(color: Int) {
        // Keep a luminous Material-3 accent tone even on monochrome themes
        val lum = Color.luminance(color)
        accentColor = if (lum < 0.14f) {
            0xFF5B9BFF.toInt()
        } else {
            val r = (Color.red(color) * 0.65f + 76f * 0.35f).toInt().coerceIn(0, 255)
            val g = (Color.green(color) * 0.65f + 141f * 0.35f).toInt().coerceIn(0, 255)
            val b = (Color.blue(color) * 0.65f + 246f * 0.35f).toInt().coerceIn(0, 255)
            Color.rgb(r, g, b)
        }
        invalidate()
    }

    /**
     * Resets transient drag/toggle state whenever Resize mode is freshly opened or closed.
     */
    fun resetOverlayState() {
        removeCallbacks(clearStatusBadgeRunnable)
        isMoveModeActive = false
        pressedMoveButton = false
        statusBadgeText = null
        liveBadgeText = null
        activePointerId = MotionEvent.INVALID_POINTER_ID
        activeDrag = DragTarget.NONE
        hasDragged = false
        startSnapshot = null
        invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(clearStatusBadgeRunnable)
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val measuredW = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY) {
            MeasureSpec.getSize(widthMeasureSpec)
        } else {
            suggestedMinimumWidth
        }
        val measuredH = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            MeasureSpec.getSize(heightMeasureSpec)
        } else {
            suggestedMinimumHeight
        }
        setMeasuredDimension(measuredW, measuredH)
    }

    fun setEdgeClearance(isFullWidth: Boolean, isDockedBottom: Boolean) {
        if (isAtFullWidth != isFullWidth || isDockedAtBottom != isDockedBottom) {
            isAtFullWidth = isFullWidth
            isDockedAtBottom = isDockedBottom
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val outset = frameOutsetPx.toFloat().coerceAtMost(minOf(w, h) * 0.25f)
        val sidePad = if (isAtFullWidth) dp(4f) else 0f
        val bottomPad = if (isDockedAtBottom) dp(4f) else 0f
        // Tightly wraps the active keyboard container while keeping L-brackets visible at screen edges
        frameRect.set(outset + sidePad, outset, w - outset - sidePad, h - outset - bottomPad)
        val cornerRadius = dp(14f)

        // 1. Subtle semi-transparent scrim inside the keyboard bounds so keys stay visible
        scrimPaint.color = 0x5E0B1320
        canvas.drawRoundRect(frameRect, cornerRadius, cornerRadius, scrimPaint)

        tintPaint.color = Color.argb(
            34,
            Color.red(accentColor),
            Color.green(accentColor),
            Color.blue(accentColor)
        )
        canvas.drawRoundRect(frameRect, cornerRadius, cornerRadius, tintPaint)

        // 2. Clean glowing Material-3 accent outer border
        glowBorderPaint.color = Color.argb(
            42,
            Color.red(accentColor),
            Color.green(accentColor),
            Color.blue(accentColor)
        )
        glowBorderPaint.strokeWidth = dp(8f)
        canvas.drawRoundRect(frameRect, cornerRadius, cornerRadius, glowBorderPaint)

        glowBorderPaint.color = Color.argb(
            95,
            Color.red(accentColor),
            Color.green(accentColor),
            Color.blue(accentColor)
        )
        glowBorderPaint.strokeWidth = dp(4.5f)
        canvas.drawRoundRect(frameRect, cornerRadius, cornerRadius, glowBorderPaint)

        borderPaint.color = accentColor
        borderPaint.strokeWidth = dp(2.2f)
        canvas.drawRoundRect(frameRect, cornerRadius, cornerRadius, borderPaint)

        // 3. Four thick L-shaped corner brackets extending slightly outside the border corners
        drawCornerLBracket(canvas, Corner.TOP_LEFT, activeDrag == DragTarget.CORNER_TOP_LEFT)
        drawCornerLBracket(canvas, Corner.TOP_RIGHT, activeDrag == DragTarget.CORNER_TOP_RIGHT)
        drawCornerLBracket(canvas, Corner.BOTTOM_LEFT, activeDrag == DragTarget.CORNER_BOTTOM_LEFT)
        drawCornerLBracket(canvas, Corner.BOTTOM_RIGHT, activeDrag == DragTarget.CORNER_BOTTOM_RIGHT)

        // 4. Top & Bottom centered horizontal pill drag bars
        drawEdgePillHandle(
            canvas = canvas,
            cx = frameRect.centerX(),
            cy = frameRect.top,
            outRect = topPillRect,
            isActive = activeDrag == DragTarget.EDGE_TOP
        )
        drawEdgePillHandle(
            canvas = canvas,
            cx = frameRect.centerX(),
            cy = frameRect.bottom,
            outRect = bottomPillRect,
            isActive = activeDrag == DragTarget.EDGE_BOTTOM
        )

        // 5. Always-visible centered 3-button control bar: [Reset]  [Move]  [Done]
        drawCenterControlBar(canvas)

        // 6. Compact status/geometry badge above the control bar
        val activeBadge = when {
            !liveBadgeText.isNullOrEmpty() &&
                activeDrag != DragTarget.NONE &&
                activeDrag != DragTarget.BUTTON_RESET &&
                activeDrag != DragTarget.BUTTON_DONE -> liveBadgeText
            !statusBadgeText.isNullOrEmpty() -> statusBadgeText
            isMoveModeActive -> "Move ON · Drag to reposition"
            else -> null
        }
        if (!activeBadge.isNullOrEmpty()) {
            drawLiveBadge(canvas, activeBadge)
        }
    }

    private enum class Corner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

    private fun drawCornerLBracket(canvas: Canvas, corner: Corner, isActive: Boolean) {
        val ext = dp(3.5f) // extends slightly outside the border corner
        val arm = dp(if (isActive) 26f else 22f)
        val arcR = dp(10f)
        val strokeW = dp(if (isActive) 6.5f else 5.2f)

        val l = frameRect.left - ext
        val t = frameRect.top - ext
        val r = frameRect.right + ext
        val b = frameRect.bottom + ext

        workPath.reset()
        when (corner) {
            Corner.TOP_LEFT -> {
                workPath.moveTo(l, t + arm)
                workPath.lineTo(l, t + arcR)
                workPath.quadTo(l, t, l + arcR, t)
                workPath.lineTo(l + arm, t)
            }
            Corner.TOP_RIGHT -> {
                workPath.moveTo(r - arm, t)
                workPath.lineTo(r - arcR, t)
                workPath.quadTo(r, t, r, t + arcR)
                workPath.lineTo(r, t + arm)
            }
            Corner.BOTTOM_LEFT -> {
                workPath.moveTo(l, b - arm)
                workPath.lineTo(l, b - arcR)
                workPath.quadTo(l, b, l + arcR, b)
                workPath.lineTo(l + arm, b)
            }
            Corner.BOTTOM_RIGHT -> {
                workPath.moveTo(r - arm, b)
                workPath.lineTo(r - arcR, b)
                workPath.quadTo(r, b, r, b - arcR)
                workPath.lineTo(r, b - arm)
            }
        }

        // Soft drop shadow behind bracket
        canvas.save()
        canvas.translate(0f, dp(1.5f))
        bracketShadowPaint.strokeWidth = strokeW + dp(1.8f)
        canvas.drawPath(workPath, bracketShadowPaint)
        canvas.restore()

        // Outer accent casing + crisp luminous inner core
        bracketPaint.color = if (isActive) Color.WHITE else accentColor
        bracketPaint.strokeWidth = strokeW + dp(1.4f)
        canvas.drawPath(workPath, bracketPaint)

        bracketPaint.color = if (isActive) accentColor else Color.WHITE
        bracketPaint.strokeWidth = strokeW * 0.56f
        canvas.drawPath(workPath, bracketPaint)
    }

    private fun drawEdgePillHandle(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        outRect: RectF,
        isActive: Boolean
    ) {
        val pillW = dp(if (isActive) 62f else 52f)
        val pillH = dp(if (isActive) 10f else 8.2f)
        val rad = pillH / 2f
        outRect.set(cx - pillW / 2f, cy - pillH / 2f, cx + pillW / 2f, cy + pillH / 2f)

        // Shadow
        canvas.drawRoundRect(
            outRect.left,
            outRect.top + dp(1.5f),
            outRect.right,
            outRect.bottom + dp(1.5f),
            rad,
            rad,
            handleShadowPaint
        )

        // Fill
        handleFillPaint.color = if (isActive) accentColor else Color.WHITE
        canvas.drawRoundRect(outRect, rad, rad, handleFillPaint)

        // Accent border
        handleStrokePaint.color = if (isActive) Color.WHITE else accentColor
        handleStrokePaint.strokeWidth = dp(2f)
        canvas.drawRoundRect(outRect, rad, rad, handleStrokePaint)
    }

    /**
     * Always-visible labeled 3-button toolbar:
     *   Left:   Reset (Refresh icon + "Reset")
     *   Center: Move  (4-way Move icon + "Move")
     *   Right:  Done  (Checkmark icon + "Done")
     */
    private fun drawCenterControlBar(canvas: Canvas) {
        val gap = dp(8f)
        val pad = dp(8f)
        val maxBarW = (frameRect.width() - dp(20f)).coerceAtLeast(dp(196f))
        val barW = minOf(dp(276f), maxBarW)
        val barH = dp(66f).coerceAtMost((frameRect.height() - dp(32f)).coerceAtLeast(dp(56f)))
        val cx = frameRect.centerX()
        val cy = frameRect.centerY()

        pillRect.set(cx - barW / 2f, cy - barH / 2f, cx + barW / 2f, cy + barH / 2f)
        val barRadius = dp(18f)

        // Frosted dark toolbar shadow + surface + glowing accent rim
        canvas.drawRoundRect(
            pillRect.left,
            pillRect.top + dp(4f),
            pillRect.right,
            pillRect.bottom + dp(4f),
            barRadius,
            barRadius,
            pillShadowPaint
        )
        pillBgPaint.color = 0xF5141D2A.toInt()
        canvas.drawRoundRect(pillRect, barRadius, barRadius, pillBgPaint)

        borderPaint.color = Color.argb(
            215,
            Color.red(accentColor),
            Color.green(accentColor),
            Color.blue(accentColor)
        )
        borderPaint.strokeWidth = dp(1.6f)
        canvas.drawRoundRect(pillRect, barRadius, barRadius, borderPaint)

        // Three equal button slots: [Left: Reset]  [Center: Move]  [Right: Done]
        val innerH = (barH - pad * 2f).coerceAtLeast(dp(44f))
        val innerW = ((barW - pad * 2f - gap * 2f) / 3f).coerceAtLeast(dp(52f))
        val totalSpan = innerW * 3f + gap * 2f
        val startX = cx - totalSpan / 2f
        val topY = cy - innerH / 2f
        val bottomY = cy + innerH / 2f
        val btnRadius = dp(12f)

        resetBtnRect.set(startX, topY, startX + innerW, bottomY)
        moveBtnRect.set(resetBtnRect.right + gap, topY, resetBtnRect.right + gap + innerW, bottomY)
        doneBtnRect.set(moveBtnRect.right + gap, topY, moveBtnRect.right + gap + innerW, bottomY)

        // 1. Left: Reset Button
        val isResetPressed = activeDrag == DragTarget.BUTTON_RESET
        buttonFillPaint.color = if (isResetPressed) 0xFF395070.toInt() else 0xFF233146.toInt()
        canvas.drawRoundRect(resetBtnRect, btnRadius, btnRadius, buttonFillPaint)
        buttonStrokePaint.color = 0x44FFFFFF
        buttonStrokePaint.strokeWidth = dp(1f)
        canvas.drawRoundRect(resetBtnRect, btnRadius, btnRadius, buttonStrokePaint)

        drawRefreshIcon(
            canvas = canvas,
            cx = resetBtnRect.centerX(),
            cy = resetBtnRect.top + innerH * 0.36f,
            radius = minOf(dp(8.5f), innerH * 0.18f),
            color = Color.WHITE
        )
        drawControlButtonLabel(
            canvas = canvas,
            label = "Reset",
            cx = resetBtnRect.centerX(),
            cy = resetBtnRect.top + innerH * 0.75f,
            color = Color.WHITE
        )

        // 2. Center: Move Button (drag handle + tap toggle)
        val isMoveHighlighted = activeDrag == DragTarget.MOVE || isMoveModeActive
        val moveBg = when {
            activeDrag == DragTarget.MOVE -> accentColor
            isMoveModeActive -> Color.argb(
                225,
                Color.red(accentColor),
                Color.green(accentColor),
                Color.blue(accentColor)
            )
            else -> 0xFF233146.toInt()
        }
        val moveFg = if (isMoveHighlighted && Color.luminance(accentColor) > 0.6f) {
            0xFF0A0F14.toInt()
        } else {
            Color.WHITE
        }
        buttonFillPaint.color = moveBg
        canvas.drawRoundRect(moveBtnRect, btnRadius, btnRadius, buttonFillPaint)
        buttonStrokePaint.color = if (isMoveHighlighted) Color.WHITE else 0x44FFFFFF
        buttonStrokePaint.strokeWidth = dp(if (isMoveHighlighted) 1.5f else 1f)
        canvas.drawRoundRect(moveBtnRect, btnRadius, btnRadius, buttonStrokePaint)

        drawFourWayMoveIcon(
            canvas = canvas,
            cx = moveBtnRect.centerX(),
            cy = moveBtnRect.top + innerH * 0.36f,
            span = minOf(dp(9.5f), innerH * 0.20f),
            color = moveFg
        )
        drawControlButtonLabel(
            canvas = canvas,
            label = "Move",
            cx = moveBtnRect.centerX(),
            cy = moveBtnRect.top + innerH * 0.75f,
            color = moveFg
        )

        // 3. Right: Done Button (primary save & exit action)
        val isDonePressed = activeDrag == DragTarget.BUTTON_DONE
        buttonFillPaint.color = if (isDonePressed) {
            Color.argb(
                255,
                (Color.red(accentColor) * 0.82f).toInt(),
                (Color.green(accentColor) * 0.82f).toInt(),
                (Color.blue(accentColor) * 0.82f).toInt()
            )
        } else {
            accentColor
        }
        val doneFg = if (Color.luminance(accentColor) > 0.6f) 0xFF0A0F14.toInt() else Color.WHITE
        canvas.drawRoundRect(doneBtnRect, btnRadius, btnRadius, buttonFillPaint)

        drawCheckmarkIcon(
            canvas = canvas,
            cx = doneBtnRect.centerX(),
            cy = doneBtnRect.top + innerH * 0.36f,
            size = minOf(dp(8.5f), innerH * 0.18f),
            color = doneFg
        )
        drawControlButtonLabel(
            canvas = canvas,
            label = "Done",
            cx = doneBtnRect.centerX(),
            cy = doneBtnRect.top + innerH * 0.75f,
            color = doneFg
        )
    }

    private fun drawControlButtonLabel(canvas: Canvas, label: String, cx: Float, cy: Float, color: Int) {
        textPaint.color = color
        textPaint.textSize = sp(11.5f)
        val baseY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(label, cx, baseY, textPaint)
    }

    private fun drawFourWayMoveIcon(canvas: Canvas, cx: Float, cy: Float, span: Float, color: Int) {
        val head = span * 0.40f
        iconStrokePaint.color = color
        iconStrokePaint.strokeWidth = dp(2.0f)

        canvas.drawLine(cx - span, cy, cx + span, cy, iconStrokePaint)
        canvas.drawLine(cx, cy - span, cx, cy + span, iconStrokePaint)

        workPath.reset()
        // Up
        workPath.moveTo(cx - head, cy - span + head)
        workPath.lineTo(cx, cy - span)
        workPath.lineTo(cx + head, cy - span + head)
        // Down
        workPath.moveTo(cx - head, cy + span - head)
        workPath.lineTo(cx, cy + span)
        workPath.lineTo(cx + head, cy + span - head)
        // Left
        workPath.moveTo(cx - span + head, cy - head)
        workPath.lineTo(cx - span, cy)
        workPath.lineTo(cx - span + head, cy + head)
        // Right
        workPath.moveTo(cx + span - head, cy - head)
        workPath.lineTo(cx + span, cy)
        workPath.lineTo(cx + span - head, cy + head)
        canvas.drawPath(workPath, iconStrokePaint)
    }

    private fun drawRefreshIcon(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int) {
        iconStrokePaint.color = color
        iconStrokePaint.strokeWidth = dp(2.0f)
        workArcRect.set(cx - radius, cy - radius, cx + radius, cy + radius)
        // 280° circular arc ending near top-right
        canvas.drawArc(workArcRect, 35f, 285f, false, iconStrokePaint)

        // Arrowhead at end of arc (-40 degrees)
        val endRad = Math.toRadians(-40.0)
        val tipX = cx + (radius * cos(endRad)).toFloat()
        val tipY = cy + (radius * sin(endRad)).toFloat()
        val wing = radius * 0.52f

        workPath.reset()
        workPath.moveTo(tipX - wing * 0.95f, tipY - wing * 0.15f)
        workPath.lineTo(tipX, tipY)
        workPath.lineTo(tipX + wing * 0.15f, tipY - wing * 0.95f)
        canvas.drawPath(workPath, iconStrokePaint)
    }

    private fun drawCheckmarkIcon(canvas: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        iconStrokePaint.color = color
        iconStrokePaint.strokeWidth = dp(2.4f)
        workPath.reset()
        workPath.moveTo(cx - size * 0.92f, cy + size * 0.05f)
        workPath.lineTo(cx - size * 0.22f, cy + size * 0.72f)
        workPath.lineTo(cx + size * 0.95f, cy - size * 0.65f)
        canvas.drawPath(workPath, iconStrokePaint)
    }

    private fun drawLiveBadge(canvas: Canvas, label: String) {
        textPaint.textSize = sp(11.5f)
        val textW = textPaint.measureText(label)
        val badgeW = textW + dp(22f)
        val badgeH = dp(26f)
        val cx = frameRect.centerX()
        val bottom = (pillRect.top - dp(10f)).coerceAtLeast(frameRect.top + badgeH + dp(12f))
        val rect = RectF(cx - badgeW / 2f, bottom - badgeH, cx + badgeW / 2f, bottom)

        pillBgPaint.color = 0xEC101824.toInt()
        canvas.drawRoundRect(rect, badgeH / 2f, badgeH / 2f, pillBgPaint)
        textPaint.color = Color.WHITE
        val baseY = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(label, rect.centerX(), baseY, textPaint)
    }

    private fun showTemporaryStatusBadge(message: String) {
        removeCallbacks(clearStatusBadgeRunnable)
        statusBadgeText = message
        invalidate()
        postDelayed(clearStatusBadgeRunnable, 1300L)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Single-pointer lock: bind strictly to the primary pointer
                activePointerId = event.getPointerId(0)
                hasDragged = false
                startRawX = getPointerRawX(event, 0)
                startRawY = getPointerRawY(event, 0)
                startSnapshot = listener.currentGeometry()
                val touchX = event.getX(0)
                val touchY = event.getY(0)
                pressedMoveButton = isInsideExpanded(moveBtnRect, touchX, touchY, dp(4f))
                activeDrag = hitTest(touchX, touchY)

                if (activeDrag != DragTarget.NONE &&
                    activeDrag != DragTarget.BUTTON_RESET &&
                    activeDrag != DragTarget.BUTTON_DONE
                ) {
                    val snap = startSnapshot
                    if (snap != null) {
                        liveBadgeText = formatBadge(snap.keyboardHeightDp, snap.widthFraction, snap.bottomLiftDp)
                    }
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // Strictly ignore secondary pointers so accidental multi-finger touches never jump
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (activePointerId == MotionEvent.INVALID_POINTER_ID) return true
                val pointerIdx = event.findPointerIndex(activePointerId)
                if (pointerIdx < 0) return true

                val snap = startSnapshot ?: return true
                val density = resources.displayMetrics.density.coerceAtLeast(1f)
                val dxPx = getPointerRawX(event, pointerIdx) - startRawX
                val dyPx = getPointerRawY(event, pointerIdx) - startRawY
                val dxDp = dxPx / density
                val dyDp = dyPx / density

                if (abs(dxPx) > dp(4f) || abs(dyPx) > dp(4f)) {
                    hasDragged = true
                }

                when (activeDrag) {
                    DragTarget.MOVE -> {
                        val currentWidthPx = snap.screenWidthPx * snap.widthFraction
                        val maxShiftDp = (((snap.screenWidthPx - currentWidthPx) / 2f) / density)
                            .roundToInt().coerceAtLeast(0)
                        val nextOffsetX = (snap.offsetXDp + dxDp.roundToInt()).coerceIn(-maxShiftDp, maxShiftDp)
                        val nextLift = (snap.bottomLiftDp - dyDp.roundToInt()).coerceIn(0, snap.maxBottomLiftDp)
                        liveBadgeText = formatBadge(snap.keyboardHeightDp, snap.widthFraction, nextLift)
                        listener.onLiveGeometryChange(
                            keyboardHeightDp = snap.keyboardHeightDp,
                            widthFraction = snap.widthFraction,
                            offsetXDp = nextOffsetX,
                            bottomLiftDp = nextLift
                        )
                    }

                    DragTarget.EDGE_TOP -> {
                        // Dragging Top edge pill UP (-dyDp) grows height; DOWN (+dyDp) shrinks height
                        val nextHeight = (snap.keyboardHeightDp - dyDp.roundToInt())
                            .coerceIn(snap.minHeightDp, snap.maxHeightDp)
                        liveBadgeText = formatBadge(nextHeight, snap.widthFraction, snap.bottomLiftDp)
                        listener.onLiveGeometryChange(
                            keyboardHeightDp = nextHeight,
                            widthFraction = snap.widthFraction,
                            offsetXDp = snap.offsetXDp,
                            bottomLiftDp = snap.bottomLiftDp
                        )
                    }

                    DragTarget.EDGE_BOTTOM -> {
                        // Dragging Bottom edge pill adjusts floatingBottomLiftDp (moves keyboard vertically)
                        val nextLift = (snap.bottomLiftDp - dyDp.roundToInt())
                            .coerceIn(0, snap.maxBottomLiftDp)
                        liveBadgeText = formatBadge(snap.keyboardHeightDp, snap.widthFraction, nextLift)
                        listener.onLiveGeometryChange(
                            keyboardHeightDp = snap.keyboardHeightDp,
                            widthFraction = snap.widthFraction,
                            offsetXDp = snap.offsetXDp,
                            bottomLiftDp = nextLift
                        )
                    }

                    DragTarget.EDGE_LEFT,
                    DragTarget.EDGE_RIGHT,
                    DragTarget.CORNER_TOP_LEFT,
                    DragTarget.CORNER_TOP_RIGHT,
                    DragTarget.CORNER_BOTTOM_LEFT,
                    DragTarget.CORNER_BOTTOM_RIGHT -> {
                        applyCornerOrSideResize(snap, dxPx, dyDp, density)
                    }

                    else -> Unit
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val upIdx = event.actionIndex
                if (event.getPointerId(upIdx) == activePointerId) {
                    finishInteraction(event.getX(upIdx), event.getY(upIdx))
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                val idx = event.findPointerIndex(activePointerId).takeIf { it >= 0 } ?: 0
                finishInteraction(event.getX(idx), event.getY(idx))
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                val wasDragging = hasDragged && isDragGesture(activeDrag)
                resetInteractionState()
                if (wasDragging) {
                    listener.onDragEnded()
                }
                return true
            }
        }
        return true
    }

    private fun finishInteraction(upX: Float, upY: Float) {
        val target = activeDrag
        val dragged = hasDragged
        val tappedMoveBtn = pressedMoveButton && !dragged && isInsideExpanded(moveBtnRect, upX, upY, dp(6f))
        resetInteractionState()

        when (target) {
            DragTarget.BUTTON_RESET -> {
                if (isInsideExpanded(resetBtnRect, upX, upY, dp(6f))) {
                    isMoveModeActive = false
                    showTemporaryStatusBadge("Reset to default")
                    listener.onResetRequested()
                }
            }
            DragTarget.BUTTON_DONE -> {
                if (isInsideExpanded(doneBtnRect, upX, upY, dp(6f))) {
                    isMoveModeActive = false
                    removeCallbacks(clearStatusBadgeRunnable)
                    statusBadgeText = null
                    listener.onDoneRequested()
                }
            }
            DragTarget.MOVE -> {
                if (tappedMoveBtn) {
                    isMoveModeActive = !isMoveModeActive
                    if (!isMoveModeActive) {
                        removeCallbacks(clearStatusBadgeRunnable)
                        statusBadgeText = null
                    }
                    invalidate()
                } else if (dragged && isDragGesture(target)) {
                    listener.onDragEnded()
                }
            }
            else -> {
                if (dragged && isDragGesture(target)) {
                    listener.onDragEnded()
                }
            }
        }
    }

    private fun resetInteractionState() {
        activePointerId = MotionEvent.INVALID_POINTER_ID
        activeDrag = DragTarget.NONE
        pressedMoveButton = false
        hasDragged = false
        startSnapshot = null
        liveBadgeText = null
        invalidate()
    }

    private fun isDragGesture(target: DragTarget): Boolean {
        return target != DragTarget.NONE &&
            target != DragTarget.BUTTON_RESET &&
            target != DragTarget.BUTTON_DONE
    }

    private fun applyCornerOrSideResize(
        snap: KeyboardGeometrySnapshot,
        dxPx: Float,
        dyDp: Float,
        density: Float
    ) {
        val screenW = snap.screenWidthPx.coerceAtLeast(1).toFloat()
        var nextHeightDp = snap.keyboardHeightDp
        var nextWidthFrac = snap.widthFraction
        var nextOffsetXDp = snap.offsetXDp
        var nextLiftDp = snap.bottomLiftDp

        val dragsLeft = activeDrag == DragTarget.EDGE_LEFT ||
            activeDrag == DragTarget.CORNER_TOP_LEFT ||
            activeDrag == DragTarget.CORNER_BOTTOM_LEFT
        val dragsRight = activeDrag == DragTarget.EDGE_RIGHT ||
            activeDrag == DragTarget.CORNER_TOP_RIGHT ||
            activeDrag == DragTarget.CORNER_BOTTOM_RIGHT
        val dragsTop = activeDrag == DragTarget.CORNER_TOP_LEFT ||
            activeDrag == DragTarget.CORNER_TOP_RIGHT
        val dragsBottom = activeDrag == DragTarget.CORNER_BOTTOM_LEFT ||
            activeDrag == DragTarget.CORNER_BOTTOM_RIGHT

        // Horizontal width resize (75%..100%) keeping opposite vertical edge anchored
        if (dragsLeft) {
            val proposedWidth = (snap.widthFraction - dxPx / screenW)
                .coerceIn(KeyboardSettings.MIN_WIDTH_FRACTION, 1.0f)
            val deltaWidthDp = ((proposedWidth - snap.widthFraction) * screenW) / density
            nextWidthFrac = proposedWidth
            val maxShiftDp = (((1f - nextWidthFrac) * screenW / 2f) / density).roundToInt().coerceAtLeast(0)
            nextOffsetXDp = (snap.offsetXDp - (deltaWidthDp / 2f).roundToInt()).coerceIn(-maxShiftDp, maxShiftDp)
        } else if (dragsRight) {
            val proposedWidth = (snap.widthFraction + dxPx / screenW)
                .coerceIn(KeyboardSettings.MIN_WIDTH_FRACTION, 1.0f)
            val deltaWidthDp = ((proposedWidth - snap.widthFraction) * screenW) / density
            nextWidthFrac = proposedWidth
            val maxShiftDp = (((1f - nextWidthFrac) * screenW / 2f) / density).roundToInt().coerceAtLeast(0)
            nextOffsetXDp = (snap.offsetXDp + (deltaWidthDp / 2f).roundToInt()).coerceIn(-maxShiftDp, maxShiftDp)
        }

        // Vertical height resize (180dp .. 55% screen height)
        if (dragsTop) {
            nextHeightDp = (snap.keyboardHeightDp - dyDp.roundToInt())
                .coerceIn(snap.minHeightDp, snap.maxHeightDp)
        } else if (dragsBottom) {
            val proposedHeight = (snap.keyboardHeightDp + dyDp.roundToInt())
                .coerceIn(snap.minHeightDp, snap.maxHeightDp)
            val appliedDelta = proposedHeight - snap.keyboardHeightDp
            nextHeightDp = proposedHeight
            nextLiftDp = (snap.bottomLiftDp - appliedDelta).coerceIn(0, snap.maxBottomLiftDp)
        }

        liveBadgeText = formatBadge(nextHeightDp, nextWidthFrac, nextLiftDp)
        listener.onLiveGeometryChange(
            keyboardHeightDp = nextHeightDp,
            widthFraction = nextWidthFrac,
            offsetXDp = nextOffsetXDp,
            bottomLiftDp = nextLiftDp
        )
    }

    private fun hitTest(x: Float, y: Float): DragTarget {
        // 1. Always-visible 3-button control bar: [Reset]  [Move]  [Done]
        val btnSlop = dp(4f)
        if (isInsideExpanded(resetBtnRect, x, y, btnSlop)) return DragTarget.BUTTON_RESET
        if (isInsideExpanded(doneBtnRect, x, y, btnSlop)) return DragTarget.BUTTON_DONE
        if (isInsideExpanded(moveBtnRect, x, y, btnSlop)) return DragTarget.MOVE

        // 2. Four Corner L-Brackets (>= 48dp touch diameter: radius = 32dp => 64dp target)
        val cornerHitR = dp(32f)
        if (hypot(x - frameRect.left, y - frameRect.top) <= cornerHitR) return DragTarget.CORNER_TOP_LEFT
        if (hypot(x - frameRect.right, y - frameRect.top) <= cornerHitR) return DragTarget.CORNER_TOP_RIGHT
        if (hypot(x - frameRect.left, y - frameRect.bottom) <= cornerHitR) return DragTarget.CORNER_BOTTOM_LEFT
        if (hypot(x - frameRect.right, y - frameRect.bottom) <= cornerHitR) return DragTarget.CORNER_BOTTOM_RIGHT

        // 3. Top & Bottom centered edge pills (>= 48dp vertical touch target)
        val pillHalfH = dp(26f)
        val pillHalfW = dp(52f)
        if (abs(x - frameRect.centerX()) <= pillHalfW && abs(y - frameRect.top) <= pillHalfH) {
            return DragTarget.EDGE_TOP
        }
        if (abs(x - frameRect.centerX()) <= pillHalfW && abs(y - frameRect.bottom) <= pillHalfH) {
            return DragTarget.EDGE_BOTTOM
        }

        // Full top/bottom edge bands (48dp band)
        val edgeBand = dp(24f)
        if (abs(y - frameRect.top) <= edgeBand) return DragTarget.EDGE_TOP
        if (abs(y - frameRect.bottom) <= edgeBand) return DragTarget.EDGE_BOTTOM

        // 4. Left / Right side borders for direct width adjustment
        if (abs(x - frameRect.left) <= edgeBand) return DragTarget.EDGE_LEFT
        if (abs(x - frameRect.right) <= edgeBand) return DragTarget.EDGE_RIGHT

        // 5. Dragging anywhere else inside the overlay moves the keyboard freely
        return DragTarget.MOVE
    }

    private fun isInsideExpanded(rect: RectF, x: Float, y: Float, slop: Float): Boolean {
        return x >= rect.left - slop && x <= rect.right + slop &&
            y >= rect.top - slop && y <= rect.bottom + slop
    }

    private fun getPointerRawX(event: MotionEvent, pointerIndex: Int): Float {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            event.getRawX(pointerIndex)
        } else {
            event.rawX + (event.getX(pointerIndex) - event.getX(0))
        }
    }

    private fun getPointerRawY(event: MotionEvent, pointerIndex: Int): Float {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            event.getRawY(pointerIndex)
        } else {
            event.rawY + (event.getY(pointerIndex) - event.getY(0))
        }
    }

    private fun formatBadge(heightDp: Int, widthFrac: Float, bottomLiftDp: Int): String {
        val wPct = (widthFrac * 100f).roundToInt()
        return if (bottomLiftDp > 0) {
            "${heightDp}dp · W $wPct% · ↑${bottomLiftDp}dp"
        } else {
            "${heightDp}dp · W $wPct% · Docked"
        }
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
