package com.offlinevoice.android.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.example.R
import com.offlinevoice.core.keyboard.KeyAction
import com.offlinevoice.core.keyboard.KeySpec
import com.offlinevoice.core.keyboard.KeyboardLayer
import com.offlinevoice.core.keyboard.KeyboardLayoutProvider
import com.offlinevoice.core.keyboard.KeyboardSettings
import com.offlinevoice.core.keyboard.KeyboardThemeCatalog
import com.offlinevoice.core.keyboard.KeyboardThemeSpec
import com.offlinevoice.core.keyboard.OneHandedMode
import com.offlinevoice.core.keyboard.SmartEnterAction
import com.offlinevoice.core.keyboard.SmartEnterSpec
import com.offlinevoice.core.keyboard.ThemeSurfaceStyle
import java.io.File
import kotlin.math.abs

/**
 * Ultra-responsive single-View Canvas keyboard grid supporting:
 * - All 12 languages + Shift/Caps/Symbols + Number Row
 * - 105 themes (Solid, Gradients, RGB Glow/Animated, Glassmorphism, Luxury Textures, Custom Photo)
 * - Key design customization (Borders, Corner Radius, 3D Shadows, Blur & Dim Opacity)
 * - Floating Key Popup Preview & Long-Press alternate character strip
 * - Continuous Backspace key-repeat + Swipe-Left Backspace word deletion
 * - Spacebar slide cursor control & Spacebar swipe language switching
 * - One-Handed Mode (Left/Right) & 4 Height presets
 */
class KeyboardCanvasView(
    context: Context,
    private val listener: KeyboardInteractionListener
) : View(context) {

    interface KeyboardInteractionListener {
        fun onKeyAction(action: KeyAction, isLongPress: Boolean = false)
        fun onBackspaceWordSwipe()
        fun onSpacebarCursorDelta(delta: Int)
        fun onSpacebarLanguageSwipe(forward: Boolean)
        fun onKeyPressedFeedback(action: KeyAction)
    }

    private data class KeyBounds(
        val spec: KeySpec,
        val rect: RectF
    )

    private var settings: KeyboardSettings = KeyboardSettings()
    private var theme: KeyboardThemeSpec = KeyboardThemeCatalog.findById(settings.selectedThemeId)
    private var layer: KeyboardLayer = KeyboardLayer.NORMAL
    private var activeBanglaConsonant: String? = null
    private var rows: List<List<KeySpec>> = emptyList()
    private val keyBounds = mutableListOf<KeyBounds>()
    private var targetCanvasHeightPx: Int = 0
    private var enterSpec: SmartEnterSpec = SmartEnterSpec(
        action = SmartEnterAction.NEWLINE,
        imeActionId = SmartEnterAction.IME_ACTION_NONE,
        customLabel = null,
        shouldSubmitAction = false
    )

    private var customBgPathLoaded: String? = null
    private var customBgBlurLoaded: Float = -1f
    private var customBgBitmap: Bitmap? = null

    // Touch & gesture state
    private var activeKey: KeyBounds? = null
    private var downX = 0f
    private var downY = 0f
    private var lastGestureX = 0f
    private var gestureConsumed = false
    private var longPressTriggered = false
    private var longPressOptions: List<String> = emptyList()
    private var longPressSelectedIdx = 0
    private var longPressAnchorRect: RectF? = null

    private val handler = Handler(Looper.getMainLooper())
    private var rgbPhase = 0f

    private val rgbTicker = object : Runnable {
        override fun run() {
            if (theme.surfaceStyle == ThemeSurfaceStyle.RGB_ANIMATED && isAttachedToWindow && visibility == VISIBLE) {
                rgbPhase = (rgbPhase + 6f) % 360f
                invalidate()
                handler.postDelayed(this, 60L)
            }
        }
    }

    private val backspaceRepeatRunnable = object : Runnable {
        override fun run() {
            val key = activeKey
            if (key != null &&
                key.spec.action is KeyAction.Backspace &&
                !gestureConsumed &&
                isAttachedToWindow &&
                visibility == VISIBLE
            ) {
                longPressTriggered = true
                listener.onKeyAction(KeyAction.Backspace, isLongPress = true)
                listener.onKeyPressedFeedback(KeyAction.Backspace)
                handler.postDelayed(this, 60L)
            }
        }
    }

    private val longPressRunnable = Runnable {
        val key = activeKey ?: return@Runnable
        if (gestureConsumed) return@Runnable
        when (val action = key.spec.action) {
            is KeyAction.Text -> {
                if (settings.longPressForSymbols && action.longPressOptions.isNotEmpty()) {
                    longPressTriggered = true
                    longPressOptions = action.longPressOptions
                    longPressSelectedIdx = 0
                    longPressAnchorRect = key.rect
                    listener.onKeyPressedFeedback(action)
                    invalidate()
                }
            }
            is KeyAction.Backspace -> {
                handler.post(backspaceRepeatRunnable)
            }
            else -> Unit
        }
    }

    // Reusable Paints (zero allocations in onDraw)
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val texturePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val subLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
    }
    private val popupBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val popupTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val dstRect = Rect()
    private val backspaceDrawable = ContextCompat.getDrawable(context, R.drawable.ic_keyboard_backspace)
        ?.mutate()
    private val enterReturnDrawable = ContextCompat.getDrawable(context, R.drawable.ic_keyboard_enter_return)
        ?.mutate()
    private val enterGoDrawable = ContextCompat.getDrawable(context, R.drawable.ic_keyboard_enter_go)
        ?.mutate()
    private val enterSendDrawable = ContextCompat.getDrawable(context, R.drawable.ic_keyboard_enter_send)
        ?.mutate()
    private val enterSearchDrawable = ContextCompat.getDrawable(context, R.drawable.ic_keyboard_enter_search)
        ?.mutate()
    private val enterNextDrawable = ContextCompat.getDrawable(context, R.drawable.ic_keyboard_enter_next)
        ?.mutate()
    private val enterDoneDrawable = ContextCompat.getDrawable(context, R.drawable.ic_keyboard_enter_done)
        ?.mutate()

    init {
        rebuildRows()
    }

    fun setEnterAction(spec: SmartEnterSpec) {
        if (enterSpec != spec) {
            enterSpec = spec
            invalidate()
        }
    }

    fun currentRowCount(): Int = rows.size.coerceAtLeast(4)

    fun setTargetCanvasHeightPx(heightPx: Int) {
        val clamped = heightPx.coerceAtLeast(0)
        if (targetCanvasHeightPx != clamped) {
            targetCanvasHeightPx = clamped
            requestLayout()
            invalidate()
        }
    }

    fun applyState(
        newSettings: KeyboardSettings,
        newLayer: KeyboardLayer,
        activeBanglaConsonant: String? = null
    ) {
        val oldRowCount = rows.size
        val heightChanged = settings.effectiveRowHeightDp != newSettings.effectiveRowHeightDp ||
            settings.keyboardHeightDp != newSettings.keyboardHeightDp ||
            settings.showNumberRow != newSettings.showNumberRow ||
            settings.isFloatingMode != newSettings.isFloatingMode ||
            settings.effectiveWidthFraction != newSettings.effectiveWidthFraction ||
            settings.hasCustomPlacement != newSettings.hasCustomPlacement
        val bgChanged = settings.keyDesign.customBackgroundPath != newSettings.keyDesign.customBackgroundPath ||
            settings.keyDesign.backgroundBlurRadius != newSettings.keyDesign.backgroundBlurRadius

        settings = newSettings
        layer = newLayer
        this.activeBanglaConsonant = activeBanglaConsonant
        theme = KeyboardThemeCatalog.findById(newSettings.selectedThemeId)
        rebuildRows()

        if (bgChanged) {
            loadCustomBackgroundIfNeeded()
        }

        if (heightChanged || rows.size != oldRowCount) {
            requestLayout()
            computeKeyBounds(width, height)
        } else {
            computeKeyBounds(width, height)
        }

        val held = activeKey
        if (held != null && held.spec.action is KeyAction.Backspace) {
            activeKey = keyBounds.firstOrNull { it.spec.action is KeyAction.Backspace } ?: held
        }

        handler.removeCallbacks(rgbTicker)
        if (theme.surfaceStyle == ThemeSurfaceStyle.RGB_ANIMATED) {
            handler.post(rgbTicker)
        }
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (theme.surfaceStyle == ThemeSurfaceStyle.RGB_ANIMATED) {
            handler.removeCallbacks(rgbTicker)
            handler.post(rgbTicker)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacksAndMessages(null)
        resetTouchState()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE) {
            handler.removeCallbacks(longPressRunnable)
            handler.removeCallbacks(backspaceRepeatRunnable)
            resetTouchState()
            invalidate()
        }
    }

    private fun rebuildRows() {
        rows = KeyboardLayoutProvider.buildRows(
            language = settings.activeLanguage,
            layer = layer,
            showNumberRow = settings.showNumberRow,
            showCommaKey = settings.showCommaKey,
            showPeriodKey = settings.showPeriodKey,
            showSymbolHints = settings.longPressForSymbols,
            activeBanglaConsonant = activeBanglaConsonant
        )
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredWidth = MeasureSpec.getSize(widthMeasureSpec)
        val rowCount = rows.size.coerceAtLeast(4)
        val desiredHeight = if (targetCanvasHeightPx > 0) {
            targetCanvasHeightPx.coerceAtLeast(dp(100f).toInt())
        } else {
            val rowHeightPx = dp(settings.effectiveRowHeightDp.toFloat()).toInt()
            val verticalPad = dp(12f).toInt()
            rowCount * rowHeightPx + verticalPad
        }
        setMeasuredDimension(desiredWidth, desiredHeight)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeKeyBounds(w, h)
    }

    private fun computeKeyBounds(totalW: Int, totalH: Int) {
        keyBounds.clear()
        if (totalW <= 0 || totalH <= 0 || rows.isEmpty()) return

        val widthScale = (totalW / dp(360f)).coerceIn(0.72f, 1.15f)
        val actualRowPx = totalH / rows.size.coerceAtLeast(4).toFloat()
        val heightScale = (actualRowPx / dp(48f)).coerceIn(0.62f, 1.35f)

        val sideMargin = dp(4f * widthScale)
        val topPad = dp(6f * heightScale)
        val bottomPad = dp(6f * heightScale)
        val gapX = dp(4.5f * widthScale)
        val gapY = dp(6f * heightScale)

        val usableTotalW = totalW - sideMargin * 2f
        val oneHandFrac = settings.effectiveWidthFraction.coerceIn(0.75f, 0.92f)
        val (contentLeft, contentWidth) = if (settings.hasCustomPlacement) {
            Pair(sideMargin, usableTotalW)
        } else {
            when (settings.oneHandedMode) {
                OneHandedMode.OFF -> Pair(sideMargin, usableTotalW)
                OneHandedMode.LEFT -> Pair(sideMargin, usableTotalW * oneHandFrac)
                OneHandedMode.RIGHT -> Pair(sideMargin + usableTotalW * (1f - oneHandFrac), usableTotalW * oneHandFrac)
            }
        }

        val rowHeight = (totalH - topPad - bottomPad - gapY * (rows.size - 1)) / rows.size.toFloat()

        rows.forEachIndexed { rowIndex, row ->
            val totalWeight = row.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f)
            val totalGaps = gapX * (row.size - 1)
            val availableW = (contentWidth - totalGaps).coerceAtLeast(1f)

            // Center narrower rows (like home row ASDFGHJKL) slightly like Gboard
            val isInsetRow = row.size in 8..9 && rowIndex == (if (settings.showNumberRow) 2 else 1)
            val rowPad = if (isInsetRow) contentWidth * 0.03f else 0f
            val rowAvailableW = availableW - rowPad * 2f

            var cursorX = contentLeft + rowPad
            val top = topPad + rowIndex * (rowHeight + gapY)
            val bottom = top + rowHeight

            for (spec in row) {
                val keyW = rowAvailableW * (spec.weight / totalWeight)
                keyBounds.add(
                    KeyBounds(
                        spec = spec,
                        rect = RectF(cursorX, top, cursorX + keyW, bottom)
                    )
                )
                cursorX += keyW + gapX
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        drawBackground(canvas, w, h)
        drawKeys(canvas)
        drawActivePopup(canvas)
    }

    private fun drawBackground(canvas: Canvas, w: Float, h: Float) {
        val customBmp = customBgBitmap
        if (customBmp != null && !customBmp.isRecycled) {
            dstRect.set(0, 0, width, height)
            canvas.drawBitmap(customBmp, null, dstRect, null)
            val dimAlpha = (settings.keyDesign.backgroundDimOpacity.coerceIn(0f, 0.9f) * 255).toInt()
            bgPaint.shader = null
            bgPaint.color = Color.argb(dimAlpha, 0, 0, 0)
            canvas.drawRect(0f, 0f, w, h, bgPaint)
            return
        }

        if (theme.bgStart != theme.bgEnd) {
            bgPaint.shader = LinearGradient(
                0f, 0f, w, h,
                theme.bgStart.toInt(),
                theme.bgEnd.toInt(),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, bgPaint)
            bgPaint.shader = null
        } else {
            bgPaint.shader = null
            bgPaint.color = theme.bgStart.toInt()
            canvas.drawRect(0f, 0f, w, h, bgPaint)
        }

        // Subtle procedural textures for Luxury & Gaming surface styles
        when (theme.surfaceStyle) {
            ThemeSurfaceStyle.CARBON -> {
                texturePaint.color = 0x16FFFFFF
                texturePaint.strokeWidth = dp(1f)
                val step = dp(8f)
                var x = -h
                while (x < w + h) {
                    canvas.drawLine(x, 0f, x + h, h, texturePaint)
                    x += step
                }
            }
            ThemeSurfaceStyle.BRUSHED_METAL -> {
                texturePaint.color = if (theme.isDark) 0x10FFFFFF else 0x10000000
                texturePaint.strokeWidth = dp(0.8f)
                val step = dp(4f)
                var y = 0f
                while (y < h) {
                    canvas.drawLine(0f, y, w, y, texturePaint)
                    y += step
                }
            }
            ThemeSurfaceStyle.WOOD -> {
                texturePaint.color = if (theme.isDark) 0x14000000 else 0x146E4E30
                texturePaint.strokeWidth = dp(2.2f)
                val step = dp(11f)
                var y = dp(3f)
                while (y < h) {
                    canvas.drawLine(0f, y, w, y + dp(2f), texturePaint)
                    y += step
                }
            }
            ThemeSurfaceStyle.MARBLE -> {
                texturePaint.color = if (theme.isDark) 0x14FFFFFF else 0x188896A6
                texturePaint.strokeWidth = dp(1.4f)
                canvas.drawLine(w * 0.12f, 0f, w * 0.45f, h, texturePaint)
                canvas.drawLine(w * 0.62f, 0f, w * 0.88f, h, texturePaint)
            }
            else -> Unit
        }
    }

    private fun drawKeys(canvas: Canvas) {
        val design = settings.keyDesign
        val widthScale = (width / dp(360f)).coerceIn(0.72f, 1.15f)
        val actualRowPx = if (height > 0 && rows.isNotEmpty()) {
            height / rows.size.coerceAtLeast(4).toFloat()
        } else {
            dp(settings.effectiveRowHeightDp.toFloat())
        }
        val heightScale = (actualRowPx / dp(48f)).coerceIn(0.62f, 1.35f)
        val textScale = minOf(widthScale, heightScale)

        val baseRadius = dp(design.cornerRadiusDp * textScale.coerceAtMost(1.05f))
        val shadowOffset = dp(2f * heightScale.coerceAtMost(1.1f))
        val borderWidth = dp(
            if (theme.surfaceStyle == ThemeSurfaceStyle.RGB_GLOW ||
                theme.surfaceStyle == ThemeSurfaceStyle.RGB_ANIMATED
            ) 1.35f else 1f
        )

        keyBorderPaint.strokeWidth = borderWidth

        for (kb in keyBounds) {
            val rect = kb.rect
            val spec = kb.spec
            val isPressed = activeKey === kb
            val radius = minOf(baseRadius, rect.height() / 2f)

            val hasCustomPhoto = customBgBitmap != null
            val rawFill = when {
                isPressed -> theme.keyPressedBg.toInt()
                spec.isPrimaryAction -> theme.accent.toInt()
                spec.action is KeyAction.Shift && (layer == KeyboardLayer.SHIFT || layer == KeyboardLayer.CAPS_LOCK) ->
                    theme.accent.toInt()
                spec.isFunctional -> theme.functionalKeyBg.toInt()
                else -> theme.keyBg.toInt()
            }
            val fillColor = if (hasCustomPhoto && !isPressed && !spec.isPrimaryAction) {
                Color.argb(175, Color.red(rawFill), Color.green(rawFill), Color.blue(rawFill))
            } else {
                rawFill
            }

            // Key 3D elevation shadow
            if (design.showKeyShadow && !isPressed) {
                keyShadowPaint.color = if (theme.isDark) 0x55000000 else 0x26000000
                canvas.drawRoundRect(
                    rect.left,
                    rect.top + shadowOffset,
                    rect.right,
                    rect.bottom + shadowOffset,
                    radius,
                    radius,
                    keyShadowPaint
                )
            }

            // Key body fill
            keyFillPaint.color = fillColor
            canvas.drawRoundRect(rect, radius, radius, keyFillPaint)

            // Key border / RGB glow outline (subtle accent outline for active Bangla matra row)
            val isMatraKey = spec.action is KeyAction.BanglaMatra
            val forceRgbOutline = theme.surfaceStyle == ThemeSurfaceStyle.RGB_GLOW ||
                theme.surfaceStyle == ThemeSurfaceStyle.RGB_ANIMATED
            if (design.showKeyBorders || forceRgbOutline || isMatraKey) {
                keyBorderPaint.color = when {
                    theme.surfaceStyle == ThemeSurfaceStyle.RGB_ANIMATED -> {
                        val hue = (rgbPhase + (rect.centerX() / width.coerceAtLeast(1)) * 180f) % 360f
                        Color.HSVToColor(235, floatArrayOf(hue, 0.85f, 1.0f))
                    }
                    isMatraKey -> {
                        val accent = theme.accent.toInt()
                        Color.argb(140, Color.red(accent), Color.green(accent), Color.blue(accent))
                    }
                    else -> theme.keyBorder.toInt()
                }
                canvas.drawRoundRect(rect, radius, radius, keyBorderPaint)
            }

            // Label or Vector Icon (Gboard-style Outlined Backspace icon)
            val textColor = when {
                spec.isPrimaryAction -> if (Color.luminance(theme.accent.toInt()) > 0.55f) 0xFF0A0F0E.toInt() else 0xFFFFFFFF.toInt()
                spec.action is KeyAction.Shift && (layer == KeyboardLayer.SHIFT || layer == KeyboardLayer.CAPS_LOCK) ->
                    if (Color.luminance(theme.accent.toInt()) > 0.55f) 0xFF0A0F0E.toInt() else 0xFFFFFFFF.toInt()
                else -> theme.keyText.toInt()
            }

            if (spec.action is KeyAction.Backspace && backspaceDrawable != null) {
                val iconSize = minOf(
                    dp(22f * textScale),
                    rect.height() * 0.56f,
                    rect.width() * 0.56f
                ).toInt().coerceAtLeast(dp(12f).toInt())
                val left = (rect.centerX() - iconSize / 2f).toInt()
                val top = (rect.centerY() - iconSize / 2f).toInt()
                DrawableCompat.setTint(backspaceDrawable, textColor)
                backspaceDrawable.setBounds(left, top, left + iconSize, top + iconSize)
                backspaceDrawable.draw(canvas)
            } else if (spec.action is KeyAction.Enter) {
                val customLabel = enterSpec.customLabel
                val enterIcon = when (enterSpec.action) {
                    SmartEnterAction.GO -> enterGoDrawable
                    SmartEnterAction.SEND -> enterSendDrawable
                    SmartEnterAction.SEARCH -> enterSearchDrawable
                    SmartEnterAction.NEXT -> enterNextDrawable
                    SmartEnterAction.DONE -> enterDoneDrawable
                    SmartEnterAction.PREVIOUS -> null
                    SmartEnterAction.NEWLINE -> enterReturnDrawable
                }
                if (!customLabel.isNullOrEmpty() && rect.width() >= dp(44f)) {
                    labelPaint.color = textColor
                    labelPaint.typeface = Typeface.DEFAULT_BOLD
                    var desiredTextSize = sp(12.5f * textScale)
                    labelPaint.textSize = desiredTextSize
                    val maxLabelW = (rect.width() - dp(6f)).coerceAtLeast(dp(12f))
                    val measuredW = labelPaint.measureText(customLabel)
                    if (measuredW > maxLabelW && measuredW > 0f) {
                        desiredTextSize *= (maxLabelW / measuredW).coerceIn(0.6f, 1f)
                        labelPaint.textSize = desiredTextSize
                    }
                    val baselineY = rect.centerY() - (labelPaint.descent() + labelPaint.ascent()) / 2f
                    canvas.drawText(customLabel, rect.centerX(), baselineY, labelPaint)
                } else if (enterIcon != null) {
                    val iconSize = minOf(
                        dp(22f * textScale),
                        rect.height() * 0.56f,
                        rect.width() * 0.56f
                    ).toInt().coerceAtLeast(dp(12f).toInt())
                    val left = (rect.centerX() - iconSize / 2f).toInt()
                    val top = (rect.centerY() - iconSize / 2f).toInt()
                    DrawableCompat.setTint(enterIcon, textColor)
                    enterIcon.setBounds(left, top, left + iconSize, top + iconSize)
                    enterIcon.draw(canvas)
                } else {
                    val fallbackText = enterSpec.action.fallbackLabel
                    labelPaint.color = textColor
                    labelPaint.typeface = Typeface.DEFAULT_BOLD
                    labelPaint.textSize = sp(13f * textScale)
                    val baselineY = rect.centerY() - (labelPaint.descent() + labelPaint.ascent()) / 2f
                    canvas.drawText(fallbackText, rect.centerX(), baselineY, labelPaint)
                }
            } else {
                labelPaint.color = textColor
                var desiredTextSize = when {
                    spec.action is KeyAction.Space -> sp(12.5f * textScale)
                    spec.isFunctional && spec.label.length > 2 -> sp(12f * textScale)
                    spec.label.length >= 2 -> sp(15f * textScale)
                    else -> sp(18.5f * textScale)
                }
                labelPaint.typeface = if (spec.isFunctional || spec.isPrimaryAction) {
                    Typeface.DEFAULT_BOLD
                } else {
                    Typeface.SANS_SERIF
                }
                labelPaint.textSize = desiredTextSize

                // Fit label cleanly inside narrow resized keys without horizontal clipping
                val maxLabelW = (rect.width() - dp(4f)).coerceAtLeast(dp(8f))
                val measuredW = labelPaint.measureText(spec.label)
                if (measuredW > maxLabelW && measuredW > 0f) {
                    desiredTextSize *= (maxLabelW / measuredW).coerceIn(0.55f, 1f)
                    labelPaint.textSize = desiredTextSize
                }

                val showSub = !spec.subLabel.isNullOrEmpty() &&
                    rect.width() > dp(20f) &&
                    rect.height() > dp(28f)
                val centerYOffset = if (showSub) dp(1.8f * heightScale) else 0f
                val baselineY = rect.centerY() + centerYOffset - (labelPaint.descent() + labelPaint.ascent()) / 2f
                canvas.drawText(spec.label, rect.centerX(), baselineY, labelPaint)
            }

            // Subtle top-right secondary symbol hint (e.g. q%, w\, e|, a@, m?)
            val sub = spec.subLabel
            if (!sub.isNullOrEmpty() && rect.width() > dp(20f) && rect.height() > dp(28f)) {
                subLabelPaint.color = theme.keySubText.toInt()
                subLabelPaint.textSize = sp(9.5f * textScale).coerceAtLeast(sp(6.5f))
                canvas.drawText(
                    sub,
                    rect.right - dp(3f * widthScale),
                    rect.top + dp(10f * heightScale),
                    subLabelPaint
                )
            }
        }
    }

    private fun drawActivePopup(canvas: Canvas) {
        // 1. Long-press alternate character strip
        if (longPressTriggered && longPressOptions.isNotEmpty() && longPressAnchorRect != null) {
            val anchor = longPressAnchorRect!!
            val itemW = dp(38f)
            val popupW = itemW * longPressOptions.size + dp(8f)
            val popupH = dp(44f)
            val left = (anchor.centerX() - popupW / 2f).coerceIn(dp(4f), (width - popupW - dp(4f)).coerceAtLeast(dp(4f)))
            val top = (anchor.top - popupH - dp(8f)).coerceAtLeast(dp(2f))
            val stripRect = RectF(left, top, left + popupW, top + popupH)

            popupBgPaint.color = if (theme.isDark) 0xF51E2826.toInt() else 0xF8FFFFFF.toInt()
            canvas.drawRoundRect(stripRect, dp(10f), dp(10f), popupBgPaint)
            keyBorderPaint.color = theme.accent.toInt()
            canvas.drawRoundRect(stripRect, dp(10f), dp(10f), keyBorderPaint)

            longPressOptions.forEachIndexed { idx, opt ->
                val cellLeft = left + dp(4f) + idx * itemW
                val cellRect = RectF(cellLeft, top + dp(4f), cellLeft + itemW, top + popupH - dp(4f))
                if (idx == longPressSelectedIdx) {
                    popupBgPaint.color = theme.accent.toInt()
                    canvas.drawRoundRect(cellRect, dp(7f), dp(7f), popupBgPaint)
                    popupTextPaint.color = if (Color.luminance(theme.accent.toInt()) > 0.55f) {
                        0xFF0A0F0E.toInt()
                    } else {
                        0xFFFFFFFF.toInt()
                    }
                } else {
                    popupTextPaint.color = theme.keyText.toInt()
                }
                popupTextPaint.textSize = sp(17f)
                val baseY = cellRect.centerY() - (popupTextPaint.descent() + popupTextPaint.ascent()) / 2f
                canvas.drawText(opt, cellRect.centerX(), baseY, popupTextPaint)
            }
            return
        }

        // 2. Standard Key Popup Preview on tap
        val kb = activeKey ?: return
        if (!settings.keyPopupEnabled || kb.spec.isFunctional || kb.spec.action is KeyAction.Space) return

        val rect = kb.rect
        val popW = maxOf(rect.width() * 1.25f, dp(42f))
        val popH = dp(48f)
        val left = (rect.centerX() - popW / 2f).coerceIn(dp(2f), width - popW - dp(2f))
        val top = (rect.top - popH - dp(6f)).coerceAtLeast(dp(2f))
        val popRect = RectF(left, top, left + popW, top + popH)

        popupBgPaint.color = theme.accent.toInt()
        canvas.drawRoundRect(popRect, dp(12f), dp(12f), popupBgPaint)

        popupTextPaint.color = if (Color.luminance(theme.accent.toInt()) > 0.55f) 0xFF0A0F0E.toInt() else 0xFFFFFFFF.toInt()
        popupTextPaint.textSize = sp(24f)
        val baseY = popRect.centerY() - (popupTextPaint.descent() + popupTextPaint.ascent()) / 2f
        canvas.drawText(kb.spec.label, popRect.centerX(), baseY, popupTextPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                lastGestureX = x
                gestureConsumed = false
                longPressTriggered = false
                longPressOptions = emptyList()
                longPressAnchorRect = null

                val hit = findKeyAt(x, y)
                activeKey = hit
                if (hit != null) {
                    listener.onKeyPressedFeedback(hit.spec.action)
                    handler.removeCallbacks(longPressRunnable)
                    handler.removeCallbacks(backspaceRepeatRunnable)
                    handler.postDelayed(longPressRunnable, settings.longPressDelayMs.toLong())
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val key = activeKey ?: return true

                if (longPressTriggered && longPressOptions.isNotEmpty() && longPressAnchorRect != null) {
                    val anchor = longPressAnchorRect!!
                    val itemW = dp(38f)
                    val popupW = itemW * longPressOptions.size + dp(8f)
                    val left = (anchor.centerX() - popupW / 2f).coerceIn(dp(4f), (width - popupW - dp(4f)).coerceAtLeast(dp(4f)))
                    val idx = (((x - (left + dp(4f))) / itemW).toInt()).coerceIn(0, longPressOptions.lastIndex)
                    if (idx != longPressSelectedIdx) {
                        longPressSelectedIdx = idx
                        invalidate()
                    }
                    return true
                }

                // Spacebar slide cursor control OR swipe language switch
                if (key.spec.action is KeyAction.Space) {
                    val dxFromLast = x - lastGestureX
                    val stepThreshold = dp(18f)
                    if (settings.spacebarCursorControl && abs(dxFromLast) >= stepThreshold) {
                        val steps = (dxFromLast / stepThreshold).toInt()
                        if (steps != 0) {
                            gestureConsumed = true
                            handler.removeCallbacks(longPressRunnable)
                            lastGestureX = x
                            listener.onSpacebarCursorDelta(steps)
                        }
                    } else if (!settings.spacebarCursorControl && !gestureConsumed && abs(x - downX) > dp(46f)) {
                        gestureConsumed = true
                        handler.removeCallbacks(longPressRunnable)
                        listener.onSpacebarLanguageSwipe(forward = x > downX)
                    }
                    return true
                }

                // Swipe-left on Backspace deletes whole word
                if (key.spec.action is KeyAction.Backspace && settings.swipeDeleteEnabled) {
                    if (downX - x >= dp(40f) && !gestureConsumed) {
                        gestureConsumed = true
                        handler.removeCallbacks(longPressRunnable)
                        handler.removeCallbacks(backspaceRepeatRunnable)
                        listener.onBackspaceWordSwipe()
                    }
                    return true
                }

                // Finger slid onto neighboring key before long-press triggered
                if (abs(x - downX) > dp(14f) || abs(y - downY) > dp(14f)) {
                    val movedHit = findKeyAt(x, y)
                    if (movedHit != null && movedHit !== key) {
                        handler.removeCallbacks(longPressRunnable)
                        handler.removeCallbacks(backspaceRepeatRunnable)
                        activeKey = movedHit
                        invalidate()
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPressRunnable)
                handler.removeCallbacks(backspaceRepeatRunnable)

                val key = activeKey
                if (longPressTriggered && longPressOptions.isNotEmpty()) {
                    val chosen = longPressOptions.getOrElse(longPressSelectedIdx) { longPressOptions.first() }
                    listener.onKeyAction(KeyAction.Text(chosen), isLongPress = true)
                } else if (key != null && !gestureConsumed && !longPressTriggered) {
                    listener.onKeyAction(key.spec.action, isLongPress = false)
                }

                resetTouchState()
                invalidate()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                handler.removeCallbacks(backspaceRepeatRunnable)
                resetTouchState()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun resetTouchState() {
        activeKey = null
        gestureConsumed = false
        longPressTriggered = false
        longPressOptions = emptyList()
        longPressAnchorRect = null
    }

    private fun findKeyAt(x: Float, y: Float): KeyBounds? {
        keyBounds.firstOrNull { it.rect.contains(x, y) }?.let { return it }
        // Nearest key fallback for forgiving edge taps
        return keyBounds.minByOrNull { kb ->
            val dx = x - kb.rect.centerX()
            val dy = y - kb.rect.centerY()
            dx * dx + dy * dy
        }
    }

    private fun loadCustomBackgroundIfNeeded() {
        val path = settings.keyDesign.customBackgroundPath
        val blur = settings.keyDesign.backgroundBlurRadius
        if (path == customBgPathLoaded && blur == customBgBlurLoaded) return

        customBgPathLoaded = path
        customBgBlurLoaded = blur
        customBgBitmap?.recycle()
        customBgBitmap = null

        if (path.isNullOrEmpty()) return
        val file = File(path)
        if (!file.exists()) return
        try {
            val decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return
            customBgBitmap = if (blur >= 2f) {
                // Fast downscale-upscale blur (works across all API 24-36 with zero RenderScript deprecation)
                val factor = (1f + blur * 0.45f).coerceIn(2f, 14f)
                val smallW = (decoded.width / factor).toInt().coerceAtLeast(16)
                val smallH = (decoded.height / factor).toInt().coerceAtLeast(16)
                val tiny = Bitmap.createScaledBitmap(decoded, smallW, smallH, true)
                val blurred = Bitmap.createScaledBitmap(tiny, decoded.width, decoded.height, true)
                tiny.recycle()
                decoded.recycle()
                blurred
            } else {
                decoded
            }
        } catch (_: Exception) {
            customBgBitmap = null
        }
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
