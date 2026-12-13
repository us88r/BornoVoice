package com.offlinevoice.android.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Gboard-style interactive drag-to-resize and drag-to-move overlay covering the entire
 * BornoVoice keyboard (top toolbar, suggestion strip, and all key rows).
 *
 * Features:
 * - Semi-transparent blue/accent bounding box with 8 circular drag handles (4 edges + 4 corners)
 * - Centered floating horizontal pill bar with:
 *   (a) "Reset" button
 *   (b) Center 4-way move handle icon (Up/Down/Left/Right arrows)
 *   (c) "Done" button
 * - Dragging edge/corner handles resizes width and height live within safe screen bounds
 * - Dragging the 4-way move handle (or overlay interior) shifts X and lifts Y anywhere on screen
 */
class KeyboardResizeOverlayView(
    context: Context,
    private val listener: ResizeOverlayListener
) : View(context) {

    interface ResizeOverlayListener {
        fun currentGeometry(): KeyboardGeometrySnapshot
        fun onLiveGeometryChange(
            rowHeightDp: Int,
            widthFraction: Float,
            offsetXDp: Int,
            bottomLiftDp: Int
        )
        fun onResetRequested()
        fun onDoneRequested()
    }

    data class KeyboardGeometrySnapshot(
        val rowHeightDp: Int,
        val widthFraction: Float,
        val offsetXDp: Int,
        val bottomLiftDp: Int,
        val rowCount: Int,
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

    private var accentColor: Int = 0xFF3B82F6.toInt()
    private var activeDrag: DragTarget = DragTarget.NONE
    private var startRawX = 0f
    private var startRawY = 0f
    private var startSnapshot: KeyboardGeometrySnapshot? = null
    private var liveBadgeText: String? = null

    // Computed layout rects (updated on draw/size)
    private val frameRect = RectF()
    private val pillRect = RectF()
    private val resetBtnRect = RectF()
    private val moveHandleRect = RectF()
    private val doneBtnRect = RectF()

    // Reusable paints
    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val handleShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x55000000
    }
    private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
    }
    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x66000000
    }
    private val buttonFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val arrowPath = Path()

    fun setAccentColor(color: Int) {
        // Blend slightly with signature Gboard-blue if theme accent is very dark/desaturated
        val r = (Color.red(color) * 0.45f + 59f * 0.55f).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * 0.45f + 130f * 0.55f).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * 0.45f + 246f * 0.55f).toInt().coerceIn(0, 255)
        accentColor = Color.rgb(r, g, b)
        invalidate()
    }

    /**
     * Critical for FrameLayout(WRAP_CONTENT) inside InputMethodService:
     * Never claim AT_MOST (which would expand to the entire screen height).
     * Return 0 on pass 1 so FrameLayout measures keyboardCardContainer first,
     * then receive EXACTLY(keyboardWidth, keyboardHeight) on pass 2 so this
     * overlay wraps strictly around the keyboard (toolbar + suggestion strip + keys).
     */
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val inset = dp(2f)
        frameRect.set(inset, inset, w - inset, h - inset)
        val cornerRadius = dp(14f)

        // 1. Dimmed scrim + translucent blue/accent fill tightly covering ONLY the keyboard
        scrimPaint.color = 0x6A0C1524
        canvas.drawRoundRect(frameRect, cornerRadius, cornerRadius, scrimPaint)

        tintPaint.color = Color.argb(
            48,
            Color.red(accentColor),
            Color.green(accentColor),
            Color.blue(accentColor)
        )
        canvas.drawRoundRect(frameRect, cornerRadius, cornerRadius, tintPaint)

        // 2. Crisp bounding box stroke strictly hugging the keyboard perimeter
        borderPaint.color = accentColor
        borderPaint.strokeWidth = dp(2.5f)
        canvas.drawRoundRect(frameRect, cornerRadius, cornerRadius, borderPaint)

        // 3. Circular drag handles on all 4 edges + 4 corners (flush inside perimeter so never clipped)
        val hp = dp(7.5f)
        val leftX = frameRect.left + hp
        val rightX = frameRect.right - hp
        val topY = frameRect.top + hp
        val bottomY = frameRect.bottom - hp

        drawDragHandle(canvas, frameRect.centerX(), topY, activeDrag == DragTarget.EDGE_TOP)
        drawDragHandle(canvas, frameRect.centerX(), bottomY, activeDrag == DragTarget.EDGE_BOTTOM)
        drawDragHandle(canvas, leftX, frameRect.centerY(), activeDrag == DragTarget.EDGE_LEFT)
        drawDragHandle(canvas, rightX, frameRect.centerY(), activeDrag == DragTarget.EDGE_RIGHT)

        drawDragHandle(canvas, leftX, topY, activeDrag == DragTarget.CORNER_TOP_LEFT)
        drawDragHandle(canvas, rightX, topY, activeDrag == DragTarget.CORNER_TOP_RIGHT)
        drawDragHandle(canvas, leftX, bottomY, activeDrag == DragTarget.CORNER_BOTTOM_LEFT)
        drawDragHandle(canvas, rightX, bottomY, activeDrag == DragTarget.CORNER_BOTTOM_RIGHT)

        // 4. Floating centered horizontal pill bar (Reset | 4-way Move Handle | Done)
        drawCenterPillBar(canvas)

        // 5. Optional live dimension badge right above the pill during active drag
        val badge = liveBadgeText
        if (!badge.isNullOrEmpty() && activeDrag != DragTarget.NONE &&
            activeDrag != DragTarget.BUTTON_RESET && activeDrag != DragTarget.BUTTON_DONE
        ) {
            drawLiveBadge(canvas, badge)
        }
    }

    private fun drawDragHandle(canvas: Canvas, cx: Float, cy: Float, isActive: Boolean) {
        val radius = dp(if (isActive) 8.5f else 6.8f)
        canvas.drawCircle(cx, cy + dp(1.2f), radius + dp(0.8f), handleShadowPaint)

        handleFillPaint.color = if (isActive) accentColor else Color.WHITE
        canvas.drawCircle(cx, cy, radius, handleFillPaint)

        handleStrokePaint.color = if (isActive) Color.WHITE else accentColor
        handleStrokePaint.strokeWidth = dp(2.2f)
        canvas.drawCircle(cx, cy, radius, handleStrokePaint)
    }

    private fun drawCenterPillBar(canvas: Canvas) {
        val pillH = dp(48f)
        val maxPillW = (frameRect.width() - dp(24f)).coerceAtLeast(dp(190f))
        val pillW = minOf(dp(232f), maxPillW)
        val cx = frameRect.centerX()
        val cy = frameRect.centerY()

        pillRect.set(cx - pillW / 2f, cy - pillH / 2f, cx + pillW / 2f, cy + pillH / 2f)
        val pillRadius = pillH / 2f

        // Pill elevation shadow + dark frosted background + accent rim
        canvas.drawRoundRect(
            pillRect.left,
            pillRect.top + dp(3f),
            pillRect.right,
            pillRect.bottom + dp(3f),
            pillRadius,
            pillRadius,
            pillShadowPaint
        )
        pillBgPaint.color = 0xF2151E2B.toInt()
        canvas.drawRoundRect(pillRect, pillRadius, pillRadius, pillBgPaint)

        borderPaint.color = Color.argb(180, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        borderPaint.strokeWidth = dp(1.4f)
        canvas.drawRoundRect(pillRect, pillRadius, pillRadius, borderPaint)

        // Sub-regions inside pill: [Reset]  (4-way Move)  [Done]
        val pad = dp(5f)
        val moveSize = pillH - pad * 2f
        val sideW = ((pillW - moveSize - pad * 4f) / 2f).coerceAtLeast(dp(56f))

        resetBtnRect.set(
            pillRect.left + pad,
            pillRect.top + pad,
            pillRect.left + pad + sideW,
            pillRect.bottom - pad
        )
        moveHandleRect.set(
            cx - moveSize / 2f,
            cy - moveSize / 2f,
            cx + moveSize / 2f,
            cy + moveSize / 2f
        )
        doneBtnRect.set(
            pillRect.right - pad - sideW,
            pillRect.top + pad,
            pillRect.right - pad,
            pillRect.bottom - pad
        )

        // (a) Reset button
        buttonFillPaint.color = if (activeDrag == DragTarget.BUTTON_RESET) 0xFF334155.toInt() else 0xFF233044.toInt()
        canvas.drawRoundRect(resetBtnRect, resetBtnRect.height() / 2f, resetBtnRect.height() / 2f, buttonFillPaint)
        textPaint.color = Color.WHITE
        textPaint.textSize = sp(12.5f)
        val resetBaseY = resetBtnRect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText("Reset", resetBtnRect.centerX(), resetBaseY, textPaint)

        // (b) Center 4-way drag/move circular handle
        val isMoving = activeDrag == DragTarget.MOVE
        buttonFillPaint.color = if (isMoving) Color.WHITE else accentColor
        canvas.drawCircle(moveHandleRect.centerX(), moveHandleRect.centerY(), moveHandleRect.width() / 2f, buttonFillPaint)
        drawFourWayMoveArrows(
            canvas = canvas,
            cx = moveHandleRect.centerX(),
            cy = moveHandleRect.centerY(),
            span = moveHandleRect.width() * 0.30f,
            color = if (isMoving) accentColor else Color.WHITE
        )

        // (c) Done button
        buttonFillPaint.color = if (activeDrag == DragTarget.BUTTON_DONE) {
            Color.argb(255, (Color.red(accentColor) * 0.85f).toInt(), (Color.green(accentColor) * 0.85f).toInt(), (Color.blue(accentColor) * 0.85f).toInt())
        } else {
            accentColor
        }
        canvas.drawRoundRect(doneBtnRect, doneBtnRect.height() / 2f, doneBtnRect.height() / 2f, buttonFillPaint)
        textPaint.color = if (Color.luminance(accentColor) > 0.6f) 0xFF0A0F14.toInt() else Color.WHITE
        textPaint.textSize = sp(12.5f)
        val doneBaseY = doneBtnRect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText("Done", doneBtnRect.centerX(), doneBaseY, textPaint)
    }

    private fun drawFourWayMoveArrows(canvas: Canvas, cx: Float, cy: Float, span: Float, color: Int) {
        val head = span * 0.42f
        arrowPaint.color = color
        arrowPaint.strokeWidth = dp(2f)

        // Cross axes
        canvas.drawLine(cx - span, cy, cx + span, cy, arrowPaint)
        canvas.drawLine(cx, cy - span, cx, cy + span, arrowPaint)

        // 4 Arrowheads (Up, Down, Left, Right)
        arrowPath.reset()
        // Up
        arrowPath.moveTo(cx - head, cy - span + head)
        arrowPath.lineTo(cx, cy - span)
        arrowPath.lineTo(cx + head, cy - span + head)
        // Down
        arrowPath.moveTo(cx - head, cy + span - head)
        arrowPath.lineTo(cx, cy + span)
        arrowPath.lineTo(cx + head, cy + span - head)
        // Left
        arrowPath.moveTo(cx - span + head, cy - head)
        arrowPath.lineTo(cx - span, cy)
        arrowPath.lineTo(cx - span + head, cy + head)
        // Right
        arrowPath.moveTo(cx + span - head, cy - head)
        arrowPath.lineTo(cx + span, cy)
        arrowPath.lineTo(cx + span - head, cy + head)

        canvas.drawPath(arrowPath, arrowPaint)
    }

    private fun drawLiveBadge(canvas: Canvas, label: String) {
        textPaint.textSize = sp(11.5f)
        val textW = textPaint.measureText(label)
        val badgeW = textW + dp(20f)
        val badgeH = dp(26f)
        val cx = frameRect.centerX()
        val bottom = (pillRect.top - dp(10f)).coerceAtLeast(frameRect.top + badgeH + dp(6f))
        val rect = RectF(cx - badgeW / 2f, bottom - badgeH, cx + badgeW / 2f, bottom)

        pillBgPaint.color = 0xE8101824.toInt()
        canvas.drawRoundRect(rect, badgeH / 2f, badgeH / 2f, pillBgPaint)
        textPaint.color = Color.WHITE
        val baseY = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(label, rect.centerX(), baseY, textPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val x = event.x
                val y = event.y
                startRawX = event.rawX
                startRawY = event.rawY
                startSnapshot = listener.currentGeometry()
                activeDrag = hitTest(x, y)
                if (activeDrag != DragTarget.NONE &&
                    activeDrag != DragTarget.BUTTON_RESET &&
                    activeDrag != DragTarget.BUTTON_DONE
                ) {
                    val snap = startSnapshot
                    if (snap != null) {
                        liveBadgeText = formatBadge(snap.widthFraction, snap.rowHeightDp, snap.bottomLiftDp)
                    }
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val snap = startSnapshot ?: return true
                val density = resources.displayMetrics.density.coerceAtLeast(1f)
                val dxPx = event.rawX - startRawX
                val dyPx = event.rawY - startRawY
                val dxDp = dxPx / density
                val dyDp = dyPx / density

                when (activeDrag) {
                    DragTarget.MOVE -> {
                        val currentWidthPx = snap.screenWidthPx * snap.widthFraction
                        val maxShiftDp = (((snap.screenWidthPx - currentWidthPx) / 2f) / density)
                            .roundToInt().coerceAtLeast(0)
                        val nextOffsetX = (snap.offsetXDp + dxDp.roundToInt()).coerceIn(-maxShiftDp, maxShiftDp)
                        val nextLift = (snap.bottomLiftDp - dyDp.roundToInt()).coerceIn(0, snap.maxBottomLiftDp)
                        liveBadgeText = formatBadge(snap.widthFraction, snap.rowHeightDp, nextLift)
                        listener.onLiveGeometryChange(
                            rowHeightDp = snap.rowHeightDp,
                            widthFraction = snap.widthFraction,
                            offsetXDp = nextOffsetX,
                            bottomLiftDp = nextLift
                        )
                    }

                    DragTarget.EDGE_TOP,
                    DragTarget.EDGE_BOTTOM,
                    DragTarget.EDGE_LEFT,
                    DragTarget.EDGE_RIGHT,
                    DragTarget.CORNER_TOP_LEFT,
                    DragTarget.CORNER_TOP_RIGHT,
                    DragTarget.CORNER_BOTTOM_LEFT,
                    DragTarget.CORNER_BOTTOM_RIGHT -> {
                        applyResizeDrag(snap, dxPx, dxDp, dyDp, density)
                    }

                    else -> Unit
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP -> {
                val x = event.x
                val y = event.y
                val target = activeDrag
                activeDrag = DragTarget.NONE
                startSnapshot = null
                liveBadgeText = null
                invalidate()

                when (target) {
                    DragTarget.BUTTON_RESET -> {
                        if (resetBtnRect.contains(x, y)) {
                            listener.onResetRequested()
                        }
                    }
                    DragTarget.BUTTON_DONE -> {
                        if (doneBtnRect.contains(x, y)) {
                            listener.onDoneRequested()
                        }
                    }
                    else -> Unit
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                activeDrag = DragTarget.NONE
                startSnapshot = null
                liveBadgeText = null
                invalidate()
                return true
            }
        }
        return true
    }

    private fun applyResizeDrag(
        snap: KeyboardGeometrySnapshot,
        dxPx: Float,
        dxDp: Float,
        dyDp: Float,
        density: Float
    ) {
        val screenW = snap.screenWidthPx.coerceAtLeast(1).toFloat()
        val rows = snap.rowCount.coerceAtLeast(4).toFloat()

        var nextRowH = snap.rowHeightDp
        var nextWidthFrac = snap.widthFraction
        var nextOffsetXDp = snap.offsetXDp
        var nextLiftDp = snap.bottomLiftDp

        val dragsLeft = activeDrag == DragTarget.EDGE_LEFT ||
            activeDrag == DragTarget.CORNER_TOP_LEFT ||
            activeDrag == DragTarget.CORNER_BOTTOM_LEFT
        val dragsRight = activeDrag == DragTarget.EDGE_RIGHT ||
            activeDrag == DragTarget.CORNER_TOP_RIGHT ||
            activeDrag == DragTarget.CORNER_BOTTOM_RIGHT
        val dragsTop = activeDrag == DragTarget.EDGE_TOP ||
            activeDrag == DragTarget.CORNER_TOP_LEFT ||
            activeDrag == DragTarget.CORNER_TOP_RIGHT
        val dragsBottom = activeDrag == DragTarget.EDGE_BOTTOM ||
            activeDrag == DragTarget.CORNER_BOTTOM_LEFT ||
            activeDrag == DragTarget.CORNER_BOTTOM_RIGHT

        // Horizontal resize keeping the opposite edge anchored
        if (dragsLeft) {
            val proposedWidthFrac = (snap.widthFraction - dxPx / screenW).coerceIn(0.68f, 1.0f)
            val appliedDeltaWidthDp = ((proposedWidthFrac - snap.widthFraction) * screenW) / density
            nextWidthFrac = proposedWidthFrac
            // Moving left edge outward (-dx) shifts center left by half the delta width
            val maxShiftDp = (((1f - nextWidthFrac) * screenW / 2f) / density).roundToInt().coerceAtLeast(0)
            nextOffsetXDp = (snap.offsetXDp - (appliedDeltaWidthDp / 2f).roundToInt()).coerceIn(-maxShiftDp, maxShiftDp)
        } else if (dragsRight) {
            val proposedWidthFrac = (snap.widthFraction + dxPx / screenW).coerceIn(0.68f, 1.0f)
            val appliedDeltaWidthDp = ((proposedWidthFrac - snap.widthFraction) * screenW) / density
            nextWidthFrac = proposedWidthFrac
            // Moving right edge outward (+dx) shifts center right by half the delta width
            val maxShiftDp = (((1f - nextWidthFrac) * screenW / 2f) / density).roundToInt().coerceAtLeast(0)
            nextOffsetXDp = (snap.offsetXDp + (appliedDeltaWidthDp / 2f).roundToInt()).coerceIn(-maxShiftDp, maxShiftDp)
        }

        // Vertical resize
        if (dragsTop) {
            // Dragging top edge UP (-dyDp) grows height while bottom stays anchored;
            // if keyboard is near the top limit, yield bottomLiftDp smoothly so it never gets stuck off-screen
            val proposedRowH = (snap.rowHeightDp - (dyDp / rows).roundToInt()).coerceIn(34, 72)
            val heightGrowthDp = ((proposedRowH - snap.rowHeightDp) * rows).roundToInt()
            nextRowH = proposedRowH
            val maxSafeLiftAfterGrow = (snap.maxBottomLiftDp - heightGrowthDp.coerceAtLeast(0)).coerceAtLeast(0)
            nextLiftDp = snap.bottomLiftDp.coerceAtMost(maxSafeLiftAfterGrow)
        } else if (dragsBottom) {
            // Dragging bottom edge DOWN (+dyDp) grows height & lowers bottom lift so top edge stays anchored;
            // dragging bottom edge UP (-dyDp) shrinks height & lifts bottom edge upward
            val proposedRowH = (snap.rowHeightDp + (dyDp / rows).roundToInt()).coerceIn(34, 72)
            val actualHeightDeltaDp = ((proposedRowH - snap.rowHeightDp) * rows).roundToInt()
            nextRowH = proposedRowH
            nextLiftDp = (snap.bottomLiftDp - actualHeightDeltaDp).coerceIn(0, snap.maxBottomLiftDp)
        }

        liveBadgeText = formatBadge(nextWidthFrac, nextRowH, nextLiftDp)
        listener.onLiveGeometryChange(
            rowHeightDp = nextRowH,
            widthFraction = nextWidthFrac,
            offsetXDp = nextOffsetXDp,
            bottomLiftDp = nextLiftDp
        )
    }

    private fun hitTest(x: Float, y: Float): DragTarget {
        // 1. Center pill buttons take highest priority
        if (resetBtnRect.contains(x, y)) return DragTarget.BUTTON_RESET
        if (doneBtnRect.contains(x, y)) return DragTarget.BUTTON_DONE
        if (moveHandleRect.contains(x, y)) return DragTarget.MOVE

        val hitR = dp(28f)
        val hp = dp(7.5f)
        val leftX = frameRect.left + hp
        val rightX = frameRect.right - hp
        val topY = frameRect.top + hp
        val bottomY = frameRect.bottom - hp

        // 2. Corner circular handles
        if (hypot(x - leftX, y - topY) <= hitR) return DragTarget.CORNER_TOP_LEFT
        if (hypot(x - rightX, y - topY) <= hitR) return DragTarget.CORNER_TOP_RIGHT
        if (hypot(x - leftX, y - bottomY) <= hitR) return DragTarget.CORNER_BOTTOM_LEFT
        if (hypot(x - rightX, y - bottomY) <= hitR) return DragTarget.CORNER_BOTTOM_RIGHT

        // 3. Edge circular handles & edge strips
        val edgeSlop = dp(22f)
        if (hypot(x - frameRect.centerX(), y - topY) <= hitR || y <= frameRect.top + edgeSlop) {
            return DragTarget.EDGE_TOP
        }
        if (hypot(x - frameRect.centerX(), y - bottomY) <= hitR || y >= frameRect.bottom - edgeSlop) {
            return DragTarget.EDGE_BOTTOM
        }
        if (hypot(x - leftX, y - frameRect.centerY()) <= hitR || x <= frameRect.left + edgeSlop) {
            return DragTarget.EDGE_LEFT
        }
        if (hypot(x - rightX, y - frameRect.centerY()) <= hitR || x >= frameRect.right - edgeSlop) {
            return DragTarget.EDGE_RIGHT
        }

        // 4. Dragging anywhere else inside the dimmed keyboard overlay moves the keyboard freely
        return DragTarget.MOVE
    }

    private fun formatBadge(widthFrac: Float, rowHeightDp: Int, bottomLiftDp: Int): String {
        val wPct = (widthFrac * 100f).roundToInt()
        val hPct = ((rowHeightDp / 50f) * 100f).roundToInt()
        return if (bottomLiftDp > 0) {
            "W $wPct% · H $hPct% · ↑${bottomLiftDp}dp"
        } else {
            "W $wPct% · H $hPct% · Docked"
        }
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
