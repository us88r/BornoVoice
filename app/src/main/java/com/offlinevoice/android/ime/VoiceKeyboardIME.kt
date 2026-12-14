package com.offlinevoice.android.ime

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.MainActivity
import com.example.R
import com.offlinevoice.android.BornoVoiceApplication
import com.offlinevoice.android.ui.views.CompactWaveformView
import com.offlinevoice.android.util.ClipboardHelper
import com.offlinevoice.android.voice.AndroidSpeechRecognizerController
import com.offlinevoice.core.VoiceMode
import com.offlinevoice.core.VoiceSessionState
import com.offlinevoice.core.keyboard.EmojiCategory
import com.offlinevoice.core.keyboard.KeyAction
import com.offlinevoice.core.keyboard.KeyboardLayer
import com.offlinevoice.core.keyboard.KeyboardSettings
import com.offlinevoice.core.keyboard.KeyboardThemeCatalog
import com.offlinevoice.core.keyboard.KeyboardThemeSpec
import com.offlinevoice.core.keyboard.OneHandedMode
import com.offlinevoice.core.keyboard.PhoneticEngine
import com.offlinevoice.core.keyboard.SuggestionCaseMode
import com.offlinevoice.core.keyboard.TextPredictionEngine
import com.offlinevoice.core.keyboard.ThemeCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Full-featured, production-grade offline Android Keyboard (`InputMethodService`) featuring:
 * - Multi-language typing (English, Bangla Probhat, Avro Phonetic Bangla, Hindi InScript/Phonetic,
 *   Arabic, Urdu, Spanish, French, German, Russian, Japanese)
 * - Built-in voice typing (`বাংলা Voice` + `EN Voice`) with live waveform
 * - Built-in 50-item Clipboard Manager (Pin/Delete/Clear Unpinned)
 * - Categorized Unicode Emoji, Skin Tones, Currency/Math & Kaomoji panel
 * - 105 Custom Themes & Key Design customization synced live with the Main App
 */
class VoiceKeyboardIME : InputMethodService(), KeyboardCanvasView.KeyboardInteractionListener {

    private enum class ActivePanel {
        KEYBOARD,
        TOOLS,
        CLIPBOARD,
        EMOJI,
        THEMES
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var sessionController: AndroidSpeechRecognizerController
    private lateinit var feedbackHelper: KeyboardFeedbackHelper

    private var currentSettings: KeyboardSettings = KeyboardSettings()
    private var currentTheme: KeyboardThemeSpec = KeyboardThemeCatalog.findById(currentSettings.selectedThemeId)
    private var currentLayer: KeyboardLayer = KeyboardLayer.NORMAL
    private var activePanel: ActivePanel = ActivePanel.KEYBOARD

    // Phonetic composing & smart typing state
    private val composingBuffer = StringBuilder()
    private val shadowCurrentWord = StringBuilder()
    private var shadowPreviousWord: String = ""
    private var lastShiftTapTime = 0L
    private var lastSpaceTapTime = 0L

    // Interactive suggestion strip Edit / Delete state
    private var actionSuggestionWord: String? = null
    private var editingSuggestionOriginal: String? = null
    private val editingSuggestionBuffer = StringBuilder()
    private var activeVoiceHasComposing = false

    // Sub-panel local UI state
    private var selectedEmojiCategory = EmojiCategory.SMILEYS
    private var emojiSearchQuery = ""
    private var selectedThemeCategory = ThemeCategory.SOLID_MINIMAL
    private var isResizeModeActive = false
    private val floatingHitRect = Rect()

    // View references
    private lateinit var rootLayout: LinearLayout
    private lateinit var keyboardFrameWrapper: FrameLayout
    private lateinit var keyboardCardContainer: LinearLayout
    private lateinit var resizeOverlayView: KeyboardResizeOverlayView
    private lateinit var topUtilityBar: LinearLayout
    private lateinit var utilityIconsScroll: HorizontalScrollView
    private lateinit var suggestionStripScroll: HorizontalScrollView
    private lateinit var suggestionStripRow: LinearLayout
    private lateinit var utilityIconsRow: LinearLayout
    private lateinit var inlineVoiceBar: LinearLayout
    private lateinit var voiceStatusText: TextView
    private lateinit var voiceWaveformView: CompactWaveformView
    private lateinit var voiceProgressBar: ProgressBar
    private lateinit var voiceStopBtn: TextView
    private lateinit var voiceCancelBtn: TextView

    private lateinit var bodyContainer: FrameLayout
    private lateinit var keyboardCanvasView: KeyboardCanvasView
    private lateinit var floatingLiftSpacer: View
    private lateinit var navBarSpacer: View
    private lateinit var toolsTopBtn: ImageView
    private lateinit var clipboardTopBtn: ImageView
    private lateinit var emojiTopBtn: TextView
    private lateinit var atSymbolTopBtn: TextView
    private lateinit var capsLockTopBtn: TextView
    private lateinit var banglaVoiceBtn: TextView
    private lateinit var englishVoiceBtn: TextView
    private lateinit var settingsTopBtn: TextView

    override fun onCreate() {
        super.onCreate()
        val container = BornoVoiceApplication.container(this)
        currentSettings = container.keyboardPreferences.settings.value
        currentTheme = KeyboardThemeCatalog.findById(currentSettings.selectedThemeId)
        currentLayer = if (currentSettings.allCapsLock) KeyboardLayer.CAPS_LOCK else KeyboardLayer.NORMAL
        feedbackHelper = container.feedbackHelper
        sessionController = AndroidSpeechRecognizerController(
            context = this,
            scope = serviceScope
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateInputView(): View {
        rootLayout = object : LinearLayout(this) {
            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                if (isResizeModeActive && ::resizeOverlayView.isInitialized && resizeOverlayView.visibility == View.VISIBLE) {
                    val copy = MotionEvent.obtain(ev)
                    val offsetX = -(keyboardFrameWrapper.left + keyboardFrameWrapper.translationX + resizeOverlayView.left)
                    val offsetY = -(keyboardFrameWrapper.top + keyboardFrameWrapper.translationY + resizeOverlayView.top)
                    copy.offsetLocation(offsetX, offsetY)
                    val handled = resizeOverlayView.dispatchTouchEvent(copy)
                    copy.recycle()
                    return handled
                }
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            clipChildren = false
            clipToPadding = false
            isMotionEventSplittingEnabled = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
            setBackgroundColor(currentTheme.bgStart.toInt())
        }

        keyboardFrameWrapper = object : FrameLayout(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                measureChild(keyboardCardContainer, widthMeasureSpec, heightMeasureSpec)
                val kbW = keyboardCardContainer.measuredWidth
                val kbH = keyboardCardContainer.measuredHeight
                if (::resizeOverlayView.isInitialized && resizeOverlayView.visibility != View.GONE) {
                    val outset = resizeOverlayView.frameOutsetPx
                    resizeOverlayView.measure(
                        MeasureSpec.makeMeasureSpec(kbW + outset * 2, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(kbH + outset * 2, MeasureSpec.EXACTLY)
                    )
                }
                setMeasuredDimension(kbW, kbH)
            }

            override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
                val kbW = right - left
                val kbH = bottom - top
                keyboardCardContainer.layout(0, 0, kbW, kbH)
                if (::resizeOverlayView.isInitialized && resizeOverlayView.visibility != View.GONE) {
                    val outset = resizeOverlayView.frameOutsetPx
                    resizeOverlayView.layout(-outset, -outset, kbW + outset, kbH + outset)
                }
            }
        }.apply {
            clipChildren = false
            clipToPadding = false
            isMotionEventSplittingEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        keyboardCardContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipToOutline = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // ---------------------------------------------------------------------
        // 1. Top Utility Bar (Utility Tools + Dual Offline Voice Mics)
        // ---------------------------------------------------------------------
        topUtilityBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(currentTheme.toolbarBg.toInt())
            setPadding(dp(6), dp(5), dp(6), dp(4))
        }

        // Utility buttons row (always visible unless phonetic suggestions or voice bar are active)
        utilityIconsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(38)
            )
        }
        utilityIconsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(38)
            )
        }

        toolsTopBtn = createToolbarDrawableBtn(
            resId = R.drawable.ic_keyboard_tools_grid,
            description = "Keyboard tools menu"
        ) { togglePanel(ActivePanel.TOOLS) }

        clipboardTopBtn = createToolbarDrawableBtn(
            resId = R.drawable.ic_keyboard_clipboard,
            description = "Clipboard manager"
        ) { togglePanel(ActivePanel.CLIPBOARD) }

        emojiTopBtn = createToolbarIconBtn("😊") { togglePanel(ActivePanel.EMOJI) }

        atSymbolTopBtn = TextView(this).apply {
            text = "@"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(6), dp(4), dp(6), dp(4))
            contentDescription = "Insert @ symbol"
            layoutParams = LinearLayout.LayoutParams(
                dp(32),
                dp(32)
            ).apply { marginEnd = dp(3) }
            setOnClickListener {
                feedbackHelper.triggerKeyFeedback(currentSettings)
                handleTextInput("@")
            }
        }

        capsLockTopBtn = TextView(this).apply {
            text = "CAPS"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(7), dp(5), dp(7), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(32)
            ).apply { marginEnd = dp(3) }
            setOnClickListener { toggleAllCapsLock() }
        }

        banglaVoiceBtn = createVoiceToolbarPill("🎤 বাংলা", 0xFF0B6E4F.toInt()) {
            onVoiceButtonTapped(VoiceMode.BANGLA_TRANSCRIBE)
        }
        englishVoiceBtn = createVoiceToolbarPill("🎤 EN", 0xFF2B4C7E.toInt()) {
            onVoiceButtonTapped(VoiceMode.ENGLISH_TRANSLATE)
        }

        settingsTopBtn = createToolbarIconBtn("⚙️") {
            openAppDestination(MainActivity.DEST_SETTINGS)
        }

        utilityIconsRow.addView(toolsTopBtn)
        utilityIconsRow.addView(clipboardTopBtn)
        utilityIconsRow.addView(emojiTopBtn)
        utilityIconsRow.addView(atSymbolTopBtn)
        utilityIconsRow.addView(capsLockTopBtn)
        utilityIconsRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        utilityIconsRow.addView(banglaVoiceBtn)
        utilityIconsRow.addView(englishVoiceBtn)
        utilityIconsRow.addView(settingsTopBtn)
        utilityIconsScroll.addView(utilityIconsRow)

        // Real-time Prediction & Suggestion Strip (positioned directly above the top number row)
        suggestionStripScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            visibility = View.GONE
            setPadding(dp(4), dp(2), dp(4), dp(3))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(36)
            )
        }
        suggestionStripRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        suggestionStripScroll.addView(suggestionStripRow)

        // Inline Live Voice Recording Bar (shown right inside top toolbar whenever mic is active/processing)
        inlineVoiceBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(8), dp(4), dp(6), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42)
            )
        }

        voiceStatusText = TextView(this).apply {
            text = "Listening…"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) }
        }

        voiceWaveformView = CompactWaveformView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(24), 1f)
        }

        voiceProgressBar = ProgressBar(this, null, android.R.attr.progressBarStyleSmall).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(8) }
        }

        voiceStopBtn = TextView(this).apply {
            text = "■ Stop"
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = rounded(0xFFDC2626.toInt(), 9f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(6)
                marginEnd = dp(4)
            }
            setOnClickListener { stopAndCommitVoice() }
        }

        voiceCancelBtn = TextView(this).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(9), dp(6), dp(9), dp(6))
            background = rounded(0xFFC83E37.toInt(), 9f)
            setOnClickListener { sessionController.cancel() }
        }

        inlineVoiceBar.addView(voiceStatusText)
        inlineVoiceBar.addView(voiceProgressBar)
        inlineVoiceBar.addView(voiceWaveformView)
        inlineVoiceBar.addView(voiceStopBtn)
        inlineVoiceBar.addView(voiceCancelBtn)

        topUtilityBar.addView(utilityIconsScroll)
        topUtilityBar.addView(inlineVoiceBar)
        keyboardCardContainer.addView(topUtilityBar)
        keyboardCardContainer.addView(suggestionStripScroll)

        // ---------------------------------------------------------------------
        // 2. Body Container (Keyboard Canvas or Clipboard / Emoji / Themes Panel)
        // ---------------------------------------------------------------------
        bodyContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        keyboardCanvasView = KeyboardCanvasView(this, this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        bodyContainer.addView(keyboardCanvasView)
        keyboardCardContainer.addView(bodyContainer)

        // Gboard-style interactive drag-to-resize & drag-to-move overlay
        // covering the entire keyboard (top toolbar, suggestion strip, and all key rows)
        resizeOverlayView = KeyboardResizeOverlayView(this, createResizeOverlayListener()).apply {
            visibility = View.GONE
            contentDescription = "Resize and move keyboard overlay"
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        keyboardFrameWrapper.addView(keyboardCardContainer)
        keyboardFrameWrapper.addView(resizeOverlayView)
        rootLayout.addView(keyboardFrameWrapper)

        // Vertical lift spacer used whenever the user elevates the keyboard above the bottom edge
        floatingLiftSpacer = View(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0
            )
        }
        rootLayout.addView(floatingLiftSpacer)

        // Dedicated bottom spacer sized strictly to system navigation bar inset
        // so keyboard keys never overlap or get clipped behind gesture/3-button nav bars
        navBarSpacer = View(this).apply {
            setBackgroundColor(currentTheme.bgEnd.toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0
            )
        }
        rootLayout.addView(navBarSpacer)

        window?.window?.let { imeWindow ->
            WindowCompat.setDecorFitsSystemWindows(imeWindow, false)
            imeWindow.setBackgroundDrawableResource(android.R.color.transparent)
            imeWindow.setLayout(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            imeWindow.setGravity(Gravity.BOTTOM)
        }
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { view, insets ->
            val navAndCutout = insets.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val topOverhang = if (isResizeModeActive) dp(14) else 0
            view.setPadding(navAndCutout.left, topOverhang, navAndCutout.right, 0)
            val spacerParams = navBarSpacer.layoutParams
            if (spacerParams.height != navAndCutout.bottom) {
                spacerParams.height = navAndCutout.bottom
                navBarSpacer.layoutParams = spacerParams
                navBarSpacer.requestLayout()
            }
            insets
        }
        rootLayout.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                ViewCompat.requestApplyInsets(v)
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        })

        applyThemeStyling()
        observeSharedState()
        return rootLayout
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::rootLayout.isInitialized) {
            applyThemeStyling()
            keyboardCanvasView.applyState(currentSettings, currentLayer)
            ViewCompat.requestApplyInsets(rootLayout)
        }
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onWindowShown() {
        super.onWindowShown()
        if (::rootLayout.isInitialized) {
            ViewCompat.requestApplyInsets(rootLayout)
            rootLayout.requestLayout()
        }
    }

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        if (!::keyboardFrameWrapper.isInitialized || !::rootLayout.isInitialized) return

        val kbWidth = keyboardFrameWrapper.width
        val kbHeight = keyboardFrameWrapper.height
        if (kbWidth <= 0 || kbHeight <= 0) return

        val decorView = window?.window?.decorView
        val left: Int
        val top: Int
        val maxW: Int
        val maxH: Int
        if (decorView != null && decorView.height > 0) {
            val kbLoc = IntArray(2)
            val decorLoc = IntArray(2)
            keyboardFrameWrapper.getLocationInWindow(kbLoc)
            decorView.getLocationInWindow(decorLoc)
            left = kbLoc[0] - decorLoc[0]
            top = kbLoc[1] - decorLoc[1]
            maxW = decorView.width.coerceAtLeast(1)
            maxH = decorView.height.coerceAtLeast(1)
        } else {
            keyboardFrameWrapper.getHitRect(floatingHitRect)
            left = floatingHitRect.left
            top = floatingHitRect.top
            maxW = rootLayout.width.coerceAtLeast(1)
            maxH = rootLayout.height.coerceAtLeast(1)
        }

        // Report the actual top edge of the keyboard view to WindowManager so host apps
        // (Chrome, messaging apps, etc.) properly apply adjustResize / imePadding and push
        // text input fields cleanly above the keyboard—even when floatingBottomLiftDp > 0.
        val keyboardTopInset = top.coerceIn(0, maxH)
        outInsets.contentTopInsets = keyboardTopInset
        outInsets.visibleTopInsets = keyboardTopInset

        if (currentSettings.hasCustomPlacement || isResizeModeActive) {
            floatingHitRect.set(left, top, left + kbWidth, top + kbHeight)
            if (isResizeModeActive) {
                val slop = resizeOverlayView.frameOutsetPx + dp(12)
                floatingHitRect.inset(-slop, -slop)
                floatingHitRect.intersect(0, 0, maxW, maxH)
            }
            if (floatingHitRect.width() > 0 && floatingHitRect.height() > 0) {
                outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
                outInsets.touchableRegion.set(floatingHitRect)
            }
        } else {
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_CONTENT
            outInsets.touchableRegion.setEmpty()
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (::suggestionStripScroll.isInitialized) {
            refreshSuggestionsUI()
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val container = BornoVoiceApplication.container(this)
        container.clipboardHistory.syncSystemClipboard()

        composingBuffer.clear()
        shadowCurrentWord.clear()
        shadowPreviousWord = ""
        actionSuggestionWord = null
        editingSuggestionOriginal = null
        editingSuggestionBuffer.clear()
        activeVoiceHasComposing = false
        isResizeModeActive = false
        activePanel = ActivePanel.KEYBOARD
        currentSettings = container.keyboardPreferences.settings.value
        currentTheme = KeyboardThemeCatalog.findById(currentSettings.selectedThemeId)
        renderActiveBodyPanel()

        currentLayer = when {
            currentSettings.allCapsLock -> KeyboardLayer.CAPS_LOCK
            currentSettings.autoCapitalization && shouldAutoCapitalize() -> KeyboardLayer.SHIFT
            else -> KeyboardLayer.NORMAL
        }
        applyThemeStyling()
        keyboardCanvasView.applyState(currentSettings, currentLayer)
        refreshSuggestionsUI()
        if (::rootLayout.isInitialized) {
            ViewCompat.requestApplyInsets(rootLayout)
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        commitComposingIfNeeded()
        if (sessionController.state.value is VoiceSessionState.Listening) {
            sessionController.cancel()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        sessionController.release()
        serviceScope.cancel()
    }

    // -------------------------------------------------------------------------
    // Reactive State Observers
    // -------------------------------------------------------------------------

    private fun observeSharedState() {
        val container = BornoVoiceApplication.container(this)

        serviceScope.launch {
            container.keyboardPreferences.settings.collectLatest { settings ->
                val capsChanged = settings.allCapsLock != currentSettings.allCapsLock
                currentSettings = settings
                currentTheme = KeyboardThemeCatalog.findById(settings.selectedThemeId)
                if (settings.allCapsLock &&
                    (currentLayer == KeyboardLayer.NORMAL || currentLayer == KeyboardLayer.SHIFT)
                ) {
                    currentLayer = KeyboardLayer.CAPS_LOCK
                } else if (capsChanged && !settings.allCapsLock && currentLayer == KeyboardLayer.CAPS_LOCK) {
                    currentLayer = KeyboardLayer.NORMAL
                }
                if (::rootLayout.isInitialized) {
                    applyThemeStyling()
                    keyboardCanvasView.applyState(settings, currentLayer)
                    if (activePanel != ActivePanel.KEYBOARD) {
                        renderActiveBodyPanel()
                    }
                    refreshSuggestionsUI()
                }
            }
        }

        serviceScope.launch {
            container.clipboardHistory.items.collectLatest {
                if (activePanel == ActivePanel.CLIPBOARD && ::bodyContainer.isInitialized) {
                    renderActiveBodyPanel()
                }
            }
        }

        serviceScope.launch {
            sessionController.state.collectLatest { state ->
                if (::inlineVoiceBar.isInitialized) {
                    updateVoiceBarUi(state)
                }
            }
        }
    }

    private fun toggleAllCapsLock() {
        val nextCaps = !currentSettings.allCapsLock
        feedbackHelper.triggerKeyFeedback(currentSettings)
        BornoVoiceApplication.container(this).keyboardPreferences.setAllCapsLock(nextCaps)
        currentSettings = currentSettings.copy(allCapsLock = nextCaps)
        currentLayer = if (nextCaps) KeyboardLayer.CAPS_LOCK else KeyboardLayer.NORMAL
        applyThemeStyling()
        keyboardCanvasView.applyState(currentSettings, currentLayer)
        refreshSuggestionsUI()
    }

    private fun applyThemeStyling() {
        val isCustomPlaced = currentSettings.hasCustomPlacement
        val useTransparentBackdrop = isCustomPlaced || isResizeModeActive
        rootLayout.setBackgroundColor(if (useTransparentBackdrop) Color.TRANSPARENT else currentTheme.bgStart.toInt())
        val desiredTopPad = if (isResizeModeActive) dp(14) else 0
        if (rootLayout.paddingTop != desiredTopPad) {
            rootLayout.setPadding(rootLayout.paddingLeft, desiredTopPad, rootLayout.paddingRight, rootLayout.paddingBottom)
        }
        topUtilityBar.setBackgroundColor(currentTheme.toolbarBg.toInt())
        suggestionStripScroll.setBackgroundColor(currentTheme.toolbarBg.toInt())
        navBarSpacer.setBackgroundColor(if (useTransparentBackdrop) Color.TRANSPARENT else currentTheme.bgEnd.toInt())

        applyKeyboardPlacementAndScaling()

        resizeOverlayView.setAccentColor(currentTheme.accent.toInt())
        resizeOverlayView.setEdgeClearance(
            isFullWidth = currentSettings.effectiveWidthFraction >= 0.995f,
            isDockedBottom = currentSettings.floatingBottomLiftDp <= 0
        )
        resizeOverlayView.visibility = if (isResizeModeActive) View.VISIBLE else View.GONE

        inlineVoiceBar.background = rounded(
            currentTheme.keyBg.toInt(),
            10f,
            currentTheme.accent.toInt()
        )
        voiceStatusText.setTextColor(currentTheme.keyText.toInt())

        val iconBg = currentTheme.functionalKeyBg.toInt()
        val activeBg = currentTheme.accent.toInt()
        val isToolsActive = activePanel == ActivePanel.TOOLS || activePanel == ActivePanel.THEMES || isResizeModeActive
        val isClipActive = activePanel == ActivePanel.CLIPBOARD

        toolsTopBtn.background = rounded(if (isToolsActive) activeBg else iconBg, 9f)
        toolsTopBtn.setColorFilter(if (isToolsActive) contrastText(activeBg) else currentTheme.keyText.toInt())

        clipboardTopBtn.background = rounded(if (isClipActive) activeBg else iconBg, 9f)
        clipboardTopBtn.setColorFilter(if (isClipActive) contrastText(activeBg) else currentTheme.keyText.toInt())

        val isCapsOn = currentSettings.allCapsLock || currentLayer == KeyboardLayer.CAPS_LOCK
        capsLockTopBtn.text = if (isCapsOn) "CAPS ON" else "CAPS"
        capsLockTopBtn.setTextColor(if (isCapsOn) contrastText(activeBg) else currentTheme.keyText.toInt())
        capsLockTopBtn.background = rounded(
            fill = if (isCapsOn) activeBg else iconBg,
            radiusDp = 9f,
            stroke = if (isCapsOn) null else currentTheme.keyBorder.toInt()
        )
        atSymbolTopBtn.setTextColor(currentTheme.keyText.toInt())
        atSymbolTopBtn.background = rounded(iconBg, 9f)
        emojiTopBtn.background = rounded(if (activePanel == ActivePanel.EMOJI) activeBg else iconBg, 9f)
        settingsTopBtn.background = rounded(iconBg, 9f)

        // Blend system navigation bar appearance cleanly with the active keyboard theme
        window?.window?.let { imeWindow ->
            @Suppress("DEPRECATION")
            imeWindow.navigationBarColor = if (useTransparentBackdrop) Color.TRANSPARENT else currentTheme.bgEnd.toInt()
            WindowCompat.getInsetsController(imeWindow, rootLayout)
                .isAppearanceLightNavigationBars = !currentTheme.isDark
        }
    }

    private fun computeMaxKeyboardHeightDp(): Int {
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val screenHDp = resources.displayMetrics.heightPixels / density
        return (screenHDp * KeyboardSettings.MAX_KEYBOARD_HEIGHT_SCREEN_FRACTION)
            .toInt()
            .coerceAtLeast(KeyboardSettings.MIN_KEYBOARD_HEIGHT_DP + 40)
    }

    private fun computeChromeHeightPx(barHeightPx: Int, suggestionHeightPx: Int): Int {
        val topBarActual = topUtilityBar.height.takeIf { it > 0 } ?: (barHeightPx + dp(9))
        val sugActual = if (suggestionStripScroll.visibility == View.VISIBLE) {
            suggestionStripScroll.height.takeIf { it > 0 } ?: suggestionHeightPx
        } else {
            0
        }
        return topBarActual + sugActual
    }

    private fun applyKeyboardPlacementAndScaling() {
        val displayW = resources.displayMetrics.widthPixels.coerceAtLeast(dp(320))
        val widthFrac = currentSettings.effectiveWidthFraction.coerceIn(KeyboardSettings.MIN_WIDTH_FRACTION, 1.0f)
        val isNarrow = widthFrac < 0.995f
        val isCustomPlaced = currentSettings.hasCustomPlacement

        val wrapperParams = keyboardFrameWrapper.layoutParams as LinearLayout.LayoutParams
        val desiredWidth = if (isNarrow) (displayW * widthFrac).toInt() else LinearLayout.LayoutParams.MATCH_PARENT
        if (wrapperParams.width != desiredWidth) {
            wrapperParams.width = desiredWidth
            wrapperParams.gravity = Gravity.CENTER_HORIZONTAL
            keyboardFrameWrapper.layoutParams = wrapperParams
        }

        if (isCustomPlaced || isResizeModeActive) {
            keyboardCardContainer.background = rounded(
                fill = currentTheme.bgStart.toInt(),
                radiusDp = 14f,
                stroke = if (isResizeModeActive) null else currentTheme.keyBorder.toInt()
            )
            keyboardCardContainer.elevation = if (isCustomPlaced) dp(8).toFloat() else 0f
        } else {
            keyboardCardContainer.background = null
            keyboardCardContainer.elevation = 0f
        }

        val actualWidthPx = if (isNarrow) (displayW * widthFrac) else displayW.toFloat()
        val maxShiftPx = ((displayW - actualWidthPx) / 2f).coerceAtLeast(0f)
        val desiredTx = dp(currentSettings.floatingOffsetXDp).toFloat()
            .coerceIn(-maxShiftPx, maxShiftPx)
        if (keyboardFrameWrapper.translationX != desiredTx) {
            keyboardFrameWrapper.translationX = desiredTx
            rootLayout.requestLayout()
        }

        val safeLiftDp = currentSettings.floatingBottomLiftDp.coerceIn(0, KeyboardSettings.MAX_BOTTOM_LIFT_DP)
        val liftParams = floatingLiftSpacer.layoutParams as LinearLayout.LayoutParams
        val desiredLiftPx = dp(safeLiftDp)
        if (liftParams.height != desiredLiftPx) {
            liftParams.height = desiredLiftPx
            floatingLiftSpacer.layoutParams = liftParams
            floatingLiftSpacer.requestLayout()
        }

        // Dynamically scale toolbar & suggestion strip controls so they never clip when keyboard shrinks
        val barScale = (0.78f + 0.22f * widthFrac).coerceIn(0.84f, 1.0f)
        val iconPx = dp((32f * barScale).toInt())
        val barHeightPx = dp((38f * barScale).toInt())
        val suggestionHeightPx = dp((36f * barScale).toInt())

        if (utilityIconsScroll.layoutParams.height != barHeightPx) {
            utilityIconsScroll.layoutParams = utilityIconsScroll.layoutParams.apply { height = barHeightPx }
            utilityIconsRow.layoutParams = utilityIconsRow.layoutParams.apply { height = barHeightPx }
        }
        if (suggestionStripScroll.layoutParams.height != suggestionHeightPx) {
            suggestionStripScroll.layoutParams = suggestionStripScroll.layoutParams.apply { height = suggestionHeightPx }
        }

        // Apply exact persisted keyboardHeightDp (clamped to 180dp .. 55% screen height) across all layouts & orientations
        val maxHeightDp = computeMaxKeyboardHeightDp()
        if (currentSettings.keyboardHeightDp >= KeyboardSettings.MIN_KEYBOARD_HEIGHT_DP) {
            val clampedTotalHeightDp = currentSettings.keyboardHeightDp
                .coerceIn(KeyboardSettings.MIN_KEYBOARD_HEIGHT_DP, maxHeightDp)
            val chromePx = computeChromeHeightPx(barHeightPx, suggestionHeightPx)
            val canvasTargetPx = (dp(clampedTotalHeightDp) - chromePx).coerceAtLeast(dp(110))
            keyboardCanvasView.setTargetCanvasHeightPx(canvasTargetPx)
        } else {
            keyboardCanvasView.setTargetCanvasHeightPx(0)
        }

        resizeOverlayView.setEdgeClearance(
            isFullWidth = !isNarrow,
            isDockedBottom = safeLiftDp <= 0
        )

        listOf<View>(toolsTopBtn, clipboardTopBtn, emojiTopBtn, atSymbolTopBtn, settingsTopBtn).forEach { btn ->
            val lp = btn.layoutParams
            if (lp.width != iconPx || lp.height != iconPx) {
                lp.width = iconPx
                lp.height = iconPx
                btn.layoutParams = lp
            }
        }
        val capsLp = capsLockTopBtn.layoutParams
        if (capsLp.height != iconPx) {
            capsLp.height = iconPx
            capsLockTopBtn.layoutParams = capsLp
        }
        val voiceTextSp = (11.5f * barScale).coerceAtLeast(9.8f)
        banglaVoiceBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, voiceTextSp)
        englishVoiceBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, voiceTextSp)
        capsLockTopBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, (10.5f * barScale).coerceAtLeast(9f))
    }

    private fun persistCustomResizeBounds() {
        val finalSettings = currentSettings
        val safeW = finalSettings.effectiveWidthFraction
        val safeLift = finalSettings.floatingBottomLiftDp.coerceIn(0, KeyboardSettings.MAX_BOTTOM_LIFT_DP)
        val isCustomPlaced = safeW < 0.995f || safeLift > 0 || finalSettings.floatingOffsetXDp != 0
        BornoVoiceApplication.container(this).keyboardPreferences.updateSettings {
            it.copy(
                keyboardHeightDp = finalSettings.keyboardHeightDp,
                customRowHeightDp = finalSettings.customRowHeightDp,
                customWidthFraction = safeW,
                floatingWidthFraction = safeW,
                floatingOffsetXDp = finalSettings.floatingOffsetXDp,
                floatingBottomLiftDp = safeLift,
                oneHandedMode = OneHandedMode.OFF,
                isFloatingMode = isCustomPlaced
            )
        }
    }

    private fun createResizeOverlayListener(): KeyboardResizeOverlayView.ResizeOverlayListener {
        return object : KeyboardResizeOverlayView.ResizeOverlayListener {
            override fun currentGeometry(): KeyboardResizeOverlayView.KeyboardGeometrySnapshot {
                val density = resources.displayMetrics.density.coerceAtLeast(1f)
                val maxHeightDp = computeMaxKeyboardHeightDp()
                val measuredTotalDp = (keyboardCardContainer.height / density).toInt()
                val currentHeightDp = when {
                    currentSettings.keyboardHeightDp >= KeyboardSettings.MIN_KEYBOARD_HEIGHT_DP ->
                        currentSettings.keyboardHeightDp.coerceIn(KeyboardSettings.MIN_KEYBOARD_HEIGHT_DP, maxHeightDp)
                    measuredTotalDp >= KeyboardSettings.MIN_KEYBOARD_HEIGHT_DP ->
                        measuredTotalDp.coerceIn(KeyboardSettings.MIN_KEYBOARD_HEIGHT_DP, maxHeightDp)
                    else -> {
                        val fallback = keyboardCanvasView.currentRowCount() * currentSettings.effectiveRowHeightDp + 86
                        fallback.coerceIn(KeyboardSettings.MIN_KEYBOARD_HEIGHT_DP, maxHeightDp)
                    }
                }
                return KeyboardResizeOverlayView.KeyboardGeometrySnapshot(
                    keyboardHeightDp = currentHeightDp,
                    minHeightDp = KeyboardSettings.MIN_KEYBOARD_HEIGHT_DP,
                    maxHeightDp = maxHeightDp,
                    widthFraction = currentSettings.effectiveWidthFraction,
                    offsetXDp = currentSettings.floatingOffsetXDp,
                    bottomLiftDp = currentSettings.floatingBottomLiftDp.coerceIn(0, KeyboardSettings.MAX_BOTTOM_LIFT_DP),
                    screenWidthPx = resources.displayMetrics.widthPixels.coerceAtLeast(dp(320)),
                    maxBottomLiftDp = KeyboardSettings.MAX_BOTTOM_LIFT_DP
                )
            }

            override fun onLiveGeometryChange(
                keyboardHeightDp: Int,
                widthFraction: Float,
                offsetXDp: Int,
                bottomLiftDp: Int
            ) {
                val maxHeightDp = computeMaxKeyboardHeightDp()
                val clampedHeightDp = keyboardHeightDp.coerceIn(KeyboardSettings.MIN_KEYBOARD_HEIGHT_DP, maxHeightDp)
                val clampedW = widthFraction.coerceIn(KeyboardSettings.MIN_WIDTH_FRACTION, 1.0f)
                val clampedX = offsetXDp.coerceIn(-240, 240)
                val clampedLift = bottomLiftDp.coerceIn(0, KeyboardSettings.MAX_BOTTOM_LIFT_DP)
                val isCustomPlaced = clampedW < 0.995f || clampedLift > 0 || clampedX != 0

                val density = resources.displayMetrics.density.coerceAtLeast(1f)
                val chromeDp = (computeChromeHeightPx(dp(38), dp(36)) / density).toInt()
                val derivedRowH = ((clampedHeightDp - chromeDp - 12) / keyboardCanvasView.currentRowCount())
                    .coerceIn(KeyboardSettings.MIN_ROW_HEIGHT_DP, KeyboardSettings.MAX_ROW_HEIGHT_DP)

                currentSettings = currentSettings.copy(
                    keyboardHeightDp = clampedHeightDp,
                    customRowHeightDp = derivedRowH,
                    customWidthFraction = clampedW,
                    floatingWidthFraction = clampedW,
                    floatingOffsetXDp = clampedX,
                    floatingBottomLiftDp = clampedLift,
                    oneHandedMode = OneHandedMode.OFF,
                    isFloatingMode = isCustomPlaced
                )
                applyKeyboardPlacementAndScaling()
                keyboardCanvasView.applyState(currentSettings, currentLayer)
            }

            override fun onDragEnded() {
                persistCustomResizeBounds()
            }

            override fun onResetRequested() {
                val prefs = BornoVoiceApplication.container(this@VoiceKeyboardIME).keyboardPreferences
                prefs.resetPositionAndSize()
                currentSettings = prefs.settings.value
                feedbackHelper.triggerKeyFeedback(currentSettings)
                applyThemeStyling()
                keyboardCanvasView.applyState(currentSettings, currentLayer)
            }

            override fun onDoneRequested() {
                isResizeModeActive = false
                persistCustomResizeBounds()
                feedbackHelper.triggerKeyFeedback(currentSettings)
                applyThemeStyling()
                keyboardCanvasView.applyState(currentSettings, currentLayer)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Keyboard Key & Gesture Handling
    // -------------------------------------------------------------------------

    override fun onKeyPressedFeedback(action: KeyAction) {
        feedbackHelper.triggerKeyFeedback(
            settings = currentSettings,
            isDelete = action is KeyAction.Backspace,
            isSpace = action is KeyAction.Space
        )
    }

    override fun onKeyAction(action: KeyAction, isLongPress: Boolean) {
        // When inline suggestion editing is active, route keyboard typing directly into the edit buffer
        if (editingSuggestionOriginal != null) {
            if (handleInlineSuggestionEditKey(action)) return
        }
        if (actionSuggestionWord != null) {
            actionSuggestionWord = null
        }

        val ic = currentInputConnection ?: return

        when (action) {
            is KeyAction.Text -> {
                handleTextInput(action.output)
            }

            KeyAction.Shift -> {
                val now = System.currentTimeMillis()
                val prefs = BornoVoiceApplication.container(this).keyboardPreferences
                currentLayer = when {
                    currentLayer == KeyboardLayer.CAPS_LOCK -> {
                        if (currentSettings.allCapsLock) {
                            prefs.setAllCapsLock(false)
                            currentSettings = currentSettings.copy(allCapsLock = false)
                        }
                        KeyboardLayer.NORMAL
                    }
                    currentLayer == KeyboardLayer.SHIFT && now - lastShiftTapTime < 350L -> {
                        prefs.setAllCapsLock(true)
                        currentSettings = currentSettings.copy(allCapsLock = true)
                        KeyboardLayer.CAPS_LOCK
                    }
                    currentLayer == KeyboardLayer.SHIFT -> KeyboardLayer.NORMAL
                    else -> KeyboardLayer.SHIFT
                }
                lastShiftTapTime = now
                applyThemeStyling()
                keyboardCanvasView.applyState(currentSettings, currentLayer)
                refreshSuggestionsUI()
            }

            KeyAction.Backspace -> {
                if (composingBuffer.isNotEmpty()) {
                    composingBuffer.deleteCharAt(composingBuffer.length - 1)
                    if (composingBuffer.isEmpty()) {
                        ic.commitText("", 1)
                    } else {
                        ic.setComposingText(composingBuffer.toString(), 1)
                    }
                } else {
                    val selected = ic.getSelectedText(0)
                    if (!selected.isNullOrEmpty()) {
                        ic.commitText("", 1)
                        shadowCurrentWord.clear()
                    } else {
                        ic.deleteSurroundingText(1, 0)
                        if (shadowCurrentWord.isNotEmpty()) {
                            shadowCurrentWord.deleteCharAt(shadowCurrentWord.length - 1)
                        }
                    }
                }
                updateAutoShiftAfterEdit()
                refreshSuggestionsUI()
            }

            KeyAction.Space -> {
                val now = System.currentTimeMillis()
                if (composingBuffer.isNotEmpty()) {
                    val converted = PhoneticEngine.primaryConversion(
                        composingBuffer.toString(),
                        currentSettings.activeLanguage
                    )
                    composingBuffer.clear()
                    ic.commitText("$converted ", 1)
                    learnWord(converted)
                    shadowPreviousWord = converted
                    shadowCurrentWord.clear()
                } else {
                    learnWordBeforeCursor()
                    if (shadowCurrentWord.isNotEmpty()) {
                        shadowPreviousWord = shadowCurrentWord.toString()
                        shadowCurrentWord.clear()
                    }
                    if (currentSettings.doubleSpacePeriod && now - lastSpaceTapTime < 360L) {
                        val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
                        if (before.endsWith(" ") && before.length >= 2 && !before[before.length - 2].isWhitespace()) {
                            ic.deleteSurroundingText(1, 0)
                            ic.commitText("${currentSettings.activeLanguage.periodChar} ", 1)
                        } else {
                            ic.commitText(" ", 1)
                        }
                    } else {
                        ic.commitText(" ", 1)
                    }
                }
                lastSpaceTapTime = now
                updateAutoShiftAfterEdit()
                refreshSuggestionsUI()
            }

            KeyAction.Enter -> {
                if (composingBuffer.isNotEmpty()) {
                    commitComposingIfNeeded()
                } else {
                    learnWordBeforeCursor()
                }
                if (shadowCurrentWord.isNotEmpty()) {
                    shadowPreviousWord = shadowCurrentWord.toString()
                    shadowCurrentWord.clear()
                }
                val imeAction = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
                    ?: EditorInfo.IME_ACTION_NONE
                val isMultiLine = (currentInputEditorInfo?.inputType
                    ?.and(android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE) ?: 0) != 0
                if (!isMultiLine && imeAction != EditorInfo.IME_ACTION_NONE &&
                    imeAction != EditorInfo.IME_ACTION_UNSPECIFIED
                ) {
                    ic.performEditorAction(imeAction)
                } else {
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
                }
                updateAutoShiftAfterEdit()
                refreshSuggestionsUI()
            }

            KeyAction.ToggleSymbols -> {
                commitComposingIfNeeded()
                currentLayer = if (currentLayer == KeyboardLayer.SYMBOLS_1 || currentLayer == KeyboardLayer.SYMBOLS_2) {
                    if (currentSettings.allCapsLock) KeyboardLayer.CAPS_LOCK else KeyboardLayer.NORMAL
                } else {
                    KeyboardLayer.SYMBOLS_1
                }
                applyThemeStyling()
                keyboardCanvasView.applyState(currentSettings, currentLayer)
            }

            KeyAction.ToggleSymbolsAlt -> {
                currentLayer = if (currentLayer == KeyboardLayer.SYMBOLS_2) {
                    KeyboardLayer.SYMBOLS_1
                } else {
                    KeyboardLayer.SYMBOLS_2
                }
                keyboardCanvasView.applyState(currentSettings, currentLayer)
            }

            KeyAction.Globe -> {
                commitComposingIfNeeded()
                val next = BornoVoiceApplication.container(this)
                    .keyboardPreferences.cycleNextLanguage(forward = true)
                currentSettings = currentSettings.copy(activeLanguage = next)
                currentLayer = if (currentSettings.allCapsLock) KeyboardLayer.CAPS_LOCK else KeyboardLayer.NORMAL
                applyThemeStyling()
                keyboardCanvasView.applyState(currentSettings, currentLayer)
                refreshSuggestionsUI()
            }

            KeyAction.Emoji -> {
                commitComposingIfNeeded()
                togglePanel(ActivePanel.EMOJI)
            }
        }
    }

    override fun onBackspaceWordSwipe() {
        if (editingSuggestionOriginal != null) {
            editingSuggestionBuffer.clear()
            refreshSuggestionsUI()
            return
        }
        val ic = currentInputConnection ?: return
        if (composingBuffer.isNotEmpty()) {
            composingBuffer.clear()
            ic.commitText("", 1)
            refreshSuggestionsUI()
            return
        }
        val before = ic.getTextBeforeCursor(48, 0)?.toString().orEmpty()
        if (before.isEmpty()) {
            if (shadowCurrentWord.isNotEmpty()) {
                ic.deleteSurroundingText(shadowCurrentWord.length, 0)
                shadowCurrentWord.clear()
                feedbackHelper.triggerKeyFeedback(currentSettings, isDelete = true)
                refreshSuggestionsUI()
            }
            return
        }
        var deleteCount = 0
        var idx = before.length - 1
        while (idx >= 0 && before[idx].isWhitespace()) {
            deleteCount++
            idx--
        }
        while (idx >= 0 && !before[idx].isWhitespace()) {
            deleteCount++
            idx--
        }
        if (deleteCount > 0) {
            ic.deleteSurroundingText(deleteCount, 0)
            shadowCurrentWord.clear()
            feedbackHelper.triggerKeyFeedback(currentSettings, isDelete = true)
            refreshSuggestionsUI()
        }
    }

    override fun onSpacebarCursorDelta(delta: Int) {
        val ic = currentInputConnection ?: return
        commitComposingIfNeeded()
        shadowCurrentWord.clear()
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        if (extracted != null) {
            val currentPos = extracted.selectionEnd
            val targetPos = (currentPos + delta).coerceIn(0, extracted.text.length)
            ic.setSelection(targetPos, targetPos)
        } else {
            val keyCode = if (delta > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
            repeat(kotlin.math.abs(delta).coerceAtMost(5)) {
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            }
        }
    }

    override fun onSpacebarLanguageSwipe(forward: Boolean) {
        commitComposingIfNeeded()
        val next = BornoVoiceApplication.container(this)
            .keyboardPreferences.cycleNextLanguage(forward = forward)
        currentSettings = currentSettings.copy(activeLanguage = next)
        currentLayer = if (currentSettings.allCapsLock) KeyboardLayer.CAPS_LOCK else KeyboardLayer.NORMAL
        applyThemeStyling()
        keyboardCanvasView.applyState(currentSettings, currentLayer)
        refreshSuggestionsUI()
    }

    private fun handleInlineSuggestionEditKey(action: KeyAction): Boolean {
        return when (action) {
            is KeyAction.Text -> {
                editingSuggestionBuffer.append(action.output)
                if (currentLayer == KeyboardLayer.SHIFT) {
                    currentLayer = KeyboardLayer.NORMAL
                    keyboardCanvasView.applyState(currentSettings, currentLayer)
                }
                refreshSuggestionsUI()
                true
            }
            KeyAction.Backspace -> {
                if (editingSuggestionBuffer.isNotEmpty()) {
                    editingSuggestionBuffer.deleteCharAt(editingSuggestionBuffer.length - 1)
                }
                refreshSuggestionsUI()
                true
            }
            KeyAction.Space -> {
                editingSuggestionBuffer.append(' ')
                refreshSuggestionsUI()
                true
            }
            KeyAction.Enter -> {
                saveInlineEditedSuggestion()
                true
            }
            KeyAction.Shift,
            KeyAction.ToggleSymbols,
            KeyAction.ToggleSymbolsAlt,
            KeyAction.Globe -> false
            KeyAction.Emoji -> {
                cancelInlineSuggestionEdit()
                false
            }
        }
    }

    private fun saveInlineEditedSuggestion() {
        val original = editingSuggestionOriginal ?: return
        val edited = editingSuggestionBuffer.toString().trim()
        val container = BornoVoiceApplication.container(this)
        if (edited.isNotEmpty()) {
            container.userDictionary.editWord(original, edited)
            container.dataBackupManager.triggerSuggestionSaveAsync()
        }
        editingSuggestionOriginal = null
        editingSuggestionBuffer.clear()
        actionSuggestionWord = null
        feedbackHelper.triggerKeyFeedback(currentSettings)
        refreshSuggestionsUI()
    }

    private fun cancelInlineSuggestionEdit() {
        editingSuggestionOriginal = null
        editingSuggestionBuffer.clear()
        actionSuggestionWord = null
        refreshSuggestionsUI()
    }

    private fun handleTextInput(output: String) {
        val ic = currentInputConnection ?: return
        val isPhonetic = currentSettings.activeLanguage.isPhonetic &&
            currentLayer != KeyboardLayer.SYMBOLS_1 &&
            currentLayer != KeyboardLayer.SYMBOLS_2

        if (isPhonetic && output.length == 1 && (output[0].isLetter() || output[0] == '^')) {
            composingBuffer.append(output)
            ic.setComposingText(composingBuffer.toString(), 1)
        } else {
            if (composingBuffer.isNotEmpty()) {
                val converted = PhoneticEngine.primaryConversion(
                    composingBuffer.toString(),
                    currentSettings.activeLanguage
                )
                composingBuffer.clear()
                ic.commitText(converted + output, 1)
                learnWord(converted)
                shadowPreviousWord = converted
                shadowCurrentWord.clear()
            } else {
                for (ch in output) {
                    if (isTokenChar(ch)) {
                        shadowCurrentWord.append(ch)
                    } else {
                        learnWordBeforeCursor()
                        if (shadowCurrentWord.isNotEmpty()) {
                            val finished = shadowCurrentWord.toString()
                            learnWord(finished)
                            shadowPreviousWord = cleanTokenForBigram(finished)
                            shadowCurrentWord.clear()
                        }
                    }
                }
                ic.commitText(output, 1)
            }
        }

        // Release single-shot Shift after typing a character
        if (currentLayer == KeyboardLayer.SHIFT) {
            currentLayer = KeyboardLayer.NORMAL
            keyboardCanvasView.applyState(currentSettings, currentLayer)
        }
        refreshSuggestionsUI()
    }

    private fun commitComposingIfNeeded() {
        if (composingBuffer.isEmpty()) return
        val ic = currentInputConnection
        val converted = PhoneticEngine.primaryConversion(
            composingBuffer.toString(),
            currentSettings.activeLanguage
        )
        composingBuffer.clear()
        ic?.commitText(converted, 1)
        learnWord(converted)
        shadowPreviousWord = converted
        shadowCurrentWord.clear()
        refreshSuggestionsUI()
    }

    /**
     * Universal token membership: accepts ANY non-whitespace character (A-Z, a-z, 0-9,
     * symbols like +, -, /, @, #, Bengali, etc.) so Trie prefix matching triggers immediately
     * for phone numbers, dates, emails, symbols, and words in every app.
     */
    private fun isTokenChar(ch: Char): Boolean {
        return !ch.isWhitespace()
    }

    private fun cleanTokenForBigram(token: String): String {
        return token.trim().trimEnd { ch -> ch in ".,!?;:\"'()[]{}।—…" }
    }

    private fun isMaskedOrRestrictedText(text: String): Boolean {
        if (text.isEmpty()) return true
        return text.all { it == '\u2022' || it == '\u25CF' || it == '*' || it.isWhitespace() }
    }

    /**
     * Extracts (currentWord, previousWord) universally across all Android apps, password/secure
     * fields, and custom WebViews for ANY character type (letters, digits, symbols, Bengali).
     * Falls back seamlessly to the IME's shadow word tracker whenever
     * [android.view.inputmethod.InputConnection.getTextBeforeCursor] returns empty or masked text.
     */
    private fun extractWordContextBeforeCursor(): Pair<String, String> {
        if (composingBuffer.isNotEmpty()) {
            val before = currentInputConnection?.getTextBeforeCursor(48, 0)?.toString().orEmpty()
            val prevTokens = before.trimEnd().split(Regex("\\s+")).filter { it.isNotBlank() }
            val prevWord = if (prevTokens.size >= 2) cleanTokenForBigram(prevTokens[prevTokens.size - 2]) else shadowPreviousWord
            return composingBuffer.toString() to prevWord
        }

        val before = currentInputConnection?.getTextBeforeCursor(64, 0)?.toString().orEmpty()
        if (isMaskedOrRestrictedText(before)) {
            return shadowCurrentWord.toString() to shadowPreviousWord
        }

        val endsWithTokenChar = isTokenChar(before.last())
        if (endsWithTokenChar) {
            var idx = before.length - 1
            while (idx >= 0 && isTokenChar(before[idx])) idx--
            val currentToken = before.substring(idx + 1)
            val preceding = before.substring(0, (idx + 1).coerceAtLeast(0)).trimEnd()
            val prevWord = preceding.split(Regex("\\s+"))
                .lastOrNull { it.isNotBlank() }
                ?.let { cleanTokenForBigram(it) }
                .orEmpty()
            return currentToken to prevWord
        } else {
            // In some custom WebViews, getTextBeforeCursor lags behind shadowCurrentWord
            if (shadowCurrentWord.isNotEmpty() && !before.endsWith(" ")) {
                return shadowCurrentWord.toString() to shadowPreviousWord
            }
            val prevWord = before.trimEnd()
                .split(Regex("\\s+"))
                .lastOrNull { it.isNotBlank() }
                ?.let { cleanTokenForBigram(it) }
                .orEmpty()
                .ifEmpty { shadowPreviousWord }
            return "" to prevWord
        }
    }

    /**
     * Detects the active keyboard capitalization state for dynamic suggestion casing:
     * - ALL CAPS mode (`CAPS ON`)
     * - Title Case / Auto-capitalized first letter (Shift active, or started word with Shift/auto-cap,
     *   or right after a full stop `.` / Bengali dari `।` / start of field)
     * - Lowercase mode (`capsLock = false`, `shift = false`)
     */
    private fun resolveActiveSuggestionCaseMode(currentWord: String): SuggestionCaseMode {
        if (currentSettings.allCapsLock || currentLayer == KeyboardLayer.CAPS_LOCK) {
            return SuggestionCaseMode.ALL_CAPS
        }
        if (currentLayer == KeyboardLayer.SHIFT) {
            return SuggestionCaseMode.TITLE_CASE
        }
        if (currentWord.isNotEmpty()) {
            val letters = currentWord.filter { it.isLetter() }
            if (letters.length >= 2 && letters.all { it.isUpperCase() }) {
                return SuggestionCaseMode.ALL_CAPS
            }
            val firstLetter = letters.firstOrNull()
            if (firstLetter != null && firstLetter.isUpperCase()) {
                return SuggestionCaseMode.TITLE_CASE
            }
            return SuggestionCaseMode.LOWERCASE
        }
        if (currentSettings.autoCapitalization && shouldAutoCapitalize()) {
            return SuggestionCaseMode.TITLE_CASE
        }
        return SuggestionCaseMode.LOWERCASE
    }

    private fun learnWord(word: String) {
        if (word.length >= 2) {
            val container = BornoVoiceApplication.container(this)
            container.userDictionary.learnWord(word)
        }
    }

    private fun learnWordBeforeCursor() {
        val (currentWord, _) = extractWordContextBeforeCursor()
        if (currentWord.length >= 2) {
            learnWord(currentWord)
        }
    }

    private fun applySuggestionCandidate(rawWord: String) {
        val ic = currentInputConnection ?: return
        feedbackHelper.triggerKeyFeedback(currentSettings)
        actionSuggestionWord = null

        val (currentWord, _) = extractWordContextBeforeCursor()
        val caseMode = resolveActiveSuggestionCaseMode(currentWord)
        val word = TextPredictionEngine.applyDynamicCase(rawWord, caseMode)

        if (composingBuffer.isNotEmpty()) {
            composingBuffer.clear()
            ic.commitText("$word ", 1)
        } else {
            val deleteCount = when {
                currentWord.isNotEmpty() -> currentWord.length
                shadowCurrentWord.isNotEmpty() -> shadowCurrentWord.length
                else -> 0
            }
            if (deleteCount > 0) {
                ic.deleteSurroundingText(deleteCount, 0)
            }
            val beforeNow = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
            val leadingSpace = if (beforeNow.isNotEmpty() && !isMaskedOrRestrictedText(beforeNow) && isTokenChar(beforeNow.last())) {
                " "
            } else {
                ""
            }
            ic.commitText("$leadingSpace$word ", 1)
        }
        shadowPreviousWord = cleanTokenForBigram(word)
        shadowCurrentWord.clear()
        learnWord(rawWord)
        BornoVoiceApplication.container(this).dataBackupManager.triggerSuggestionSaveAsync()
        // Release single-shot Shift after inserting a suggestion
        if (currentLayer == KeyboardLayer.SHIFT) {
            currentLayer = KeyboardLayer.NORMAL
            keyboardCanvasView.applyState(currentSettings, currentLayer)
        }
        updateAutoShiftAfterEdit()
        refreshSuggestionsUI()
    }

    private fun refreshSuggestionsUI() {
        if (!::suggestionStripScroll.isInitialized) return
        val voiceBusy = sessionController.state.value !is VoiceSessionState.Idle
        // Universal compatibility: never hide suggestions based on EditorInfo.inputType
        val shouldShow = !voiceBusy &&
            activePanel == ActivePanel.KEYBOARD &&
            (currentSettings.showSuggestionStrip ||
                composingBuffer.isNotEmpty() ||
                actionSuggestionWord != null ||
                editingSuggestionOriginal != null)

        if (!shouldShow) {
            suggestionStripScroll.visibility = View.GONE
            return
        }

        // Mode A: Inline Edit Suggestion Bar
        val editingOriginal = editingSuggestionOriginal
        if (editingOriginal != null) {
            renderInlineSuggestionEditBar()
            return
        }

        // Mode B: Inline Action Bar (Edit / Delete) after long-pressing a suggestion
        val actionWord = actionSuggestionWord
        if (actionWord != null) {
            renderInlineSuggestionActionBar(actionWord)
            return
        }

        // Mode C: Standard Real-time Suggestion Chips (tap to insert, long-press to Edit / Delete)
        val (currentWord, previousWord) = extractWordContextBeforeCursor()
        val container = BornoVoiceApplication.container(this)
        val dictStore = container.userDictionary
        val savedSnippets = container.clipboardHistory.items.value.map { it.text }
        val activeCaseMode = resolveActiveSuggestionCaseMode(currentWord)
        val candidates = TextPredictionEngine.predict(
            currentWord = currentWord,
            previousWord = previousWord,
            language = currentSettings.activeLanguage,
            customDictionary = dictStore.words.value,
            blockedWords = dictStore.deletedWords.value,
            savedSnippets = savedSnippets,
            caseMode = activeCaseMode,
            maxResults = 4
        )

        if (candidates.isEmpty()) {
            suggestionStripScroll.visibility = View.GONE
            return
        }

        suggestionStripRow.removeAllViews()
        candidates.forEachIndexed { index, cand ->
            val isHighlighted = index == 0 && (cand.isAutoCorrection || composingBuffer.isNotEmpty())
            val chipBg = if (isHighlighted) currentTheme.accent.toInt() else currentTheme.keyBg.toInt()
            val chipFg = if (isHighlighted) contrastText(chipBg) else currentTheme.keyText.toInt()
            val chip = TextView(this).apply {
                text = cand.text
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(chipFg)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = if (isHighlighted) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setPadding(dp(10), dp(4), dp(10), dp(4))
                background = rounded(
                    fill = chipBg,
                    radiusDp = 8f,
                    stroke = if (isHighlighted) null else currentTheme.keyBorder.toInt()
                )
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    1f
                ).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                }
                setOnClickListener { applySuggestionCandidate(cand.text) }
                setOnLongClickListener {
                    feedbackHelper.triggerKeyFeedback(currentSettings)
                    actionSuggestionWord = cand.text
                    refreshSuggestionsUI()
                    true
                }
            }
            suggestionStripRow.addView(chip)
        }
        suggestionStripScroll.visibility = View.VISIBLE
    }

    private fun renderInlineSuggestionActionBar(word: String) {
        suggestionStripRow.removeAllViews()

        val label = TextView(this).apply {
            text = "“$word”"
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(currentTheme.keyText.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(2), dp(8), dp(2))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }

        val editBtn = createSuggestionActionPill(
            label = "✎ Edit",
            bgColor = currentTheme.accent.toInt(),
            fgColor = contrastText(currentTheme.accent.toInt())
        ) {
            feedbackHelper.triggerKeyFeedback(currentSettings)
            editingSuggestionOriginal = word
            editingSuggestionBuffer.clear()
            editingSuggestionBuffer.append(word)
            actionSuggestionWord = null
            refreshSuggestionsUI()
        }

        val deleteBtn = createSuggestionActionPill(
            label = "🗑 Delete",
            bgColor = 0xFFDC2626.toInt(),
            fgColor = 0xFFFFFFFF.toInt()
        ) {
            feedbackHelper.triggerKeyFeedback(currentSettings, isDelete = true)
            val container = BornoVoiceApplication.container(this)
            container.userDictionary.deleteWord(word)
            container.dataBackupManager.triggerSuggestionSaveAsync()
            actionSuggestionWord = null
            refreshSuggestionsUI()
        }

        val cancelBtn = createSuggestionActionPill(
            label = "✕",
            bgColor = currentTheme.functionalKeyBg.toInt(),
            fgColor = currentTheme.keyText.toInt()
        ) {
            actionSuggestionWord = null
            refreshSuggestionsUI()
        }

        suggestionStripRow.addView(label)
        suggestionStripRow.addView(editBtn)
        suggestionStripRow.addView(deleteBtn)
        suggestionStripRow.addView(cancelBtn)
        suggestionStripScroll.visibility = View.VISIBLE
    }

    private fun renderInlineSuggestionEditBar() {
        suggestionStripRow.removeAllViews()

        val bufferDisplay = TextView(this).apply {
            val currentText = editingSuggestionBuffer.toString()
            text = if (currentText.isEmpty()) "✎ Type word…" else "✎ $currentText|"
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.START
            setTextColor(currentTheme.keyText.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(2), dp(10), dp(2))
            background = rounded(
                fill = currentTheme.keyBg.toInt(),
                radiusDp = 8f,
                stroke = currentTheme.accent.toInt()
            )
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.MATCH_PARENT,
                1f
            ).apply { marginEnd = dp(4) }
        }

        val saveBtn = createSuggestionActionPill(
            label = "✓ Save",
            bgColor = currentTheme.accent.toInt(),
            fgColor = contrastText(currentTheme.accent.toInt())
        ) {
            saveInlineEditedSuggestion()
        }

        val cancelBtn = createSuggestionActionPill(
            label = "✕",
            bgColor = currentTheme.functionalKeyBg.toInt(),
            fgColor = currentTheme.keyText.toInt()
        ) {
            cancelInlineSuggestionEdit()
        }

        suggestionStripRow.addView(bufferDisplay)
        suggestionStripRow.addView(saveBtn)
        suggestionStripRow.addView(cancelBtn)
        suggestionStripScroll.visibility = View.VISIBLE
    }

    private fun createSuggestionActionPill(
        label: String,
        bgColor: Int,
        fgColor: Int,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(fgColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = rounded(bgColor, 8f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            ).apply {
                marginStart = dp(3)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun updateAutoShiftAfterEdit() {
        if (!currentSettings.autoCapitalization ||
            currentLayer == KeyboardLayer.CAPS_LOCK ||
            currentLayer == KeyboardLayer.SYMBOLS_1 ||
            currentLayer == KeyboardLayer.SYMBOLS_2 ||
            currentSettings.activeLanguage.isPhonetic
        ) {
            return
        }
        val nextLayer = if (shouldAutoCapitalize()) KeyboardLayer.SHIFT else KeyboardLayer.NORMAL
        if (nextLayer != currentLayer) {
            currentLayer = nextLayer
            keyboardCanvasView.applyState(currentSettings, currentLayer)
        }
    }

    private fun shouldAutoCapitalize(): Boolean {
        val ic = currentInputConnection ?: return false
        val before = ic.getTextBeforeCursor(4, 0)?.toString().orEmpty()
        if (before.isEmpty()) return true
        val trimmed = before.trimEnd()
        if (trimmed.isEmpty()) return true
        val last = trimmed.last()
        return (last == '.' || last == '!' || last == '?' || last == '।' || last == '\n') &&
            before.last().isWhitespace()
    }

    // -------------------------------------------------------------------------
    // Native Android Voice Typing inside Keyboard
    // -------------------------------------------------------------------------

    private fun onVoiceButtonTapped(mode: VoiceMode) {
        commitComposingIfNeeded()

        if (!sessionController.hasRecordPermission()) {
            showInlineVoiceError("Mic permission needed · Tap ⚙️")
            return
        }

        when (val state = sessionController.state.value) {
            is VoiceSessionState.Listening -> {
                if (state.mode == mode) {
                    stopAndCommitVoice()
                } else {
                    sessionController.cancel()
                    startVoiceListening(mode)
                }
            }
            is VoiceSessionState.Processing -> Unit
            is VoiceSessionState.Idle,
            is VoiceSessionState.Error -> {
                sessionController.clearError()
                startVoiceListening(mode)
            }
        }
    }

    private fun startVoiceListening(mode: VoiceMode) {
        val container = BornoVoiceApplication.container(this)
        activeVoiceHasComposing = false
        sessionController.startContinuousListening(
            mode = mode,
            settingsProvider = { container.settingsRepository.currentSettings() },
            onPartialResult = { partial ->
                val ic = currentInputConnection ?: return@startContinuousListening
                if (partial.isBlank()) {
                    if (activeVoiceHasComposing) {
                        ic.setComposingText("", 1)
                        ic.finishComposingText()
                        activeVoiceHasComposing = false
                    }
                } else {
                    val before = if (!activeVoiceHasComposing) {
                        ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
                    } else {
                        ""
                    }
                    val spacer = if (!activeVoiceHasComposing && before.isNotEmpty() && !before.last().isWhitespace()) " " else ""
                    ic.setComposingText(spacer + partial, 1)
                    activeVoiceHasComposing = true
                }
            },
            onSegmentResult = { result ->
                val ic = currentInputConnection
                if (ic != null) {
                    val before = if (!activeVoiceHasComposing) {
                        ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
                    } else {
                        ""
                    }
                    val spacer = if (!activeVoiceHasComposing && before.isNotEmpty() && !before.last().isWhitespace()) " " else ""
                    ic.commitText("$spacer${result.formattedText} ", 1)
                    activeVoiceHasComposing = false
                }
                serviceScope.launch {
                    val settings = container.settingsRepository.currentSettings()
                    if (settings.autoCopyToClipboard) {
                        ClipboardHelper.copyText(this@VoiceKeyboardIME, "BornoVoice", result.formattedText)
                        container.clipboardHistory.addClip(result.formattedText)
                    }
                }
            },
            onError = { msg ->
                if (activeVoiceHasComposing) {
                    currentInputConnection?.finishComposingText()
                    activeVoiceHasComposing = false
                }
                showInlineVoiceError(msg)
            }
        )
    }

    private fun stopAndCommitVoice() {
        sessionController.stopListening()
    }

    private fun showInlineVoiceError(message: String) {
        utilityIconsScroll.visibility = View.GONE
        suggestionStripScroll.visibility = View.GONE
        inlineVoiceBar.visibility = View.VISIBLE
        voiceProgressBar.visibility = View.GONE
        voiceWaveformView.visibility = View.GONE
        voiceStopBtn.visibility = View.GONE
        voiceCancelBtn.visibility = View.VISIBLE
        voiceStatusText.layoutParams = LinearLayout.LayoutParams(
            0,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            1f
        ).apply { marginEnd = dp(6) }
        voiceStatusText.maxLines = 2
        voiceStatusText.ellipsize = TextUtils.TruncateAt.END
        voiceStatusText.text = message
        voiceStatusText.setTextColor(0xFFF87171.toInt())
    }

    private fun updateVoiceBarUi(state: VoiceSessionState) {
        when (state) {
            is VoiceSessionState.Idle -> {
                inlineVoiceBar.visibility = View.GONE
                utilityIconsScroll.visibility = View.VISIBLE
                refreshSuggestionsUI()
            }

            is VoiceSessionState.Listening -> {
                utilityIconsScroll.visibility = View.GONE
                suggestionStripScroll.visibility = View.GONE
                inlineVoiceBar.visibility = View.VISIBLE
                voiceProgressBar.visibility = View.GONE
                voiceWaveformView.visibility = View.VISIBLE
                voiceStopBtn.visibility = View.VISIBLE
                voiceCancelBtn.visibility = View.VISIBLE

                voiceStatusText.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
                voiceStatusText.maxLines = 1
                val isBangla = state.mode == VoiceMode.BANGLA_TRANSCRIBE
                voiceWaveformView.setBarColor(if (isBangla) 0xFF34D399.toInt() else 0xFF7AA2F7.toInt())
                voiceWaveformView.updateLevels(state.waveformBars)
                voiceStatusText.setTextColor(currentTheme.keyText.toInt())
                voiceStatusText.text = String.format(
                    "%s %.1fs",
                    if (isBangla) "বাংলা" else "EN",
                    state.elapsedMs / 1000.0
                )
            }

            is VoiceSessionState.Processing -> {
                utilityIconsScroll.visibility = View.GONE
                suggestionStripScroll.visibility = View.GONE
                inlineVoiceBar.visibility = View.VISIBLE
                voiceWaveformView.visibility = View.GONE
                voiceProgressBar.visibility = View.VISIBLE
                voiceStopBtn.visibility = View.GONE
                voiceCancelBtn.visibility = View.GONE
                voiceStatusText.layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply { marginEnd = dp(8) }
                voiceStatusText.maxLines = 1
                voiceStatusText.setTextColor(currentTheme.accent.toInt())
                voiceStatusText.text = "Processing speech…"
            }

            is VoiceSessionState.Error -> {
                showInlineVoiceError(state.message)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Panel Switching (Keyboard / Clipboard / Emoji / Themes)
    // -------------------------------------------------------------------------

    private fun togglePanel(target: ActivePanel) {
        activePanel = if (activePanel == target) ActivePanel.KEYBOARD else target
        if (activePanel == ActivePanel.CLIPBOARD) {
            BornoVoiceApplication.container(this).clipboardHistory.syncSystemClipboard()
        }
        applyThemeStyling()
        renderActiveBodyPanel()
    }

    private fun renderActiveBodyPanel() {
        val container = BornoVoiceApplication.container(this)
        bodyContainer.removeAllViews()
        refreshSuggestionsUI()

        when (activePanel) {
            ActivePanel.KEYBOARD -> {
                bodyContainer.addView(keyboardCanvasView)
                keyboardCanvasView.applyState(currentSettings, currentLayer)
            }

            ActivePanel.TOOLS -> {
                val isResizeCustom = currentSettings.hasCustomResizeOrMove
                val resizeBadge = if (isResizeCustom) "Custom Size" else "Resize"
                val panel = KeyboardOverlayPanels.buildToolsPanel(
                    context = this,
                    theme = currentTheme,
                    isCapsLockOn = currentSettings.allCapsLock || currentLayer == KeyboardLayer.CAPS_LOCK,
                    isNumberRowOn = currentSettings.showNumberRow,
                    isResizeOrFloatingActive = isResizeCustom || isResizeModeActive,
                    resizeModeBadge = resizeBadge,
                    activeLanguageBadge = currentSettings.activeLanguage.shortCode,
                    onOpenThemes = { togglePanel(ActivePanel.THEMES) },
                    onOpenSettings = { openAppDestination(MainActivity.DEST_SETTINGS) },
                    onToggleCapsLock = {
                        toggleAllCapsLock()
                        renderActiveBodyPanel()
                    },
                    onOpenResizeMove = {
                        isResizeModeActive = true
                        activePanel = ActivePanel.KEYBOARD
                        renderActiveBodyPanel()
                        applyThemeStyling()
                    },
                    onToggleNumberRow = {
                        val nextNum = !currentSettings.showNumberRow
                        container.keyboardPreferences.updateSettings { it.copy(showNumberRow = nextNum) }
                        currentSettings = currentSettings.copy(showNumberRow = nextNum)
                        feedbackHelper.triggerKeyFeedback(currentSettings)
                        renderActiveBodyPanel()
                    },
                    onOpenEmoji = { togglePanel(ActivePanel.EMOJI) },
                    onCycleLanguage = {
                        commitComposingIfNeeded()
                        val nextLang = container.keyboardPreferences.cycleNextLanguage(forward = true)
                        currentSettings = currentSettings.copy(activeLanguage = nextLang)
                        feedbackHelper.triggerKeyFeedback(currentSettings)
                        renderActiveBodyPanel()
                    },
                    onOpenClipboard = { togglePanel(ActivePanel.CLIPBOARD) },
                    onClose = {
                        activePanel = ActivePanel.KEYBOARD
                        applyThemeStyling()
                        renderActiveBodyPanel()
                    }
                )
                bodyContainer.addView(panel)
            }

            ActivePanel.CLIPBOARD -> {
                val panel = KeyboardOverlayPanels.buildClipboardPanel(
                    context = this,
                    theme = currentTheme,
                    items = container.clipboardHistory.items.value,
                    onPaste = { item ->
                        currentInputConnection?.commitText(item.text, 1)
                        feedbackHelper.triggerKeyFeedback(currentSettings)
                    },
                    onTogglePin = { item ->
                        container.clipboardHistory.togglePin(item.id)
                        container.dataBackupManager.triggerClipboardSaveAsync()
                    },
                    onDelete = { item ->
                        container.clipboardHistory.deleteClip(item.id)
                        container.dataBackupManager.triggerClipboardSaveAsync()
                    },
                    onClearUnpinned = {
                        container.clipboardHistory.clearUnpinned()
                        container.dataBackupManager.triggerClipboardSaveAsync()
                    },
                    onClose = {
                        activePanel = ActivePanel.KEYBOARD
                        applyThemeStyling()
                        renderActiveBodyPanel()
                    }
                )
                bodyContainer.addView(panel)
            }

            ActivePanel.EMOJI -> {
                val panel = KeyboardOverlayPanels.buildEmojiPanel(
                    context = this,
                    theme = currentTheme,
                    selectedCategory = selectedEmojiCategory,
                    searchQuery = emojiSearchQuery,
                    skinTone = container.keyboardPreferences.skinTone.value,
                    recentEmojis = container.keyboardPreferences.recentEmojis.value,
                    onSelectCategory = { cat ->
                        selectedEmojiCategory = cat
                        emojiSearchQuery = ""
                        renderActiveBodyPanel()
                    },
                    onSearchQueryChange = { q ->
                        emojiSearchQuery = q
                        renderActiveBodyPanel()
                    },
                    onSelectSkinTone = { tone ->
                        container.keyboardPreferences.setEmojiSkinTone(tone)
                        renderActiveBodyPanel()
                    },
                    onEmojiTap = { glyph ->
                        currentInputConnection?.commitText(glyph, 1)
                        container.keyboardPreferences.recordRecentEmoji(glyph)
                        feedbackHelper.triggerKeyFeedback(currentSettings)
                    },
                    onBackspace = {
                        onKeyAction(KeyAction.Backspace)
                    },
                    onClose = {
                        activePanel = ActivePanel.KEYBOARD
                        applyThemeStyling()
                        renderActiveBodyPanel()
                    }
                )
                bodyContainer.addView(panel)
            }

            ActivePanel.THEMES -> {
                val panel = KeyboardOverlayPanels.buildQuickThemePanel(
                    context = this,
                    currentTheme = currentTheme,
                    selectedCategory = selectedThemeCategory,
                    onSelectCategory = { cat ->
                        selectedThemeCategory = cat
                        renderActiveBodyPanel()
                    },
                    onSelectTheme = { spec ->
                        container.keyboardPreferences.selectTheme(spec.id)
                    },
                    onOpenFullGallery = {
                        openAppDestination(MainActivity.DEST_THEMES)
                    },
                    onClose = {
                        activePanel = ActivePanel.KEYBOARD
                        applyThemeStyling()
                        renderActiveBodyPanel()
                    }
                )
                bodyContainer.addView(panel)
            }
        }
    }

    private fun openAppDestination(destination: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_DESTINATION, destination)
        }
        startActivity(intent)
    }

    // -------------------------------------------------------------------------
    // UI Helpers
    // -------------------------------------------------------------------------

    private fun createToolbarDrawableBtn(
        resId: Int,
        description: String,
        onClick: () -> Unit
    ): ImageView {
        return ImageView(this).apply {
            setImageResource(resId)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = description
            setPadding(dp(7), dp(7), dp(7), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                dp(32),
                dp(32)
            ).apply { marginEnd = dp(3) }
            setOnClickListener {
                feedbackHelper.triggerKeyFeedback(currentSettings)
                onClick()
            }
        }
    }

    private fun createToolbarIconBtn(icon: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = icon
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(dp(6), dp(5), dp(6), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                dp(32),
                dp(32)
            ).apply { marginEnd = dp(3) }
            setOnClickListener { onClick() }
        }
    }

    private fun createVoiceToolbarPill(label: String, bgColor: Int, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = rounded(bgColor, 10f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(32)
            ).apply { marginEnd = dp(4) }
            setOnClickListener { onClick() }
        }
    }

    private fun rounded(fill: Int, radiusDp: Float, stroke: Int? = null): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp.toInt()).toFloat()
            setColor(fill)
            if (stroke != null) setStroke(dp(1), stroke)
        }
    }

    private fun contrastText(bgColor: Int): Int {
        return if (Color.luminance(bgColor) > 0.55f) 0xFF0B0F0E.toInt() else 0xFFFFFFFF.toInt()
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
}
