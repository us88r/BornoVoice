package com.offlinevoice.android.ime

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.MainActivity
import com.example.R
import com.offlinevoice.android.BornoVoiceApplication
import com.offlinevoice.android.suggestion.LiteRTSuggestionEngine
import com.offlinevoice.android.ui.views.CompactWaveformView
import com.offlinevoice.android.util.ClipboardHelper
import com.offlinevoice.android.voice.AndroidSpeechRecognizerController
import com.offlinevoice.core.VoiceMode
import com.offlinevoice.core.VoiceSessionState
import com.offlinevoice.core.keyboard.EmojiCategory
import com.offlinevoice.core.keyboard.KeyAction
import com.offlinevoice.core.keyboard.KeyboardLanguageId
import com.offlinevoice.core.keyboard.KeyboardLayer
import com.offlinevoice.core.keyboard.KeyboardLayoutProvider
import com.offlinevoice.core.keyboard.KeyboardSettings
import com.offlinevoice.core.keyboard.KeyboardThemeCatalog
import com.offlinevoice.core.keyboard.KeyboardThemeSpec
import com.offlinevoice.core.keyboard.OneHandedMode
import com.offlinevoice.core.keyboard.OtpDetector
import com.offlinevoice.core.keyboard.OutputScriptStyle
import com.offlinevoice.core.keyboard.PhoneticEngine
import com.offlinevoice.core.keyboard.PredictionCandidate
import com.offlinevoice.core.keyboard.SmartBackspacePolicy
import com.offlinevoice.core.keyboard.SmartEnterAction
import com.offlinevoice.core.keyboard.SmartSuggestionReplacer
import com.offlinevoice.core.keyboard.SmartEnterSpec
import com.offlinevoice.core.keyboard.SuggestionCaseMode
import com.offlinevoice.core.keyboard.TextPredictionEngine
import com.offlinevoice.core.keyboard.ThemeCategory
import com.offlinevoice.core.keyboard.TranslationLanguageCatalog
import com.offlinevoice.core.keyboard.TransliterationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LITE_RT_CONTEXT_CHARS = 240

// Timing used by the adaptive multi-box OTP sequential filler.
private const val OTP_DIGIT_SETTLE_MS = 50L
private const val OTP_POLL_STEP_MS = 20L
private const val OTP_ADVANCE_GRACE_MS = 170L
private const val OTP_MANUAL_ADVANCE_WAIT_MS = 130L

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
        THEMES,
        VOICE_LANG_PICKER,
        VOICE_SCRIPT_POPUP,
        TRANSLATE_SOURCE_PICKER,
        TRANSLATE_TARGET_PICKER,
        TRANSLATE_SCRIPT_POPUP
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var sessionController: AndroidSpeechRecognizerController
    private lateinit var feedbackHelper: KeyboardFeedbackHelper
    private lateinit var otpController: OtpAutoFillController

    private var currentSettings: KeyboardSettings = KeyboardSettings()
    private var currentTheme: KeyboardThemeSpec = KeyboardThemeCatalog.findById(currentSettings.selectedThemeId)
    private var currentLayer: KeyboardLayer = KeyboardLayer.NORMAL
    private var activePanel: ActivePanel = ActivePanel.KEYBOARD
    private var activeDetectedOtp: String? = null
    private var currentEnterSpec: SmartEnterSpec = SmartEnterSpec(
        action = SmartEnterAction.NEWLINE,
        imeActionId = SmartEnterAction.IME_ACTION_NONE,
        customLabel = null,
        shouldSubmitAction = false
    )

    // Phonetic composing & smart typing state
    private val composingBuffer = StringBuilder()
    private val shadowCurrentWord = StringBuilder()
    private var shadowPreviousWord: String = ""
    private var lastShiftTapTime = 0L
    private var lastSpaceTapTime = 0L
    private var activeBanglaConsonant: String? = null
    private var isSuggestionGridExpanded: Boolean = false
    private var currentSuggestions: List<PredictionCandidate> = emptyList()

    // Lazily loaded LiteRT Bengali next-word model; inference/loading always runs off the UI thread.
    private val liteRtLock = Any()
    @Volatile
    private var liteRtEngine: LiteRTSuggestionEngine? = null
    private var liteRtJob: Job? = null
    @Volatile
    private var liteRtCacheKey: String? = null
    @Volatile
    private var liteRtCacheWords: List<String> = emptyList()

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

    // Gboard-style Offline Translate mode & voice translation state
    private var isTranslateModeActive = false
    private val translateInputBuffer = StringBuilder()
    private val translatePhoneticToken = StringBuilder()
    private var translateLastOutput: String = ""
    private var translateLastSourceForOutput: String = ""
    private var translateHasComposing: Boolean = false
    private var translateStatusMessage: String? = null
    private var translateDebounceJob: Job? = null
    private var isTranslateVoiceListening: Boolean = false
    private var translateVoicePartial: String = ""
    private var wasTranslateMicUiListening: Boolean = false
    private var voiceTranslationStatus: String? = null
    private var sequentialFillJob: Job? = null
    private var sequentialFillGeneration: Long = 0L
    @Volatile
    private var isSequentialFillActive: Boolean = false
    @Volatile
    private var sequentialFillPackageName: String? = null

    // View references
    private lateinit var rootLayout: LinearLayout
    private lateinit var keyboardFrameWrapper: FrameLayout
    private lateinit var keyboardCardContainer: LinearLayout
    private lateinit var resizeOverlayView: KeyboardResizeOverlayView
    private lateinit var topUtilityBar: LinearLayout
    private lateinit var utilityIconsScroll: HorizontalScrollView
    private lateinit var suggestionBarContainer: LinearLayout
    private lateinit var suggestionStripScroll: HorizontalScrollView
    private lateinit var suggestionStripRow: LinearLayout
    private lateinit var suggestionExpandBtn: TextView
    private lateinit var suggestionGridOverlay: ScrollView
    private lateinit var suggestionGridContent: LinearLayout
    private lateinit var utilityIconsRow: LinearLayout
    private lateinit var inlineVoiceBar: LinearLayout
    private lateinit var voiceStatusText: TextView
    private lateinit var voiceWaveformView: CompactWaveformView
    private lateinit var voiceProgressBar: ProgressBar
    private lateinit var voiceStopBtn: TextView
    private lateinit var voiceCancelBtn: TextView
    private lateinit var translateBarHolder: KeyboardTranslateViews.TranslateBarHolder
    private var activeImePopup: android.widget.PopupWindow? = null

    private lateinit var bodyContainer: FrameLayout
    private lateinit var keyboardCanvasView: KeyboardCanvasView
    private lateinit var floatingLiftSpacer: View
    private lateinit var navBarSpacer: View
    private lateinit var toolsTopBtn: ImageView
    private lateinit var clipboardTopBtn: ImageView
    private lateinit var translateTopBtn: ImageView
    private lateinit var emojiTopBtn: TextView
    private lateinit var atSymbolTopBtn: TextView
    private lateinit var capsLockTopBtn: TextView
    private lateinit var autoVoiceMicBtn: TextView
    private lateinit var voiceSelectLangBtn: TextView
    private lateinit var settingsTopBtn: TextView

    override fun onCreate() {
        super.onCreate()
        val container = BornoVoiceApplication.container(this)
        currentSettings = container.keyboardPreferences.settings.value
        currentTheme = KeyboardThemeCatalog.findById(currentSettings.selectedThemeId)
        currentLayer = if (currentSettings.allCapsLock) KeyboardLayer.CAPS_LOCK else KeyboardLayer.NORMAL
        feedbackHelper = container.feedbackHelper
        otpController = OtpAutoFillController(
            context = this,
            otpInboxStore = container.otpInboxStore,
            scope = serviceScope
        ) { otpCode, shouldAutoFill ->
            handleDetectedOtp(otpCode, shouldAutoFill)
        }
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

        translateTopBtn = createToolbarDrawableBtn(
            resId = R.drawable.ic_keyboard_translate,
            description = "Offline real-time translate"
        ) { toggleTranslateMode() }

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
                if (isTranslateModeActive) {
                    handleTranslateKeyAction(KeyAction.Text("@"))
                } else {
                    handleTextInput("@")
                }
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

        autoVoiceMicBtn = createVoiceToolbarPill("🎤 Auto", 0xFF0B6E4F.toInt()) {
            onVoiceButtonTapped(VoiceMode.AUTO_DETECT)
        }
        voiceSelectLangBtn = createVoiceToolbarPill("🌐 Lang", 0xFF2B4C7E.toInt()) {
            feedbackHelper.triggerKeyFeedback(currentSettings)
            togglePanel(ActivePanel.VOICE_LANG_PICKER)
        }

        settingsTopBtn = createToolbarIconBtn("⚙️") {
            openAppDestination(MainActivity.DEST_SETTINGS)
        }

        utilityIconsRow.addView(toolsTopBtn)
        utilityIconsRow.addView(clipboardTopBtn)
        utilityIconsRow.addView(translateTopBtn)
        utilityIconsRow.addView(emojiTopBtn)
        utilityIconsRow.addView(atSymbolTopBtn)
        utilityIconsRow.addView(capsLockTopBtn)
        utilityIconsRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        utilityIconsRow.addView(autoVoiceMicBtn)
        utilityIconsRow.addView(voiceSelectLangBtn)
        utilityIconsRow.addView(settingsTopBtn)
        utilityIconsScroll.addView(utilityIconsRow)

        // Real-time Prediction & Suggestion Strip (positioned directly above the top number row)
        suggestionBarContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(4), dp(2), dp(4), dp(3))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(36)
            )
        }
        suggestionStripScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.MATCH_PARENT,
                1f
            )
        }
        suggestionStripRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        suggestionStripScroll.addView(suggestionStripRow)

        suggestionExpandBtn = TextView(this).apply {
            text = "▼"
            contentDescription = "Expand suggestions"
            gravity = Gravity.CENTER
            visibility = View.GONE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(6), dp(2), dp(6), dp(2))
            layoutParams = LinearLayout.LayoutParams(
                dp(36),
                LinearLayout.LayoutParams.MATCH_PARENT
            ).apply {
                marginStart = dp(4)
            }
            setOnClickListener {
                feedbackHelper.triggerKeyFeedback(currentSettings)
                isSuggestionGridExpanded = !isSuggestionGridExpanded
                refreshSuggestionsUI()
            }
        }
        suggestionBarContainer.addView(suggestionStripScroll)
        suggestionBarContainer.addView(suggestionExpandBtn)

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

        translateBarHolder = KeyboardTranslateViews.createTranslateBar(
            context = this,
            onClose = { exitTranslateMode(commitPending = true) },
            onPickSourceLang = {
                feedbackHelper.triggerKeyFeedback(currentSettings)
                togglePanel(ActivePanel.TRANSLATE_SOURCE_PICKER)
            },
            onSwapLangs = {
                feedbackHelper.triggerKeyFeedback(currentSettings)
                val prefs = BornoVoiceApplication.container(this).keyboardPreferences
                prefs.swapTranslateLanguages()
                currentSettings = prefs.settings.value
                if (isTranslateVoiceListening) {
                    startTranslateVoiceListening()
                }
                applyThemeStyling()
                scheduleLiveTranslation()
            },
            onPickTargetLang = {
                feedbackHelper.triggerKeyFeedback(currentSettings)
                togglePanel(ActivePanel.TRANSLATE_TARGET_PICKER)
            },
            onPickScriptStyle = {
                feedbackHelper.triggerKeyFeedback(currentSettings)
                togglePanel(ActivePanel.TRANSLATE_SCRIPT_POPUP)
            },
            onLongPressInput = { anchor ->
                feedbackHelper.triggerKeyFeedback(currentSettings)
                showTranslatePastePopup(anchor)
            },
            onToggleMic = {
                feedbackHelper.triggerKeyFeedback(currentSettings)
                toggleTranslateVoiceInput()
            },
            onClearBuffer = {
                feedbackHelper.triggerKeyFeedback(currentSettings, isDelete = true)
                clearTranslateBuffer(clearHostComposing = true)
            },
            onCommitBuffer = {
                feedbackHelper.triggerKeyFeedback(currentSettings)
                commitTranslateBufferToHost(appendSpace = true)
            }
        )

        topUtilityBar.addView(utilityIconsScroll)
        topUtilityBar.addView(inlineVoiceBar)
        topUtilityBar.addView(translateBarHolder.root)
        keyboardCardContainer.addView(topUtilityBar)
        keyboardCardContainer.addView(suggestionBarContainer)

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
        suggestionGridContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        suggestionGridOverlay = ScrollView(this).apply {
            visibility = View.GONE
            isVerticalScrollBarEnabled = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            addView(suggestionGridContent)
        }
        bodyContainer.addView(keyboardCanvasView)
        bodyContainer.addView(suggestionGridOverlay)
        keyboardCardContainer.addView(bodyContainer)

        // Gboard-style interactive drag-to-resize & drag-to-move overlay
        // covering the entire keyboard (top toolbar, suggestion strip, and all key rows)
        resizeOverlayView = KeyboardResizeOverlayView(this, createResizeOverlayListener()).apply {
            visibility = View.GONE
            elevation = dp(24).toFloat()
            outlineProvider = null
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
            keyboardCanvasView.applyState(currentSettings, currentLayer, activeBanglaConsonant)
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
        if (newSelStart == 0 && newSelEnd == 0 && oldSelStart > 0 && composingBuffer.isEmpty()) {
            shadowCurrentWord.clear()
        }
        if (::suggestionBarContainer.isInitialized) {
            refreshSuggestionsUI()
        }
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        updateSmartEnterSpec(attribute)
        if (isSequentialFillActive) {
            val expectedPkg = sequentialFillPackageName
            val nextPkg = attribute?.packageName
            if (!expectedPkg.isNullOrEmpty() && !nextPkg.isNullOrEmpty() && expectedPkg != nextPkg) {
                cancelSequentialFill()
            } else {
                return
            }
        }
        if (isInputViewShown && ::keyboardCanvasView.isInitialized) {
            val container = BornoVoiceApplication.container(this)
            currentLayer = resolveInitialKeyboardLayer(attribute)
            applyThemeStyling()
            keyboardCanvasView.applyState(currentSettings, currentLayer, activeBanglaConsonant)
            if (::otpController.isInitialized) {
                otpController.onInputViewStarted(attribute, container.clipboardHistory)
            }
            refreshSuggestionsUI()
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val activeInfo = info ?: currentInputEditorInfo
        if (isSequentialFillActive) {
            val expectedPkg = sequentialFillPackageName
            val nextPkg = activeInfo?.packageName
            if (!expectedPkg.isNullOrEmpty() && !nextPkg.isNullOrEmpty() && expectedPkg != nextPkg) {
                cancelSequentialFill()
            } else {
                updateSmartEnterSpec(activeInfo)
                return
            }
        }
        val container = BornoVoiceApplication.container(this)
        container.clipboardHistory.syncSystemClipboard()

        composingBuffer.clear()
        shadowCurrentWord.clear()
        shadowPreviousWord = ""
        activeBanglaConsonant = null
        isSuggestionGridExpanded = false
        actionSuggestionWord = null
        editingSuggestionOriginal = null
        editingSuggestionBuffer.clear()
        activeDetectedOtp = null
        activeVoiceHasComposing = false
        voiceTranslationStatus = null
        if (isTranslateVoiceListening) {
            sessionController.cancel()
        }
        isTranslateVoiceListening = false
        translateVoicePartial = ""
        wasTranslateMicUiListening = false
        translateDebounceJob?.cancel()
        translateInputBuffer.clear()
        translatePhoneticToken.clear()
        translateLastOutput = ""
        translateLastSourceForOutput = ""
        translateHasComposing = false
        translateStatusMessage = null
        isTranslateModeActive = false
        isResizeModeActive = false
        activePanel = ActivePanel.KEYBOARD
        currentSettings = container.keyboardPreferences.settings.value
        currentTheme = KeyboardThemeCatalog.findById(currentSettings.selectedThemeId)
        renderActiveBodyPanel()

        currentLayer = resolveInitialKeyboardLayer(activeInfo)
        updateSmartEnterSpec(activeInfo)
        applyThemeStyling()
        keyboardCanvasView.applyState(currentSettings, currentLayer, activeBanglaConsonant)
        if (::otpController.isInitialized) {
            otpController.onInputViewStarted(activeInfo, container.clipboardHistory)
        }
        refreshSuggestionsUI()
        if (::rootLayout.isInitialized) {
            ViewCompat.requestApplyInsets(rootLayout)
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        activeImePopup?.dismiss()
        activeImePopup = null
        super.onFinishInputView(finishingInput)
        // Focus shifts between split OTP EditText/WebView boxes trigger onFinishInputView()
        // while the keyboard window remains visible. Keep sequential OTP filling alive until
        // it finishes, the keyboard window hides (onWindowHidden), or the app package changes.
        if (isSequentialFillActive) {
            return
        }
        activeDetectedOtp = null
        if (::otpController.isInitialized) {
            otpController.onInputViewFinished()
        }
        if (isTranslateModeActive) {
            exitTranslateMode(commitPending = true)
        }
        commitComposingIfNeeded()
        if (sessionController.state.value is VoiceSessionState.Listening) {
            sessionController.cancel()
        }
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        cancelSequentialFill()
        activeDetectedOtp = null
        if (::otpController.isInitialized) {
            otpController.onInputViewFinished()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cancelSequentialFill()
        if (::otpController.isInitialized) {
            otpController.onDestroy()
        }
        translateDebounceJob?.cancel()
        liteRtJob?.cancel()
        closeLiteRtEngine()
        sessionController.release()
        serviceScope.cancel()
    }

    private fun resolveInitialKeyboardLayer(info: EditorInfo?): KeyboardLayer {
        val inputType = info?.inputType ?: 0
        val autofillHints = if (::otpController.isInitialized) {
            otpController.extractAutofillHints(info)
        } else {
            emptyList()
        }
        val useNumberPad = OtpDetector.shouldUseNumberPad(
            inputType = inputType,
            autofillHints = autofillHints,
            hintText = info?.hintText?.toString(),
            labelText = info?.label?.toString(),
            fieldName = info?.fieldName?.toString()
        )
        return when {
            useNumberPad -> KeyboardLayer.NUMBER_PAD
            currentSettings.allCapsLock -> KeyboardLayer.CAPS_LOCK
            currentSettings.autoCapitalization && shouldAutoCapitalize() -> KeyboardLayer.SHIFT
            else -> KeyboardLayer.NORMAL
        }
    }

    private fun updateSmartEnterSpec(info: EditorInfo?) {
        currentEnterSpec = SmartEnterAction.resolve(
            imeOptions = info?.imeOptions ?: 0,
            inputType = info?.inputType ?: 0,
            actionLabel = info?.actionLabel?.toString(),
            actionId = info?.actionId ?: 0,
            packageName = info?.packageName
        )
        if (::keyboardCanvasView.isInitialized) {
            keyboardCanvasView.setEnterAction(currentEnterSpec)
        }
    }

    private fun isCurrentFieldStrictlyOtp(info: EditorInfo? = currentInputEditorInfo): Boolean {
        if (info == null) return false
        val autofillHints = if (::otpController.isInitialized) {
            otpController.extractAutofillHints(info)
        } else {
            emptyList()
        }
        return OtpDetector.isOtpField(
            inputType = info.inputType,
            autofillHints = autofillHints,
            hintText = info.hintText?.toString(),
            labelText = info.label?.toString(),
            fieldName = info.fieldName?.toString()
        )
    }

    private fun handleDetectedOtp(code: String, shouldAutoFill: Boolean) {
        if (code.isBlank() || isSequentialFillActive) return
        val ic = currentInputConnection
        val verifiedOtpField = isCurrentFieldStrictlyOtp()
        if (shouldAutoFill && verifiedOtpField && ic != null) {
            val before = ic.getTextBeforeCursor(20, 0)?.toString().orEmpty()
            val after = ic.getTextAfterCursor(20, 0)?.toString().orEmpty()
            if (before.isEmpty() && after.isEmpty()) {
                otpController.markOtpConsumed(code)
                activeDetectedOtp = null
                refreshSuggestionsUI()
                commitDigitsSequentially(code, allowBoxAdvance = true) { committedCount ->
                    if (committedCount <= 0) {
                        otpController.markAutoFillAttemptFailed(code)
                        activeDetectedOtp = code
                    } else {
                        feedbackHelper.triggerKeyFeedback(currentSettings)
                    }
                    refreshSuggestionsUI()
                }
                return
            }
        }
        activeDetectedOtp = code
        refreshSuggestionsUI()
    }

    private fun insertDetectedOtp(code: String) {
        if (code.isBlank() || currentInputConnection == null) return
        commitComposingIfNeeded()
        otpController.markOtpConsumed(code)
        activeDetectedOtp = null
        refreshSuggestionsUI()
        commitDigitsSequentially(code, allowBoxAdvance = true) { committedCount ->
            if (committedCount <= 0) {
                otpController.markAutoFillAttemptFailed(code)
                activeDetectedOtp = code
            } else {
                feedbackHelper.triggerKeyFeedback(currentSettings)
            }
            refreshSuggestionsUI()
        }
    }

    private fun isCurrentFieldNumericOrOtp(): Boolean {
        if (currentLayer == KeyboardLayer.NUMBER_PAD) return true
        val info = currentInputEditorInfo ?: return false
        val autofillHints = if (::otpController.isInitialized) {
            otpController.extractAutofillHints(info)
        } else {
            emptyList()
        }
        return OtpDetector.shouldUseNumberPad(
            inputType = info.inputType,
            autofillHints = autofillHints,
            hintText = info.hintText?.toString(),
            labelText = info.label?.toString(),
            fieldName = info.fieldName?.toString()
        )
    }

    private fun pasteFromClipboardPanel(rawText: String) {
        val ic = currentInputConnection ?: return
        commitComposingIfNeeded()
        val multiBoxDigits = OtpDetector.extractMultiBoxDigits(
            text = rawText,
            allowFullSentenceOtp = isCurrentFieldNumericOrOtp()
        )
        if (multiBoxDigits != null) {
            if (multiBoxDigits == activeDetectedOtp) {
                otpController.markOtpConsumed(multiBoxDigits)
                activeDetectedOtp = null
            }
            commitDigitsSequentially(multiBoxDigits) { committedCount ->
                if (committedCount > 0) {
                    feedbackHelper.triggerKeyFeedback(currentSettings)
                }
            }
        } else {
            ic.commitText(rawText, 1)
            feedbackHelper.triggerKeyFeedback(currentSettings)
        }
    }

    private data class OtpFieldSnapshot(
        val connection: InputConnection,
        val fieldId: Int,
        val fieldName: String?,
        val content: String
    )

    private enum class DigitPlacement {
        ACCEPTED_ADVANCED,
        ACCEPTED_GROWING,
        ACCEPTED_SINGLE_VISIBLE,
        ACCEPTED_EMPTY,
        REJECTED,
        COMMIT_FAILED
    }

    /**
     * Inserts a digit/OTP/ID sequence one character at a time so both single-box fields AND
     * multi-box grids (4/6-digit OTPs, 12-digit Aadhaar boxes, paste-blocked web forms)
     * receive every character cleanly across all boxes.
     *
     * Multi-box OTP screens move focus asynchronously after each digit. After committing a digit
     * this routine waits for that focus change (or advances focus itself when a single-character
     * box rejects the next digit) before sending the following character, so digits are neither
     * dropped nor duplicated.
     */
    private fun cancelSequentialFill() {
        sequentialFillGeneration++
        sequentialFillJob?.cancel()
        sequentialFillJob = null
        isSequentialFillActive = false
        sequentialFillPackageName = null
    }

    private fun commitDigitsSequentially(
        sequence: String,
        allowBoxAdvance: Boolean = true,
        onCompleted: (committedCount: Int) -> Unit = {}
    ) {
        if (sequence.isEmpty()) {
            onCompleted(0)
            return
        }
        val generation = ++sequentialFillGeneration
        sequentialFillJob?.cancel()
        isSequentialFillActive = true
        sequentialFillPackageName = currentInputEditorInfo?.packageName
        sequentialFillJob = serviceScope.launch {
            var committedCount = 0
            try {
                committedCount = fillOtpSequence(sequence, allowBoxAdvance)
            } finally {
                if (sequentialFillGeneration == generation) {
                    isSequentialFillActive = false
                    sequentialFillPackageName = null
                    if (serviceScope.isActive) {
                        updateAutoShiftAfterEdit()
                        refreshSuggestionsUI()
                    }
                    onCompleted(committedCount)
                }
            }
        }
    }

    private suspend fun fillOtpSequence(sequence: String, allowBoxAdvance: Boolean): Int {
        var committedCount = 0
        var index = 0

        // Handle content already present in the focused field (user typed a digit first, app
        // pre-filled a box, or a previous attempt left partial text): skip an already-entered
        // prefix instead of duplicating it, or clear stale content before typing the code.
        val firstIc = awaitOtpInputConnection() ?: return 0
        val initialContent = readOtpFieldContent(firstIc).trim()
        if (initialContent.isNotEmpty()) {
            if (initialContent == sequence) {
                return sequence.length
            }
            if (sequence.startsWith(initialContent) && initialContent.all { it.isDigit() }) {
                index = initialContent.length
                committedCount = initialContent.length
                if (allowBoxAdvance && initialContent.length == 1) {
                    // Single-character box already filled: give the app a moment to advance.
                    awaitOtpFieldAdvance(snapshotOtpField(firstIc), OTP_ADVANCE_GRACE_MS)
                }
            } else {
                clearOtpFieldContent(firstIc)
                delay(OTP_POLL_STEP_MS)
            }
        }

        var guard = 0
        val maxSteps = sequence.length * 12 + 12
        while (index < sequence.length && serviceScope.isActive && guard++ < maxSteps) {
            val ic = awaitOtpInputConnection() ?: break
            val ch = sequence[index]
            val snapshot = snapshotOtpField(ic)

            val commitOk = commitSingleCharOrKeyEvent(ic, ch)
            delay(OTP_DIGIT_SETTLE_MS)

            if (!allowBoxAdvance) {
                if (commitOk) committedCount++
                index++
                if (index < sequence.length) delay(16L)
                continue
            }

            // Note: this resolution also runs for the final digit. If an earlier digit left
            // the last focused box full, the final digit is rejected/advanced/retried exactly
            // like every other digit instead of being silently dropped.
            when (resolveDigitPlacement(snapshot, ch, commitOk)) {
                DigitPlacement.ACCEPTED_GROWING -> {
                    if (commitOk) committedCount++
                    index++
                    // Confirmed normal multi-character single OTP box: fill remaining digits immediately.
                    val nowIc = currentInputConnection
                    val remaining = if (index < sequence.length) sequence.substring(index) else ""
                    if (remaining.isNotEmpty() &&
                        nowIc != null &&
                        !isOtpFocusMoved(snapshot, nowIc)
                    ) {
                        val beforeFastFill = readOtpFieldContent(nowIc)
                        if (beforeFastFill.length >= 2 && beforeFastFill.endsWith(ch)) {
                            val fastOk = runCatching { nowIc.commitText(remaining, 1) }
                                .getOrDefault(false)
                            if (fastOk) {
                                delay(OTP_DIGIT_SETTLE_MS)
                                val afterFastFill = readOtpFieldContent(currentInputConnection ?: nowIc)
                                val added = (afterFastFill.length - beforeFastFill.length)
                                    .coerceIn(0, remaining.length)
                                if (added == remaining.length) {
                                    committedCount += added
                                    index = sequence.length
                                } else if (added > 0) {
                                    committedCount += added
                                    index += added
                                }
                            }
                        }
                    }
                }

                DigitPlacement.ACCEPTED_ADVANCED,
                DigitPlacement.ACCEPTED_SINGLE_VISIBLE,
                DigitPlacement.ACCEPTED_EMPTY -> {
                    if (commitOk) committedCount++
                    index++
                }

                DigitPlacement.REJECTED -> {
                    // The focused single-character box is full and has not advanced yet.
                    // First retry with hardware-style key events on the same box, since some
                    // custom OTP widgets only react to key events.
                    val retryIc = currentInputConnection
                    if (retryIc != null &&
                        !isOtpFocusMoved(snapshot, retryIc) &&
                        readOtpFieldContent(retryIc) == snapshot.content
                    ) {
                        if (sendCharKeyCodeEvent(retryIc, ch)) {
                            delay(OTP_DIGIT_SETTLE_MS)
                            val afterKeyOldContent = readOtpFieldContent(retryIc)
                            if (afterKeyOldContent != snapshot.content ||
                                isOtpFocusMoved(snapshot, currentInputConnection)
                            ) {
                                committedCount++
                                index++
                                continue
                            }
                        }
                    }

                    // If the app already advanced to the next box while we were polling,
                    // simply retry the same digit there (keeps the earlier digit intact).
                    val nowIc = currentInputConnection
                    val sharedConnAdvancedToEmptyBox = nowIc != null &&
                        nowIc === snapshot.connection &&
                        snapshot.content.isNotEmpty() &&
                        readOtpFieldContent(nowIc).isEmpty()
                    if (isOtpFocusMoved(snapshot, nowIc) || sharedConnAdvancedToEmptyBox) {
                        continue
                    }

                    // Advance focus manually to the next box and retry this digit there.
                    if (advanceOtpFocus(snapshot)) {
                        delay(OTP_POLL_STEP_MS)
                        continue
                    }

                    // Give a very slow app one last chance to auto-advance before giving up.
                    if (awaitOtpFieldAdvance(snapshot, OTP_ADVANCE_GRACE_MS)) {
                        delay(OTP_POLL_STEP_MS)
                        continue
                    }

                    // Last-resort fallback ONLY for multi-character fields (never dump remaining
                    // digits into a single-character maxLength=1 split box where they get dropped).
                    val remaining = sequence.substring(index)
                    val fallbackIc = currentInputConnection
                    val contentBeforeFallback = readOtpFieldContent(fallbackIc)
                    if (fallbackIc != null &&
                        contentBeforeFallback.length >= 2 &&
                        runCatching { fallbackIc.commitText(remaining, 1) }.getOrDefault(false)
                    ) {
                        delay(OTP_DIGIT_SETTLE_MS)
                        val contentAfterFallback = readOtpFieldContent(currentInputConnection ?: fallbackIc)
                        val added = (contentAfterFallback.length - contentBeforeFallback.length)
                            .coerceIn(0, remaining.length)
                        committedCount += added
                    }
                    break
                }

                DigitPlacement.COMMIT_FAILED -> {
                    // Retry the same digit once after a short pause.
                    delay(OTP_POLL_STEP_MS)
                    val retryIc = awaitOtpInputConnection(120L) ?: break
                    if (commitSingleCharOrKeyEvent(retryIc, ch)) {
                        delay(OTP_DIGIT_SETTLE_MS)
                        committedCount++
                        index++
                    } else {
                        break
                    }
                }
            }
        }
        return committedCount
    }

    /**
     * Polls the focused field right after a digit was committed and classifies what happened:
     * auto-advance to the next box, growth in a multi-character field, visible single-char box
     * awaiting focus advance, or rejection by a full box.
     */
    private suspend fun resolveDigitPlacement(
        snapshot: OtpFieldSnapshot,
        ch: Char,
        commitOk: Boolean
    ): DigitPlacement {
        val deadline = SystemClock.uptimeMillis() + OTP_ADVANCE_GRACE_MS
        var sawSingleVisibleDigit = false

        while (true) {
            val nowIc = currentInputConnection
            val focusMoved = isOtpFocusMoved(snapshot, nowIc)

            if (focusMoved) {
                if (snapshot.content.isEmpty()) return DigitPlacement.ACCEPTED_ADVANCED
                val oldContent = readOtpFieldContent(snapshot.connection)
                if (oldContent.length > snapshot.content.length &&
                    oldContent.startsWith(snapshot.content)
                ) {
                    return DigitPlacement.ACCEPTED_GROWING
                }
                // In shared-connection editors (Flutter/WebView) the digit may have landed in
                // the newly focused box instead.
                if (readOtpFieldContent(nowIc) == ch.toString()) {
                    return DigitPlacement.ACCEPTED_ADVANCED
                }
                return DigitPlacement.REJECTED
            }

            val nowContent = readOtpFieldContent(nowIc)
            if (snapshot.content.isEmpty()) {
                when {
                    nowContent.length >= 2 -> return DigitPlacement.ACCEPTED_GROWING
                    nowContent.length == 1 -> {
                        sawSingleVisibleDigit = true
                    }
                    nowContent.isEmpty() -> {
                        // Either the app already moved focus to the next empty box over a
                        // shared connection, or the commit is still being processed.
                        if (sawSingleVisibleDigit) return DigitPlacement.ACCEPTED_ADVANCED
                        if (SystemClock.uptimeMillis() >= deadline) {
                            return if (commitOk) DigitPlacement.ACCEPTED_EMPTY
                            else DigitPlacement.COMMIT_FAILED
                        }
                    }
                    else -> {
                        return if (nowContent.contains(ch)) DigitPlacement.ACCEPTED_GROWING
                        else DigitPlacement.ACCEPTED_ADVANCED
                    }
                }
            } else {
                when {
                    nowContent.length > snapshot.content.length &&
                        nowContent.startsWith(snapshot.content) ->
                        return DigitPlacement.ACCEPTED_GROWING

                    nowContent == snapshot.content -> {
                        if (SystemClock.uptimeMillis() >= deadline) return DigitPlacement.REJECTED
                    }

                    nowContent == ch.toString() ->
                        return DigitPlacement.ACCEPTED_ADVANCED

                    nowContent.isEmpty() -> {
                        // Shared connection cleared/switched away from the previous box.
                        if (SystemClock.uptimeMillis() >= deadline) return DigitPlacement.REJECTED
                    }

                    else -> {
                        return if (nowContent.contains(ch)) DigitPlacement.ACCEPTED_ADVANCED
                        else DigitPlacement.REJECTED
                    }
                }
            }

            if (SystemClock.uptimeMillis() >= deadline) {
                return when {
                    sawSingleVisibleDigit -> DigitPlacement.ACCEPTED_SINGLE_VISIBLE
                    snapshot.content.isEmpty() && commitOk -> DigitPlacement.ACCEPTED_SINGLE_VISIBLE
                    else -> DigitPlacement.REJECTED
                }
            }
            delay(OTP_POLL_STEP_MS)
        }
    }

    private suspend fun awaitOtpInputConnection(timeoutMs: Long = 240L): InputConnection? {
        currentInputConnection?.let { return it }
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            delay(OTP_POLL_STEP_MS)
            currentInputConnection?.let { return it }
        }
        return currentInputConnection
    }

    private suspend fun awaitOtpFieldAdvance(
        snapshot: OtpFieldSnapshot,
        timeoutMs: Long
    ): Boolean {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (true) {
            val nowIc = currentInputConnection
            if (isOtpFocusMoved(snapshot, nowIc)) return true
            if (readOtpFieldContent(nowIc) != snapshot.content) return true
            if (SystemClock.uptimeMillis() >= deadline) return false
            delay(OTP_POLL_STEP_MS)
        }
    }

    private suspend fun advanceOtpFocus(snapshot: OtpFieldSnapshot): Boolean {
        val oldIc = currentInputConnection ?: snapshot.connection
        val oldContent = readOtpFieldContent(oldIc)
        if (isOtpFocusMoved(snapshot, currentInputConnection) || oldContent != snapshot.content) {
            return true
        }

        // 1. Ask the editor to move to the next field when its IME action is safe (never submit).
        val imeAction = (currentInputEditorInfo?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val canUseNextAction = imeAction == EditorInfo.IME_ACTION_NEXT ||
            imeAction == EditorInfo.IME_ACTION_NONE ||
            imeAction == EditorInfo.IME_ACTION_UNSPECIFIED
        if (canUseNextAction) {
            runCatching { oldIc.performEditorAction(EditorInfo.IME_ACTION_NEXT) }
            if (awaitOtpFocusChange(oldIc, oldContent)) return true
        }

        // 2. Tab key moves focus across most native and Compose OTP box layouts.
        sendNavigationKeyEvent(oldIc, KeyEvent.KEYCODE_TAB)
        if (awaitOtpFocusChange(oldIc, oldContent)) return true

        // 3. D-pad right as a final focus traversal fallback.
        sendNavigationKeyEvent(oldIc, KeyEvent.KEYCODE_DPAD_RIGHT)
        return awaitOtpFocusChange(oldIc, oldContent)
    }

    private suspend fun awaitOtpFocusChange(
        oldIc: InputConnection,
        previousContent: String
    ): Boolean {
        val deadline = SystemClock.uptimeMillis() + OTP_MANUAL_ADVANCE_WAIT_MS
        while (true) {
            val nowIc = currentInputConnection
            if (nowIc != null && nowIc !== oldIc) return true
            if (readOtpFieldContent(nowIc) != previousContent) return true
            if (SystemClock.uptimeMillis() >= deadline) return false
            delay(OTP_POLL_STEP_MS)
        }
    }

    private fun sendNavigationKeyEvent(ic: InputConnection, keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        val downSent = runCatching {
            ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        }.getOrDefault(false)
        val upSent = runCatching {
            ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        }.getOrDefault(false)
        if (!downSent || !upSent) {
            runCatching { sendDownUpKeyEvents(keyCode) }
        }
    }

    private fun snapshotOtpField(ic: InputConnection): OtpFieldSnapshot {
        val info = currentInputEditorInfo
        return OtpFieldSnapshot(
            connection = ic,
            fieldId = info?.fieldId ?: 0,
            fieldName = info?.fieldName?.toString(),
            content = readOtpFieldContent(ic)
        )
    }

    private fun isOtpFocusMoved(snapshot: OtpFieldSnapshot, nowIc: InputConnection?): Boolean {
        if (nowIc == null) return false
        if (nowIc !== snapshot.connection) return true
        val info = currentInputEditorInfo ?: return false
        if (snapshot.fieldId != 0 && info.fieldId != 0 && info.fieldId != snapshot.fieldId) {
            return true
        }
        val nowFieldName = info.fieldName?.toString()
        if (!snapshot.fieldName.isNullOrEmpty() &&
            !nowFieldName.isNullOrEmpty() &&
            snapshot.fieldName != nowFieldName
        ) {
            return true
        }
        return false
    }

    private fun readOtpFieldText(ic: InputConnection?): Pair<String, String> {
        if (ic == null) return "" to ""
        val before = runCatching {
            ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
        }.getOrDefault("")
        val after = runCatching {
            ic.getTextAfterCursor(64, 0)?.toString().orEmpty()
        }.getOrDefault("")
        return before to after
    }

    private fun readOtpFieldContent(ic: InputConnection?): String {
        val (before, after) = readOtpFieldText(ic)
        return before + after
    }

    private fun clearOtpFieldContent(ic: InputConnection) {
        val (before, after) = readOtpFieldText(ic)
        if (before.isNotEmpty()) {
            runCatching { ic.deleteSurroundingText(before.length, 0) }
        }
        if (after.isNotEmpty()) {
            val remainingAfter = readOtpFieldText(ic).second
            if (remainingAfter.isNotEmpty()) {
                runCatching { ic.deleteSurroundingText(0, remainingAfter.length) }
            }
        }
    }

    private fun commitSingleCharOrKeyEvent(ic: InputConnection, ch: Char): Boolean {
        // Strictly commit exact character string first so uppercase/lowercase captcha order is preserved
        val committed = runCatching { ic.commitText(ch.toString(), 1) }.getOrDefault(false)
        if (committed) return true
        return sendCharKeyCodeEvent(ic, ch)
    }

    private fun sendCharKeyCodeEvent(ic: InputConnection, ch: Char): Boolean {
        val keyCode = keyCodeForChar(ch)
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN) return false
        val meta = if (ch.isUpperCase()) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        val now = SystemClock.uptimeMillis()
        val downSent = runCatching {
            ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta))
        }.getOrDefault(false)
        val upSent = runCatching {
            ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, meta))
        }.getOrDefault(false)
        if (downSent && upSent) return true
        if (!downSent && !upSent) {
            return runCatching {
                sendDownUpKeyEvents(keyCode)
                true
            }.getOrDefault(false)
        }
        return downSent
    }

    private fun keyCodeForChar(ch: Char): Int = when (ch) {
        in '0'..'9' -> KeyEvent.KEYCODE_0 + (ch - '0')
        in 'a'..'z' -> KeyEvent.KEYCODE_A + (ch - 'a')
        in 'A'..'Z' -> KeyEvent.KEYCODE_A + (ch - 'A')
        else -> KeyEvent.KEYCODE_UNKNOWN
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
                    keyboardCanvasView.applyState(settings, currentLayer, activeBanglaConsonant)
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
        suggestionBarContainer.setBackgroundColor(currentTheme.toolbarBg.toInt())
        suggestionExpandBtn.setTextColor(currentTheme.keyText.toInt())
        suggestionExpandBtn.background = rounded(
            fill = if (isSuggestionGridExpanded) currentTheme.accent.toInt() else currentTheme.functionalKeyBg.toInt(),
            radiusDp = 8f
        )
        if (isSuggestionGridExpanded) {
            suggestionExpandBtn.setTextColor(contrastText(currentTheme.accent.toInt()))
        }
        suggestionGridOverlay.setBackgroundColor(currentTheme.bgStart.toInt())
        navBarSpacer.setBackgroundColor(if (useTransparentBackdrop) Color.TRANSPARENT else currentTheme.bgEnd.toInt())

        applyKeyboardPlacementAndScaling()

        resizeOverlayView.setAccentColor(currentTheme.accent.toInt())
        resizeOverlayView.setEdgeClearance(
            isFullWidth = currentSettings.effectiveWidthFraction >= 0.995f,
            isDockedBottom = currentSettings.floatingBottomLiftDp <= 0
        )
        val targetOverlayVisibility = if (isResizeModeActive) View.VISIBLE else View.GONE
        if (resizeOverlayView.visibility != targetOverlayVisibility) {
            resizeOverlayView.visibility = targetOverlayVisibility
        }
        if (isResizeModeActive) {
            resizeOverlayView.elevation = dp(24).toFloat()
            resizeOverlayView.bringToFront()
            keyboardFrameWrapper.requestLayout()
            resizeOverlayView.invalidate()
        }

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
        val isVoiceLangActive = activePanel == ActivePanel.VOICE_LANG_PICKER || activePanel == ActivePanel.VOICE_SCRIPT_POPUP

        toolsTopBtn.background = rounded(if (isToolsActive) activeBg else iconBg, 9f)
        toolsTopBtn.setColorFilter(if (isToolsActive) contrastText(activeBg) else currentTheme.keyText.toInt())

        clipboardTopBtn.background = rounded(if (isClipActive) activeBg else iconBg, 9f)
        clipboardTopBtn.setColorFilter(if (isClipActive) contrastText(activeBg) else currentTheme.keyText.toInt())

        translateTopBtn.background = rounded(if (isTranslateModeActive) activeBg else iconBg, 9f)
        translateTopBtn.setColorFilter(if (isTranslateModeActive) contrastText(activeBg) else currentTheme.keyText.toInt())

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

        // Update Voice Target Language pill label (e.g., "🌐 Lang", "🌐 HI", "🌐 HI·Ph")
        val targetLangOpt = TranslationLanguageCatalog.byCode(currentSettings.voiceTargetLanguageCode)
        val langPillLabel = when {
            targetLangOpt.code == TranslationLanguageCatalog.AUTO_CODE -> "🌐 Lang"
            currentSettings.voiceOutputScriptStyle == OutputScriptStyle.ROMANIZED -> "🌐 ${targetLangOpt.shortCode}·Ph"
            else -> "🌐 ${targetLangOpt.shortCode}"
        }
        voiceSelectLangBtn.text = langPillLabel
        voiceSelectLangBtn.background = rounded(
            if (isVoiceLangActive) activeBg else 0xFF2B4C7E.toInt(),
            10f
        )
        voiceSelectLangBtn.setTextColor(if (isVoiceLangActive) contrastText(activeBg) else 0xFFFFFFFF.toInt())

        if (::translateBarHolder.isInitialized) {
            val standardVoiceBusy = !isTranslateVoiceListening &&
                sessionController.state.value !is VoiceSessionState.Idle
            translateBarHolder.root.visibility =
                if (isTranslateModeActive && !standardVoiceBusy) View.VISIBLE else View.GONE
            if (isTranslateModeActive) {
                KeyboardTranslateViews.styleTranslateBar(
                    context = this,
                    holder = translateBarHolder,
                    theme = currentTheme,
                    sourceCode = currentSettings.translateSourceLangCode,
                    targetCode = currentSettings.translateTargetLangCode,
                    scriptStyle = currentSettings.translateOutputScriptStyle,
                    inputBuffer = currentTranslateDisplayBuffer(),
                    statusMessage = translateStatusMessage,
                    isVoiceListening = isTranslateVoiceListening &&
                        sessionController.state.value is VoiceSessionState.Listening,
                )
            }
        }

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

    private fun computeMaxBottomLiftDp(keyboardHeightDp: Int): Int {
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val screenHDp = (resources.displayMetrics.heightPixels / density).toInt()
        val safeTopReserveDp = 96
        return (screenHDp - keyboardHeightDp - safeTopReserveDp)
            .coerceIn(0, KeyboardSettings.MAX_BOTTOM_LIFT_DP)
    }

    private fun computeChromeHeightPx(barHeightPx: Int, suggestionHeightPx: Int): Int {
        val topBarActual = topUtilityBar.height.takeIf { it > 0 } ?: (barHeightPx + dp(9))
        val sugActual = if (suggestionBarContainer.visibility == View.VISIBLE) {
            suggestionBarContainer.height.takeIf { it > 0 } ?: suggestionHeightPx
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
            keyboardCardContainer.elevation = if (isCustomPlaced && !isResizeModeActive) dp(8).toFloat() else 0f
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
        if (suggestionBarContainer.layoutParams.height != suggestionHeightPx) {
            suggestionBarContainer.layoutParams = suggestionBarContainer.layoutParams.apply { height = suggestionHeightPx }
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

        listOf<View>(toolsTopBtn, clipboardTopBtn, translateTopBtn, emojiTopBtn, atSymbolTopBtn, settingsTopBtn).forEach { btn ->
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
        autoVoiceMicBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, voiceTextSp)
        voiceSelectLangBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, voiceTextSp)
        capsLockTopBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, (10.5f * barScale).coerceAtLeast(9f))
    }

    private fun persistCustomResizeBounds() {
        val finalSettings = currentSettings
        val displayW = resources.displayMetrics.widthPixels.coerceAtLeast(dp(320))
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val safeW = finalSettings.effectiveWidthFraction.coerceIn(KeyboardSettings.MIN_WIDTH_FRACTION, 1.0f)
        val maxShiftDp = (((displayW * (1f - safeW)) / 2f) / density).toInt().coerceAtLeast(0)
        val safeOffsetX = finalSettings.floatingOffsetXDp.coerceIn(-maxShiftDp, maxShiftDp)
        val safeLift = finalSettings.floatingBottomLiftDp.coerceIn(0, computeMaxBottomLiftDp(finalSettings.keyboardHeightDp))
        val isCustomPlaced = safeW < 0.995f || safeLift > 0 || safeOffsetX != 0
        BornoVoiceApplication.container(this).keyboardPreferences.updateSettings {
            it.copy(
                keyboardHeightDp = finalSettings.keyboardHeightDp,
                customRowHeightDp = finalSettings.customRowHeightDp,
                customWidthFraction = safeW,
                floatingWidthFraction = safeW,
                floatingOffsetXDp = safeOffsetX,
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
                val maxSafeLiftDp = computeMaxBottomLiftDp(currentHeightDp)
                return KeyboardResizeOverlayView.KeyboardGeometrySnapshot(
                    keyboardHeightDp = currentHeightDp,
                    minHeightDp = KeyboardSettings.MIN_KEYBOARD_HEIGHT_DP,
                    maxHeightDp = maxHeightDp,
                    widthFraction = currentSettings.effectiveWidthFraction,
                    offsetXDp = currentSettings.floatingOffsetXDp,
                    bottomLiftDp = currentSettings.floatingBottomLiftDp.coerceIn(0, maxSafeLiftDp),
                    screenWidthPx = resources.displayMetrics.widthPixels.coerceAtLeast(dp(320)),
                    maxBottomLiftDp = maxSafeLiftDp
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
                val displayW = resources.displayMetrics.widthPixels.coerceAtLeast(dp(320))
                val density = resources.displayMetrics.density.coerceAtLeast(1f)
                val maxShiftDp = (((displayW * (1f - clampedW)) / 2f) / density).toInt().coerceAtLeast(0)
                val clampedX = offsetXDp.coerceIn(-maxShiftDp, maxShiftDp)
                val clampedLift = bottomLiftDp.coerceIn(0, computeMaxBottomLiftDp(clampedHeightDp))
                val isCustomPlaced = clampedW < 0.995f || clampedLift > 0 || clampedX != 0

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
                keyboardCanvasView.applyState(currentSettings, currentLayer, activeBanglaConsonant)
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
                keyboardCanvasView.applyState(currentSettings, currentLayer, activeBanglaConsonant)
                if (isResizeModeActive) {
                    resizeOverlayView.bringToFront()
                    resizeOverlayView.invalidate()
                }
            }

            override fun onDoneRequested() {
                isResizeModeActive = false
                resizeOverlayView.resetOverlayState()
                persistCustomResizeBounds()
                feedbackHelper.triggerKeyFeedback(currentSettings)
                applyThemeStyling()
                keyboardCanvasView.applyState(currentSettings, currentLayer, activeBanglaConsonant)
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

        // When Gboard-style Translate bar is active, route keystrokes into the live translate buffer
        if (isTranslateModeActive && activePanel == ActivePanel.KEYBOARD) {
            if (handleTranslateKeyAction(action)) return
        }

        val ic = currentInputConnection ?: return

        when (action) {
            is KeyAction.Text -> {
                isSuggestionGridExpanded = false
                handleTextInput(action.output)
                val isBanglaDirectTyping = currentSettings.activeLanguage == KeyboardLanguageId.BN_PROBHAT &&
                    currentLayer != KeyboardLayer.NUMBER_PAD &&
                    currentLayer != KeyboardLayer.SYMBOLS_1 &&
                    currentLayer != KeyboardLayer.SYMBOLS_2
                if (isBanglaDirectTyping && KeyboardLayoutProvider.isBanglaConsonant(action.output)) {
                    activeBanglaConsonant = action.output
                    keyboardCanvasView.applyState(currentSettings, currentLayer, activeBanglaConsonant)
                } else if (activeBanglaConsonant != null) {
                    activeBanglaConsonant = null
                    keyboardCanvasView.applyState(currentSettings, currentLayer, null)
                }
            }

            is KeyAction.BanglaMatra -> {
                isSuggestionGridExpanded = false
                if (action.matra.isNotEmpty()) {
                    ic.beginBatchEdit()
                    try {
                        val before = ic.getTextBeforeCursor(action.consonant.length, 0)?.toString().orEmpty()
                        if (before == action.consonant) {
                            ic.deleteSurroundingText(action.consonant.length, 0)
                            ic.commitText("${action.consonant}${action.matra}", 1)
                        } else {
                            ic.commitText(action.matra, 1)
                        }
                        ic.finishComposingText()
                    } finally {
                        ic.endBatchEdit()
                    }
                    shadowCurrentWord.append(action.matra)
                }
                activeBanglaConsonant = null
                keyboardCanvasView.applyState(currentSettings, currentLayer, null)
                refreshSuggestionsUI()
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
                isSuggestionGridExpanded = false
                if (activeBanglaConsonant != null) {
                    activeBanglaConsonant = null
                    keyboardCanvasView.applyState(currentSettings, currentLayer, null)
                }
                if (composingBuffer.isNotEmpty()) {
                    composingBuffer.deleteCharAt(composingBuffer.length - 1)
                    if (composingBuffer.isEmpty()) {
                        ic.commitText("", 1)
                    } else {
                        ic.setComposingText(composingBuffer.toString(), 1)
                    }
                } else {
                    performSmartBackspace(ic)
                }
                updateAutoShiftAfterEdit()
                refreshSuggestionsUI()
            }

            KeyAction.Space -> {
                isSuggestionGridExpanded = false
                if (activeBanglaConsonant != null) {
                    activeBanglaConsonant = null
                    keyboardCanvasView.applyState(currentSettings, currentLayer, null)
                }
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
                isSuggestionGridExpanded = false
                if (activeBanglaConsonant != null) {
                    activeBanglaConsonant = null
                    keyboardCanvasView.applyState(currentSettings, currentLayer, null)
                }
                if (composingBuffer.isNotEmpty()) {
                    commitComposingIfNeeded()
                } else {
                    learnWordBeforeCursor()
                }
                if (shadowCurrentWord.isNotEmpty()) {
                    shadowPreviousWord = shadowCurrentWord.toString()
                    shadowCurrentWord.clear()
                }
                updateSmartEnterSpec(currentInputEditorInfo)
                performSmartEnter(ic, currentInputEditorInfo)
                updateAutoShiftAfterEdit()
                refreshSuggestionsUI()
            }

            KeyAction.ToggleSymbols -> {
                isSuggestionGridExpanded = false
                activeBanglaConsonant = null
                commitComposingIfNeeded()
                currentLayer = if (
                    currentLayer == KeyboardLayer.NUMBER_PAD ||
                    currentLayer == KeyboardLayer.SYMBOLS_1 ||
                    currentLayer == KeyboardLayer.SYMBOLS_2
                ) {
                    if (currentSettings.allCapsLock) KeyboardLayer.CAPS_LOCK else KeyboardLayer.NORMAL
                } else {
                    KeyboardLayer.SYMBOLS_1
                }
                applyThemeStyling()
                keyboardCanvasView.applyState(currentSettings, currentLayer, null)
            }

            KeyAction.ToggleSymbolsAlt -> {
                isSuggestionGridExpanded = false
                activeBanglaConsonant = null
                currentLayer = when (currentLayer) {
                    KeyboardLayer.SYMBOLS_2 -> KeyboardLayer.SYMBOLS_1
                    KeyboardLayer.NUMBER_PAD -> KeyboardLayer.SYMBOLS_2
                    else -> KeyboardLayer.SYMBOLS_2
                }
                keyboardCanvasView.applyState(currentSettings, currentLayer, null)
            }

            KeyAction.Globe -> {
                isSuggestionGridExpanded = false
                activeBanglaConsonant = null
                commitComposingIfNeeded()
                val next = BornoVoiceApplication.container(this)
                    .keyboardPreferences.cycleNextLanguage(forward = true)
                currentSettings = currentSettings.copy(activeLanguage = next)
                currentLayer = if (currentSettings.allCapsLock) KeyboardLayer.CAPS_LOCK else KeyboardLayer.NORMAL
                applyThemeStyling()
                keyboardCanvasView.applyState(currentSettings, currentLayer, null)
                refreshSuggestionsUI()
            }

            KeyAction.Emoji -> {
                isSuggestionGridExpanded = false
                activeBanglaConsonant = null
                commitComposingIfNeeded()
                togglePanel(ActivePanel.EMOJI)
            }
        }
    }

    /**
     * Reliable Backspace handler across Chrome/WebViews, split OTP boxes, password/number fields,
     * terminals, and standard EditTexts:
     * - If selected text exists, deletes it cleanly (`KEYCODE_DEL` on raw-key targets, or
     *   `commitText("", 1)` with `KEYCODE_DEL` fallback on standard editors).
     * - For WebView/browser inputs, password fields, `TYPE_CLASS_NUMBER`/`TYPE_CLASS_PHONE`,
     *   OTP fields, and terminals/`TYPE_NULL`: ALWAYS dispatches hardware `KEYCODE_DEL` events
     *   via `sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)` (with `ic.sendKeyEvent` fallback).
     * - For standard text fields: verifies whether `deleteSurroundingText(1, 0)` actually deleted
     *   the character; if it returned `false` or left text/cursor unchanged, immediately dispatches
     *   raw `KeyEvent(ACTION_DOWN, KEYCODE_DEL)` + `KeyEvent(ACTION_UP, KEYCODE_DEL)`.
     */
    private fun performSmartBackspace(ic: android.view.inputmethod.InputConnection) {
        val info = currentInputEditorInfo
        val isOtpOrNumeric = isCurrentFieldStrictlyOtp(info) ||
            currentLayer == KeyboardLayer.NUMBER_PAD ||
            isCurrentFieldNumericOrOtp()
        val alwaysUseRawDelete = SmartBackspacePolicy.shouldAlwaysUseRawDeleteKey(
            inputType = info?.inputType ?: 0,
            packageName = info?.packageName,
            isOtpField = isOtpOrNumeric
        )

        val selected = runCatching { ic.getSelectedText(0) }.getOrNull()
        if (!selected.isNullOrEmpty()) {
            if (alwaysUseRawDelete) {
                dispatchBackspaceKeyEvents(ic)
            } else {
                val cleared = runCatching { ic.commitText("", 1) }.getOrDefault(false)
                if (!cleared) {
                    dispatchBackspaceKeyEvents(ic)
                }
            }
            shadowCurrentWord.clear()
            return
        }

        if (alwaysUseRawDelete) {
            dispatchBackspaceKeyEvents(ic)
        } else {
            val before = runCatching { ic.getTextBeforeCursor(256, 0)?.toString() }.getOrNull()
            if (before.isNullOrEmpty()) {
                dispatchBackspaceKeyEvents(ic)
            } else {
                val extractedBefore = runCatching {
                    ic.getExtractedText(ExtractedTextRequest(), 0)
                }.getOrNull()
                val deleted = runCatching { ic.deleteSurroundingText(1, 0) }.getOrDefault(false)
                val textChanged = if (!deleted) {
                    false
                } else if (extractedBefore != null) {
                    val extractedAfter = runCatching {
                        ic.getExtractedText(ExtractedTextRequest(), 0)
                    }.getOrNull()
                    extractedAfter == null ||
                        extractedAfter.text.length != extractedBefore.text.length ||
                        extractedAfter.selectionStart != extractedBefore.selectionStart
                } else {
                    val after = runCatching { ic.getTextBeforeCursor(256, 0)?.toString() }.getOrNull()
                    after == null || after != before || before.length >= 256
                }
                if (!textChanged) {
                    dispatchRawKeyEvent(ic, KeyEvent.KEYCODE_DEL)
                }
            }
        }

        if (shadowCurrentWord.isNotEmpty()) {
            shadowCurrentWord.deleteCharAt(shadowCurrentWord.length - 1)
        }
    }

    /**
     * Primary Backspace key-event dispatcher using `InputMethodService.sendDownUpKeyEvents`
     * with direct `InputConnection.sendKeyEvent(ACTION_DOWN/ACTION_UP)` fallback.
     */
    private fun dispatchBackspaceKeyEvents(ic: android.view.inputmethod.InputConnection) {
        val sentViaService = runCatching {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            true
        }.getOrDefault(false)
        if (!sentViaService) {
            dispatchRawKeyEvent(ic, KeyEvent.KEYCODE_DEL)
        }
    }

    /**
     * Reliable Enter handler across Termux/SSH terminals, WebViews, single-line forms, and chat apps:
     * - Calls `performEditorAction(actionId)` when an explicit IME action is requested without
     *   `IME_FLAG_NO_ENTER_ACTION`
     * - Otherwise sends raw `KeyEvent.KEYCODE_ENTER` (`ACTION_DOWN` + `ACTION_UP`) directly via
     *   `InputConnection.sendKeyEvent(...)` so terminal emulators (e.g. Termux) execute commands
     *   like `exit`, falling back to `commitText("\n", 1)` only if a non-terminal editor rejects key events
     */
    private fun performSmartEnter(
        ic: android.view.inputmethod.InputConnection,
        info: EditorInfo?
    ) {
        val isTerminalOrNull = SmartEnterAction.isTerminalPackage(info?.packageName) ||
            (info?.inputType ?: 0) == SmartEnterAction.TYPE_NULL
        if (currentEnterSpec.shouldSubmitAction && !isTerminalOrNull) {
            val actionHandled = runCatching {
                ic.performEditorAction(currentEnterSpec.imeActionId)
            }.getOrDefault(false)
            if (!actionHandled) {
                val defaultHandled = runCatching { sendDefaultEditorAction(true) }.getOrDefault(false)
                if (!defaultHandled) {
                    dispatchRawKeyEvent(ic, KeyEvent.KEYCODE_ENTER)
                }
            }
            return
        }

        val sentRaw = dispatchRawKeyEvent(ic, KeyEvent.KEYCODE_ENTER)
        if (!sentRaw && !isTerminalOrNull) {
            runCatching { ic.commitText("\n", 1) }
        }
    }

    private fun dispatchRawKeyEvent(
        ic: android.view.inputmethod.InputConnection,
        keyCode: Int
    ): Boolean {
        val downTime = android.os.SystemClock.uptimeMillis()
        val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        val downOk = runCatching {
            ic.sendKeyEvent(
                KeyEvent(
                    downTime,
                    downTime,
                    KeyEvent.ACTION_DOWN,
                    keyCode,
                    0,
                    0,
                    android.view.KeyCharacterMap.VIRTUAL_KEYBOARD,
                    0,
                    flags
                )
            )
        }.getOrDefault(false)
        val upOk = runCatching {
            ic.sendKeyEvent(
                KeyEvent(
                    downTime,
                    android.os.SystemClock.uptimeMillis(),
                    KeyEvent.ACTION_UP,
                    keyCode,
                    0,
                    0,
                    android.view.KeyCharacterMap.VIRTUAL_KEYBOARD,
                    0,
                    flags
                )
            )
        }.getOrDefault(false)
        if (downOk && upOk) return true
        return runCatching {
            sendDownUpKeyEvents(keyCode)
            true
        }.getOrDefault(false)
    }

    override fun onBackspaceWordSwipe() {
        if (editingSuggestionOriginal != null) {
            editingSuggestionBuffer.clear()
            refreshSuggestionsUI()
            return
        }
        if (isTranslateModeActive && activePanel == ActivePanel.KEYBOARD) {
            if (translatePhoneticToken.isNotEmpty()) {
                translatePhoneticToken.clear()
            } else {
                var idx = translateInputBuffer.length - 1
                while (idx >= 0 && translateInputBuffer[idx].isWhitespace()) idx--
                while (idx >= 0 && !translateInputBuffer[idx].isWhitespace()) idx--
                translateInputBuffer.setLength((idx + 1).coerceAtLeast(0))
            }
            feedbackHelper.triggerKeyFeedback(currentSettings, isDelete = true)
            refreshTranslateBarUi()
            scheduleLiveTranslation()
            return
        }
        val ic = currentInputConnection ?: return
        if (composingBuffer.isNotEmpty()) {
            composingBuffer.clear()
            ic.commitText("", 1)
            refreshSuggestionsUI()
            return
        }
        val info = currentInputEditorInfo
        val alwaysUseRawDelete = SmartBackspacePolicy.shouldAlwaysUseRawDeleteKey(
            inputType = info?.inputType ?: 0,
            packageName = info?.packageName,
            isOtpField = isCurrentFieldStrictlyOtp(info) ||
                currentLayer == KeyboardLayer.NUMBER_PAD ||
                isCurrentFieldNumericOrOtp()
        )
        val before = ic.getTextBeforeCursor(48, 0)?.toString().orEmpty()
        if (before.isEmpty()) {
            if (!alwaysUseRawDelete && shadowCurrentWord.isNotEmpty()) {
                val deleted = runCatching {
                    ic.deleteSurroundingText(shadowCurrentWord.length, 0)
                }.getOrDefault(false)
                if (!deleted) {
                    dispatchBackspaceKeyEvents(ic)
                }
                shadowCurrentWord.clear()
            } else {
                dispatchBackspaceKeyEvents(ic)
                shadowCurrentWord.clear()
            }
            feedbackHelper.triggerKeyFeedback(currentSettings, isDelete = true)
            refreshSuggestionsUI()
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
            if (alwaysUseRawDelete) {
                repeat(deleteCount.coerceAtMost(24)) {
                    dispatchBackspaceKeyEvents(ic)
                }
            } else {
                val deleted = runCatching { ic.deleteSurroundingText(deleteCount, 0) }.getOrDefault(false)
                val after = runCatching { ic.getTextBeforeCursor(48, 0)?.toString().orEmpty() }.getOrDefault(before)
                if (!deleted || after == before) {
                    repeat(deleteCount.coerceAtMost(24)) {
                        dispatchBackspaceKeyEvents(ic)
                    }
                }
            }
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
        activeImePopup?.dismiss()
        activeImePopup = null
        isSuggestionGridExpanded = false
        activeBanglaConsonant = null
        commitComposingIfNeeded()
        val prefs = BornoVoiceApplication.container(this).keyboardPreferences
        val next = prefs.cycleNextLanguage(forward = forward)
        currentSettings = prefs.settings.value.copy(activeLanguage = next)
        currentLayer = if (currentSettings.allCapsLock) KeyboardLayer.CAPS_LOCK else KeyboardLayer.NORMAL
        applyThemeStyling()
        keyboardCanvasView.applyState(currentSettings, currentLayer, null)
        refreshSuggestionsUI()
    }

    override fun onSpacebarLongPress() {
        val prefs = BornoVoiceApplication.container(this).keyboardPreferences
        val enabled = prefs.settings.value.enabledLanguages.ifEmpty {
            listOf(currentSettings.activeLanguage)
        }
        activeImePopup?.dismiss()
        activeImePopup = KeyboardTranslateViews.showSpacebarLanguagePopup(
            anchor = keyboardCanvasView,
            context = this,
            theme = currentTheme,
            enabledLanguages = enabled,
            activeLanguage = currentSettings.activeLanguage,
            onSelect = { chosen ->
                activeImePopup = null
                feedbackHelper.triggerKeyFeedback(currentSettings)
                isSuggestionGridExpanded = false
                activeBanglaConsonant = null
                commitComposingIfNeeded()
                prefs.setActiveLanguage(chosen)
                currentSettings = prefs.settings.value
                currentLayer = if (currentSettings.allCapsLock) KeyboardLayer.CAPS_LOCK else KeyboardLayer.NORMAL
                applyThemeStyling()
                keyboardCanvasView.applyState(currentSettings, currentLayer, null)
                refreshSuggestionsUI()
            }
        )
    }

    private fun readLatestClipboardText(): String? {
        val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        val systemText = runCatching {
            val clip = cm?.primaryClip
            if (clip != null && clip.itemCount > 0) {
                clip.getItemAt(0).coerceToText(this)?.toString()
            } else {
                null
            }
        }.getOrNull()
        if (!systemText.isNullOrEmpty()) return systemText
        return BornoVoiceApplication.container(this).clipboardHistory.items.value.firstOrNull()?.text
    }

    private fun showTranslatePastePopup(anchor: View) {
        val clipText = readLatestClipboardText()
        activeImePopup?.dismiss()
        activeImePopup = KeyboardTranslateViews.showPastePopup(
            anchor = anchor,
            context = this,
            theme = currentTheme,
            clipPreview = clipText,
            onPaste = {
                activeImePopup = null
                val textToPaste = clipText ?: return@showPastePopup
                if (isTranslateVoiceListening) {
                    stopTranslateVoiceIfActive(flushPartial = true)
                }
                flushTranslatePhoneticToken()
                translateInputBuffer.append(textToPaste)
                if (activeBanglaConsonant != null) {
                    activeBanglaConsonant = null
                    if (::keyboardCanvasView.isInitialized) {
                        keyboardCanvasView.applyState(currentSettings, currentLayer, null)
                    }
                }
                refreshTranslateBarUi()
                scheduleLiveTranslation(immediate = true)
            }
        )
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
            is KeyAction.BanglaMatra -> {
                if (action.matra.isNotEmpty()) {
                    editingSuggestionBuffer.append(action.matra)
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
            currentLayer != KeyboardLayer.NUMBER_PAD &&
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
        isSuggestionGridExpanded = false
        if (activeBanglaConsonant != null) {
            activeBanglaConsonant = null
            keyboardCanvasView.applyState(currentSettings, currentLayer, null)
        }
        if (::suggestionGridOverlay.isInitialized) {
            suggestionGridOverlay.visibility = View.GONE
        }

        val info = currentInputEditorInfo
        val isTerminalOrNull = SmartEnterAction.isTerminalPackage(info?.packageName) ||
            (info?.inputType ?: 0) == android.text.InputType.TYPE_NULL

        val (extractedWord, _) = extractWordContextBeforeCursor()
        val hasComposing = composingBuffer.isNotEmpty()
        val composingText = if (hasComposing) composingBuffer.toString() else ""
        val partialWord = if (hasComposing) composingText else extractedWord.ifEmpty { shadowCurrentWord.toString() }
        val caseMode = resolveActiveSuggestionCaseMode(partialWord)
        val word = if (hasComposing && rawWord == partialWord) {
            rawWord
        } else {
            TextPredictionEngine.applyDynamicCase(rawWord, caseMode)
        }

        // Read surrounding text BEFORE starting the batch edit so we never trigger a
        // mid-mutation IPC flush in editors like the Gemini chat bar or Compose fields.
        val textBeforePartial = if (!hasComposing && partialWord.isNotEmpty()) {
            runCatching { ic.getTextBeforeCursor(partialWord.length, 0)?.toString() }.getOrNull()
        } else {
            null
        }
        val charBeforeEmpty = if (!hasComposing && partialWord.isEmpty()) {
            runCatching { ic.getTextBeforeCursor(1, 0)?.toString() }.getOrNull()
        } else {
            null
        }

        val replacePlan = SmartSuggestionReplacer.plan(
            word = word,
            hasComposing = hasComposing,
            composingText = composingText,
            extractedWord = extractedWord,
            shadowWord = shadowCurrentWord.toString(),
            textBeforePartial = textBeforePartial,
            charBeforeEmpty = charBeforeEmpty,
            isTerminalOrNull = isTerminalOrNull,
            appendSpace = true,
        )

        val multiBoxDigits = if (isCurrentFieldNumericOrOtp()) {
            OtpDetector.extractMultiBoxDigits(word, allowFullSentenceOtp = false)
        } else {
            null
        }
        if (multiBoxDigits != null) {
            ic.beginBatchEdit()
            try {
                if (replacePlan.replaceViaComposing) {
                    composingBuffer.clear()
                    ic.setComposingText("", 1)
                    ic.finishComposingText()
                } else if (replacePlan.deleteLength > 0) {
                    if (hasComposing) {
                        composingBuffer.clear()
                        ic.finishComposingText()
                    }
                    deleteExactCharsBeforeCursor(
                        ic = ic,
                        count = replacePlan.deleteLength,
                        useRawDeleteKeys = replacePlan.useRawDeleteKeys,
                    )
                    ic.finishComposingText()
                }
            } finally {
                ic.endBatchEdit()
            }
            shadowPreviousWord = cleanTokenForBigram(word)
            shadowCurrentWord.clear()
            learnWord(rawWord)
            BornoVoiceApplication.container(this).dataBackupManager.triggerSuggestionSaveAsync()
            commitDigitsSequentially(multiBoxDigits)
            return
        }

        ic.beginBatchEdit()
        try {
            if (replacePlan.replaceViaComposing) {
                composingBuffer.clear()
                ic.commitText(replacePlan.commitText, 1)
            } else {
                if (hasComposing) {
                    composingBuffer.clear()
                    ic.finishComposingText()
                }
                if (replacePlan.deleteLength > 0) {
                    deleteExactCharsBeforeCursor(
                        ic = ic,
                        count = replacePlan.deleteLength,
                        useRawDeleteKeys = replacePlan.useRawDeleteKeys,
                    )
                }
                ic.commitText(replacePlan.commitText, 1)
            }
            ic.finishComposingText()
        } finally {
            ic.endBatchEdit()
        }

        // Reset internal word buffers and refresh suggestion bar without any delete/clear event
        composingBuffer.clear()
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

    private fun deleteExactCharsBeforeCursor(
        ic: android.view.inputmethod.InputConnection,
        count: Int,
        useRawDeleteKeys: Boolean,
    ) {
        if (count <= 0) return
        if (useRawDeleteKeys) {
            repeat(count) { dispatchBackspaceKeyEvents(ic) }
            return
        }
        val deleted = runCatching { ic.deleteSurroundingText(count, 0) }.getOrDefault(false)
        if (!deleted) {
            repeat(count) { dispatchRawKeyEvent(ic, KeyEvent.KEYCODE_DEL) }
        }
    }

    /** Lazily loads the bundled LiteRT model once, off the main thread, and keeps it for the IME lifetime. */
    @Synchronized
    private fun ensureLiteRtEngine(): LiteRTSuggestionEngine? {
        if (!serviceScope.isActive) return null
        liteRtEngine?.let { return it }
        return runCatching {
            LiteRTSuggestionEngine.createBundled(assets).also { liteRtEngine = it }
        }.onFailure { error ->
            Log.w("VoiceKeyboardIME", "Could not load bundled LiteRT next-word model", error)
        }.getOrNull()
    }

    @Synchronized
    private fun closeLiteRtEngine() {
        liteRtEngine?.close()
        liteRtEngine = null
        liteRtCacheKey = null
        liteRtCacheWords = emptyList()
    }

    private fun isBanglaSuggestionContext(previousWord: String): Boolean {
        val active = currentSettings.activeLanguage
        return active == KeyboardLanguageId.BN_PROBHAT ||
            active == KeyboardLanguageId.BN_AVRO ||
            previousWord.any { it in '\u0980'..'\u09FF' }
    }

    /**
     * Blends offline LiteRT Bengali next-word predictions into the standard suggestion list when
     * the user is about to type a new word. The model is loaded and executed on a background
     * thread, cached per context, and never replaces the existing trie/dictionary fallback.
     */
    private fun candidatesWithLiteRt(
        base: List<PredictionCandidate>,
        currentWord: String,
        previousWord: String,
        blockedWords: Set<String>,
        caseMode: SuggestionCaseMode,
        maxResults: Int
    ): List<PredictionCandidate> {
        if (currentWord.isNotEmpty() || composingBuffer.isNotEmpty() || !isBanglaSuggestionContext(previousWord)) {
            return base
        }
        val rawBefore = runCatching {
            currentInputConnection?.getTextBeforeCursor(LITE_RT_CONTEXT_CHARS, 0)?.toString().orEmpty()
        }.getOrDefault("")
        val contextText = if (rawBefore.isNotEmpty() && !isMaskedOrRestrictedText(rawBefore)) {
            rawBefore
        } else {
            previousWord
        }.trim().takeLast(LITE_RT_CONTEXT_CHARS)
        if (contextText.isEmpty() || isMaskedOrRestrictedText(contextText)) return base

        val predicted = if (liteRtCacheKey == contextText) {
            liteRtCacheWords
        } else {
            if (liteRtJob?.isActive != true) {
                liteRtJob = serviceScope.launch(Dispatchers.Default) {
                    val engine = ensureLiteRtEngine() ?: return@launch
                    val words = runCatching {
                        engine.predict(contextText, topK = (maxResults * 3).coerceAtLeast(8))
                            .map { it.word }
                            .filter { word -> word.any { ch -> ch in '\u0980'..'\u09FF' } }
                    }.getOrDefault(emptyList())
                    if (!isActive || !serviceScope.isActive) return@launch
                    synchronized(liteRtLock) {
                        liteRtCacheKey = contextText
                        liteRtCacheWords = words
                    }
                    withContext(Dispatchers.Main.immediate) {
                        if (serviceScope.isActive && ::suggestionBarContainer.isInitialized) {
                            refreshSuggestionsUI()
                        }
                    }
                }
            }
            emptyList()
        }
        if (predicted.isEmpty()) return base

        val merged = LinkedHashMap<String, PredictionCandidate>()
        for (word in predicted) {
            if (merged.size >= maxResults) break
            if (word in blockedWords) continue
            val styled = TextPredictionEngine.applyDynamicCase(word, caseMode)
            merged.putIfAbsent(styled, PredictionCandidate(text = styled, isNextWord = true))
        }
        for (candidate in base) {
            if (merged.size >= maxResults) break
            merged.putIfAbsent(candidate.text, candidate)
        }
        return merged.values.take(maxResults)
    }

    private fun refreshSuggestionsUI() {
        if (!::suggestionBarContainer.isInitialized) return
        val voiceBusy = sessionController.state.value !is VoiceSessionState.Idle
        val detectedOtp = activeDetectedOtp
        val container = BornoVoiceApplication.container(this)
        val numericOrOtpContext = isCurrentFieldNumericOrOtp()
        val clipPasteDigits = if (numericOrOtpContext) {
            container.clipboardHistory.items.value.firstOrNull()?.text?.let { rawClip ->
                OtpDetector.extractMultiBoxDigits(rawClip, allowFullSentenceOtp = true)
            }?.takeIf { it != detectedOtp }
        } else {
            null
        }
        // Universal compatibility: never hide suggestions based on EditorInfo.inputType
        val shouldShow = !voiceBusy &&
            !isTranslateModeActive &&
            activePanel == ActivePanel.KEYBOARD &&
            (currentSettings.showSuggestionStrip ||
                composingBuffer.isNotEmpty() ||
                actionSuggestionWord != null ||
                editingSuggestionOriginal != null ||
                detectedOtp != null ||
                clipPasteDigits != null)

        if (!shouldShow) {
            isSuggestionGridExpanded = false
            suggestionBarContainer.visibility = View.GONE
            if (::suggestionGridOverlay.isInitialized) {
                suggestionGridOverlay.visibility = View.GONE
            }
            return
        }

        // Mode A: Inline Edit Suggestion Bar
        val editingOriginal = editingSuggestionOriginal
        if (editingOriginal != null) {
            isSuggestionGridExpanded = false
            if (::suggestionGridOverlay.isInitialized) suggestionGridOverlay.visibility = View.GONE
            suggestionExpandBtn.visibility = View.GONE
            renderInlineSuggestionEditBar()
            return
        }

        // Mode B: Inline Action Bar (Edit / Delete) after long-pressing a suggestion
        val actionWord = actionSuggestionWord
        if (actionWord != null) {
            isSuggestionGridExpanded = false
            if (::suggestionGridOverlay.isInitialized) suggestionGridOverlay.visibility = View.GONE
            suggestionExpandBtn.visibility = View.GONE
            renderInlineSuggestionActionBar(actionWord)
            return
        }

        // Mode C: Standard Real-time Suggestion Chips + Gboard-style expandable Bangla phonetic strip
        val (currentWord, previousWord) = extractWordContextBeforeCursor()
        val dictStore = container.userDictionary
        val savedSnippets = container.clipboardHistory.items.value.map { it.text }
        val activeCaseMode = resolveActiveSuggestionCaseMode(currentWord)
        val isBanglaPhoneticComposing = currentSettings.activeLanguage == KeyboardLanguageId.BN_AVRO &&
            composingBuffer.isNotEmpty()
        val actionChipCount = (if (detectedOtp != null) 1 else 0) +
            (if (clipPasteDigits != null) 1 else 0)
        val maxResults = if (isBanglaPhoneticComposing || isSuggestionGridExpanded) {
            16
        } else {
            (4 - actionChipCount).coerceAtLeast(2)
        }
        val baseCandidates = TextPredictionEngine.predict(
            currentWord = currentWord,
            previousWord = previousWord,
            language = currentSettings.activeLanguage,
            customDictionary = dictStore.words.value,
            blockedWords = dictStore.deletedWords.value,
            savedSnippets = savedSnippets,
            caseMode = activeCaseMode,
            maxResults = maxResults
        )
        val candidates = candidatesWithLiteRt(
            base = baseCandidates,
            currentWord = currentWord,
            previousWord = previousWord,
            blockedWords = dictStore.deletedWords.value,
            caseMode = activeCaseMode,
            maxResults = maxResults
        )
        currentSuggestions = candidates

        if (candidates.isEmpty() &&
            detectedOtp == null &&
            clipPasteDigits == null
        ) {
            isSuggestionGridExpanded = false
            suggestionBarContainer.visibility = View.GONE
            if (::suggestionGridOverlay.isInitialized) {
                suggestionGridOverlay.visibility = View.GONE
            }
            return
        }

        val useScrollableChips = candidates.size > 4 || isBanglaPhoneticComposing
        val canExpand = candidates.size > 4 || isSuggestionGridExpanded
        suggestionExpandBtn.visibility = if (canExpand) View.VISIBLE else View.GONE
        suggestionExpandBtn.text = if (isSuggestionGridExpanded) "▲" else "▼"
        suggestionExpandBtn.contentDescription = if (isSuggestionGridExpanded) {
            "Collapse suggestions"
        } else {
            "Expand suggestions"
        }
        suggestionExpandBtn.background = rounded(
            fill = if (isSuggestionGridExpanded) currentTheme.accent.toInt() else currentTheme.functionalKeyBg.toInt(),
            radiusDp = 8f
        )
        suggestionExpandBtn.setTextColor(
            if (isSuggestionGridExpanded) contrastText(currentTheme.accent.toInt()) else currentTheme.keyText.toInt()
        )

        suggestionStripRow.layoutParams = FrameLayout.LayoutParams(
            if (useScrollableChips) FrameLayout.LayoutParams.WRAP_CONTENT else FrameLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.MATCH_PARENT
        )

        suggestionStripRow.removeAllViews()
        if (detectedOtp != null) {
            val accentBg = currentTheme.accent.toInt()
            val accentFg = contrastText(accentBg)
            val otpChip = TextView(this).apply {
                text = "OTP: $detectedOtp"
                contentDescription = "Auto-fill OTP $detectedOtp"
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(accentFg)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(12), dp(4), dp(12), dp(4))
                background = rounded(fill = accentBg, radiusDp = 8f, stroke = null)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT
                ).apply {
                    marginStart = dp(2)
                    marginEnd = dp(4)
                }
                setOnClickListener { insertDetectedOtp(detectedOtp) }
            }
            suggestionStripRow.addView(otpChip)
        }
        if (clipPasteDigits != null) {
            val pasteBg = if (detectedOtp == null) {
                currentTheme.accent.toInt()
            } else {
                currentTheme.functionalKeyBg.toInt()
            }
            val pasteFg = if (detectedOtp == null) {
                contrastText(pasteBg)
            } else {
                currentTheme.keyText.toInt()
            }
            val clipChip = TextView(this).apply {
                text = "Paste: $clipPasteDigits"
                contentDescription = "Paste $clipPasteDigits"
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(pasteFg)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(12), dp(4), dp(12), dp(4))
                background = rounded(
                    fill = pasteBg,
                    radiusDp = 8f,
                    stroke = if (detectedOtp == null) null else currentTheme.accent.toInt()
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT
                ).apply {
                    marginStart = dp(2)
                    marginEnd = dp(4)
                }
                setOnClickListener { pasteFromClipboardPanel(clipPasteDigits) }
            }
            suggestionStripRow.addView(clipChip)
        }
        candidates.forEachIndexed { index, cand ->
            val isHighlighted = detectedOtp == null && if (isBanglaPhoneticComposing) {
                cand.isAutoCorrection
            } else {
                index == 0 && (cand.isAutoCorrection || composingBuffer.isNotEmpty())
            }
            val chipBg = if (isHighlighted) currentTheme.accent.toInt() else currentTheme.keyBg.toInt()
            val chipFg = if (isHighlighted) contrastText(chipBg) else currentTheme.keyText.toInt()
            val chip = TextView(this).apply {
                text = cand.text
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                minWidth = if (useScrollableChips) dp(54) else 0
                setTextColor(chipFg)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = if (isHighlighted) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setPadding(dp(10), dp(4), dp(10), dp(4))
                background = rounded(
                    fill = chipBg,
                    radiusDp = 8f,
                    stroke = if (isHighlighted) null else currentTheme.keyBorder.toInt()
                )
                layoutParams = if (useScrollableChips) {
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.MATCH_PARENT
                    ).apply {
                        marginStart = dp(2)
                        marginEnd = dp(2)
                    }
                } else {
                    LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        1f
                    ).apply {
                        marginStart = dp(2)
                        marginEnd = dp(2)
                    }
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
        suggestionStripScroll.scrollTo(0, 0)
        suggestionBarContainer.visibility = View.VISIBLE

        if (isSuggestionGridExpanded && candidates.isNotEmpty()) {
            renderSuggestionGridOverlay(candidates, isBanglaPhoneticComposing)
        } else if (::suggestionGridOverlay.isInitialized) {
            suggestionGridOverlay.visibility = View.GONE
        }
    }

    private fun renderSuggestionGridOverlay(
        candidates: List<PredictionCandidate>,
        isBanglaPhoneticComposing: Boolean
    ) {
        if (!::suggestionGridOverlay.isInitialized || !::suggestionGridContent.isInitialized) return
        val overlayH = keyboardCanvasView.height.takeIf { it > dp(100) } ?: dp(220)
        suggestionGridOverlay.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            overlayH
        )
        suggestionGridOverlay.setBackgroundColor(currentTheme.bgStart.toInt())
        suggestionGridContent.removeAllViews()

        val columns = 3
        candidates.chunked(columns).forEach { rowItems ->
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(44)
                ).apply {
                    bottomMargin = dp(6)
                }
            }
            rowItems.forEach { cand ->
                val isPrimary = isBanglaPhoneticComposing && cand.isAutoCorrection
                val bg = if (isPrimary) currentTheme.accent.toInt() else currentTheme.keyBg.toInt()
                val fg = if (isPrimary) contrastText(bg) else currentTheme.keyText.toInt()
                val cell = TextView(this).apply {
                    text = cand.text
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(fg)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    typeface = if (isPrimary) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    setPadding(dp(8), dp(6), dp(8), dp(6))
                    background = rounded(
                        fill = bg,
                        radiusDp = 10f,
                        stroke = if (isPrimary) null else currentTheme.keyBorder.toInt()
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        1f
                    ).apply {
                        marginStart = dp(3)
                        marginEnd = dp(3)
                    }
                    setOnClickListener { applySuggestionCandidate(cand.text) }
                }
                rowLayout.addView(cell)
            }
            repeat(columns - rowItems.size) {
                rowLayout.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                })
            }
            suggestionGridContent.addView(rowLayout)
        }
        suggestionGridOverlay.scrollTo(0, 0)
        suggestionGridOverlay.visibility = View.VISIBLE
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
        suggestionBarContainer.visibility = View.VISIBLE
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
        suggestionBarContainer.visibility = View.VISIBLE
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
            currentLayer == KeyboardLayer.NUMBER_PAD ||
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

        if (isTranslateVoiceListening) {
            flushTranslateVoicePartialToBuffer()
            isTranslateVoiceListening = false
            wasTranslateMicUiListening = false
            sessionController.cancel()
        }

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
        voiceTranslationStatus = null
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
                    val previewText = if (
                        currentSettings.voiceTargetLanguageCode == TranslationLanguageCatalog.AUTO_CODE &&
                        currentSettings.voiceOutputScriptStyle == OutputScriptStyle.ROMANIZED
                    ) {
                        TransliterationEngine.toPhoneticRomanized(partial)
                    } else {
                        partial
                    }
                    ic.setComposingText(spacer + previewText, 1)
                    activeVoiceHasComposing = true
                }
            },
            onSegmentResult = { result ->
                serviceScope.launch {
                    val targetCode = if (isTranslateModeActive) {
                        currentSettings.translateTargetLangCode
                    } else {
                        currentSettings.voiceTargetLanguageCode
                    }
                    val scriptStyle = if (isTranslateModeActive) {
                        currentSettings.translateOutputScriptStyle
                    } else {
                        currentSettings.voiceOutputScriptStyle
                    }
                    val finalText = if (
                        targetCode != TranslationLanguageCatalog.AUTO_CODE ||
                        scriptStyle == OutputScriptStyle.ROMANIZED
                    ) {
                        val outcome = container.translationEngine.translate(
                            text = result.formattedText,
                            sourceCode = TranslationLanguageCatalog.AUTO_CODE,
                            targetCode = targetCode,
                            scriptStyle = scriptStyle,
                            onStatus = { status ->
                                serviceScope.launch {
                                    voiceTranslationStatus = status
                                    if (::voiceStatusText.isInitialized) {
                                        voiceStatusText.text = status
                                    }
                                }
                            }
                        )
                        voiceTranslationStatus = null
                        outcome.translatedText.ifBlank { result.formattedText }
                    } else {
                        result.formattedText
                    }

                    val ic = currentInputConnection
                    if (ic != null) {
                        val before = if (!activeVoiceHasComposing) {
                            ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
                        } else {
                            ""
                        }
                        val spacer = if (!activeVoiceHasComposing && before.isNotEmpty() && !before.last().isWhitespace()) " " else ""
                        ic.commitText("$spacer$finalText ", 1)
                        activeVoiceHasComposing = false
                    }
                    val settings = container.settingsRepository.currentSettings()
                    if (settings.autoCopyToClipboard) {
                        ClipboardHelper.copyText(this@VoiceKeyboardIME, "BornoVoice", finalText)
                        container.clipboardHistory.addClip(finalText)
                    }
                }
            },
            onError = { msg ->
                if (activeVoiceHasComposing) {
                    currentInputConnection?.finishComposingText()
                    activeVoiceHasComposing = false
                }
                voiceTranslationStatus = null
                showInlineVoiceError(msg)
            }
        )
    }

    private fun stopAndCommitVoice() {
        sessionController.stopListening()
    }

    private fun showInlineVoiceError(message: String) {
        utilityIconsScroll.visibility = View.GONE
        isSuggestionGridExpanded = false
        suggestionBarContainer.visibility = View.GONE
        if (::suggestionGridOverlay.isInitialized) suggestionGridOverlay.visibility = View.GONE
        if (::translateBarHolder.isInitialized) {
            translateBarHolder.root.visibility = View.GONE
        }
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
                val hadTranslateVoice = isTranslateVoiceListening || wasTranslateMicUiListening
                isTranslateVoiceListening = false
                wasTranslateMicUiListening = false
                inlineVoiceBar.visibility = View.GONE
                utilityIconsScroll.visibility = View.VISIBLE
                if (::translateBarHolder.isInitialized) {
                    translateBarHolder.root.visibility = if (isTranslateModeActive) View.VISIBLE else View.GONE
                }
                if (hadTranslateVoice) {
                    refreshTranslateBarUi()
                }
                refreshSuggestionsUI()
            }

            is VoiceSessionState.Listening -> {
                if (isTranslateVoiceListening && isTranslateModeActive) {
                    inlineVoiceBar.visibility = View.GONE
                    utilityIconsScroll.visibility = View.VISIBLE
                    if (::translateBarHolder.isInitialized) {
                        translateBarHolder.root.visibility = View.VISIBLE
                        if (!wasTranslateMicUiListening) {
                            wasTranslateMicUiListening = true
                            refreshTranslateBarUi()
                        } else if (translateStatusMessage.isNullOrBlank()) {
                            val srcOpt = TranslationLanguageCatalog.byCode(currentSettings.translateSourceLangCode)
                            translateBarHolder.statusText.visibility = View.VISIBLE
                            translateBarHolder.statusText.text = String.format(
                                "● Listening (%s) %.1fs · Tap ■ to stop",
                                srcOpt.shortCode,
                                state.elapsedMs / 1000.0
                            )
                        }
                    }
                    return
                }

                wasTranslateMicUiListening = false
                utilityIconsScroll.visibility = View.GONE
                isSuggestionGridExpanded = false
                suggestionBarContainer.visibility = View.GONE
                if (::suggestionGridOverlay.isInitialized) suggestionGridOverlay.visibility = View.GONE
                if (::translateBarHolder.isInitialized) {
                    translateBarHolder.root.visibility = View.GONE
                }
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
                val targetOpt = TranslationLanguageCatalog.byCode(currentSettings.voiceTargetLanguageCode)
                val badge = when {
                    voiceTranslationStatus != null -> voiceTranslationStatus!!
                    targetOpt.code == TranslationLanguageCatalog.AUTO_CODE ->
                        String.format("Auto %.1fs", state.elapsedMs / 1000.0)
                    currentSettings.voiceOutputScriptStyle == OutputScriptStyle.ROMANIZED ->
                        String.format("→ %s %.1fs", targetOpt.romanizedLabel, state.elapsedMs / 1000.0)
                    else ->
                        String.format("→ %s %.1fs", targetOpt.shortCode, state.elapsedMs / 1000.0)
                }
                voiceWaveformView.setBarColor(0xFF34D399.toInt())
                voiceWaveformView.updateLevels(state.waveformBars)
                voiceStatusText.setTextColor(currentTheme.keyText.toInt())
                voiceStatusText.text = badge
            }

            is VoiceSessionState.Processing -> {
                if (isTranslateVoiceListening && isTranslateModeActive) {
                    inlineVoiceBar.visibility = View.GONE
                    utilityIconsScroll.visibility = View.VISIBLE
                    if (::translateBarHolder.isInitialized) {
                        translateBarHolder.root.visibility = View.VISIBLE
                        translateBarHolder.statusText.visibility = View.VISIBLE
                        translateBarHolder.statusText.text = "Translating speech…"
                    }
                    return
                }

                utilityIconsScroll.visibility = View.GONE
                isSuggestionGridExpanded = false
                suggestionBarContainer.visibility = View.GONE
                if (::suggestionGridOverlay.isInitialized) suggestionGridOverlay.visibility = View.GONE
                if (::translateBarHolder.isInitialized) {
                    translateBarHolder.root.visibility = View.GONE
                }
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
                voiceStatusText.text = voiceTranslationStatus ?: "Translating speech…"
            }

            is VoiceSessionState.Error -> {
                if (isTranslateVoiceListening) {
                    isTranslateVoiceListening = false
                    translateVoicePartial = ""
                    wasTranslateMicUiListening = false
                    if (isTranslateModeActive) {
                        inlineVoiceBar.visibility = View.GONE
                        utilityIconsScroll.visibility = View.VISIBLE
                        translateStatusMessage = state.message
                        refreshTranslateBarUi()
                        return
                    }
                }
                showInlineVoiceError(state.message)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Gboard-Style On-Device Offline Real-Time Translation Mode
    // -------------------------------------------------------------------------

    private fun toggleTranslateMode() {
        if (isTranslateModeActive) {
            exitTranslateMode(commitPending = true)
        } else {
            commitComposingIfNeeded()
            isTranslateModeActive = true
            isResizeModeActive = false
            activePanel = ActivePanel.KEYBOARD
            isTranslateVoiceListening = false
            translateVoicePartial = ""
            wasTranslateMicUiListening = false
            translateInputBuffer.clear()
            translatePhoneticToken.clear()
            translateLastOutput = ""
            translateLastSourceForOutput = ""
            translateHasComposing = false
            translateStatusMessage = "Offline ML Kit · Type or tap mic to translate"
            applyThemeStyling()
            renderActiveBodyPanel()
            refreshSuggestionsUI()
        }
    }

    private fun toggleTranslateVoiceInput() {
        if (!isTranslateModeActive) return
        if (!sessionController.hasRecordPermission()) {
            translateStatusMessage = "Mic permission needed · Tap ⚙️"
            refreshTranslateBarUi()
            return
        }

        if (isTranslateVoiceListening && sessionController.state.value is VoiceSessionState.Listening) {
            sessionController.stopListening()
        } else {
            if (sessionController.state.value !is VoiceSessionState.Idle) {
                sessionController.cancel()
            }
            sessionController.clearError()
            startTranslateVoiceListening()
        }
    }

    private fun startTranslateVoiceListening() {
        val container = BornoVoiceApplication.container(this)
        val speechConfig = TranslationLanguageCatalog.resolveSpeechSource(currentSettings.translateSourceLangCode)

        if (sessionController.state.value !is VoiceSessionState.Idle) {
            sessionController.cancel()
        }
        flushTranslateVoicePartialToBuffer()
        translateVoicePartial = ""
        translateStatusMessage = null
        isTranslateVoiceListening = true
        wasTranslateMicUiListening = true
        refreshTranslateBarUi()

        val started = sessionController.startContinuousListening(
            mode = speechConfig.voiceMode,
            settingsProvider = { container.settingsRepository.currentSettings() },
            overrideLocaleTag = speechConfig.overrideLocaleTag,
            onPartialResult = { partial ->
                if (!isTranslateModeActive || !isTranslateVoiceListening) return@startContinuousListening
                translateVoicePartial = partial.trim()
                refreshTranslateBarUi()
                if (translateVoicePartial.isNotEmpty()) {
                    scheduleLiveTranslation()
                }
            },
            onSegmentResult = { result ->
                if (!isTranslateModeActive) return@startContinuousListening
                val spoken = result.formattedText.trim()
                translateVoicePartial = ""
                if (spoken.isNotEmpty()) {
                    flushTranslatePhoneticToken()
                    if (translateInputBuffer.isNotEmpty() && !translateInputBuffer.last().isWhitespace()) {
                        translateInputBuffer.append(' ')
                    }
                    translateInputBuffer.append(spoken)
                    refreshTranslateBarUi()
                    scheduleLiveTranslation(immediate = true)
                } else {
                    refreshTranslateBarUi()
                }
            },
            onError = { msg ->
                isTranslateVoiceListening = false
                translateVoicePartial = ""
                wasTranslateMicUiListening = false
                translateStatusMessage = msg
                refreshTranslateBarUi()
            }
        )
        if (!started) {
            isTranslateVoiceListening = false
            wasTranslateMicUiListening = false
            refreshTranslateBarUi()
        }
    }

    private fun flushTranslateVoicePartialToBuffer() {
        val partial = translateVoicePartial.trim()
        translateVoicePartial = ""
        if (partial.isNotEmpty()) {
            flushTranslatePhoneticToken()
            if (translateInputBuffer.isNotEmpty() && !translateInputBuffer.last().isWhitespace()) {
                translateInputBuffer.append(' ')
            }
            translateInputBuffer.append(partial)
        }
    }

    private fun stopTranslateVoiceIfActive(flushPartial: Boolean) {
        if (!isTranslateVoiceListening && sessionController.state.value is VoiceSessionState.Idle) return
        if (flushPartial) {
            flushTranslateVoicePartialToBuffer()
        } else {
            translateVoicePartial = ""
        }
        isTranslateVoiceListening = false
        wasTranslateMicUiListening = false
        if (sessionController.state.value !is VoiceSessionState.Idle) {
            sessionController.cancel()
        }
    }

    private fun exitTranslateMode(commitPending: Boolean) {
        translateDebounceJob?.cancel()
        if (commitPending) {
            commitTranslateBufferToHost(appendSpace = false)
        } else {
            stopTranslateVoiceIfActive(flushPartial = false)
            clearTranslateBuffer(clearHostComposing = true)
        }
        isTranslateModeActive = false
        activeBanglaConsonant = null
        translateStatusMessage = null
        if (activePanel == ActivePanel.TRANSLATE_SOURCE_PICKER ||
            activePanel == ActivePanel.TRANSLATE_TARGET_PICKER ||
            activePanel == ActivePanel.TRANSLATE_SCRIPT_POPUP
        ) {
            activePanel = ActivePanel.KEYBOARD
        }
        if (::rootLayout.isInitialized) {
            applyThemeStyling()
            renderActiveBodyPanel()
            refreshSuggestionsUI()
        }
    }

    private fun currentTranslateDisplayBuffer(): String {
        val base = if (translatePhoneticToken.isEmpty()) {
            translateInputBuffer.toString()
        } else {
            val converted = PhoneticEngine.primaryConversion(
                translatePhoneticToken.toString(),
                currentSettings.activeLanguage
            )
            translateInputBuffer.toString() + converted
        }
        if (translateVoicePartial.isEmpty()) return base
        val spacer = if (base.isNotEmpty() && !base.last().isWhitespace()) " " else ""
        return base + spacer + translateVoicePartial
    }

    private fun flushTranslatePhoneticToken() {
        if (translatePhoneticToken.isNotEmpty()) {
            val converted = PhoneticEngine.primaryConversion(
                translatePhoneticToken.toString(),
                currentSettings.activeLanguage
            )
            translateInputBuffer.append(converted)
            translatePhoneticToken.clear()
        }
    }

    private fun handleTranslateKeyAction(action: KeyAction): Boolean {
        return when (action) {
            is KeyAction.Text -> {
                if (isTranslateVoiceListening) {
                    stopTranslateVoiceIfActive(flushPartial = true)
                }
                val out = action.output
                if (currentSettings.activeLanguage.isPhonetic && out.length == 1 && out[0].isLetter()) {
                    translatePhoneticToken.append(out)
                } else {
                    flushTranslatePhoneticToken()
                    translateInputBuffer.append(out)
                }
                val shiftReleased = currentLayer == KeyboardLayer.SHIFT
                if (shiftReleased) {
                    currentLayer = KeyboardLayer.NORMAL
                }
                val isBanglaDirectTyping = currentSettings.activeLanguage == KeyboardLanguageId.BN_PROBHAT &&
                    currentLayer != KeyboardLayer.NUMBER_PAD &&
                    currentLayer != KeyboardLayer.SYMBOLS_1 &&
                    currentLayer != KeyboardLayer.SYMBOLS_2
                val nextConsonant = if (isBanglaDirectTyping && KeyboardLayoutProvider.isBanglaConsonant(out)) {
                    out
                } else {
                    null
                }
                val shouldRedrawKeyboard = shiftReleased || nextConsonant != activeBanglaConsonant
                activeBanglaConsonant = nextConsonant
                if (shouldRedrawKeyboard && ::keyboardCanvasView.isInitialized) {
                    keyboardCanvasView.applyState(currentSettings, currentLayer, activeBanglaConsonant)
                }
                refreshTranslateBarUi()
                scheduleLiveTranslation()
                true
            }
            is KeyAction.BanglaMatra -> {
                if (isTranslateVoiceListening) {
                    stopTranslateVoiceIfActive(flushPartial = true)
                }
                if (action.matra.isNotEmpty()) {
                    translateInputBuffer.append(action.matra)
                }
                activeBanglaConsonant = null
                keyboardCanvasView.applyState(currentSettings, currentLayer, null)
                refreshTranslateBarUi()
                scheduleLiveTranslation()
                true
            }
            KeyAction.Space -> {
                if (isTranslateVoiceListening) {
                    stopTranslateVoiceIfActive(flushPartial = true)
                }
                flushTranslatePhoneticToken()
                translateInputBuffer.append(' ')
                if (activeBanglaConsonant != null) {
                    activeBanglaConsonant = null
                    keyboardCanvasView.applyState(currentSettings, currentLayer, null)
                }
                refreshTranslateBarUi()
                scheduleLiveTranslation()
                true
            }
            KeyAction.Backspace -> {
                if (isTranslateVoiceListening) {
                    stopTranslateVoiceIfActive(flushPartial = true)
                }
                if (activeBanglaConsonant != null) {
                    activeBanglaConsonant = null
                    keyboardCanvasView.applyState(currentSettings, currentLayer, null)
                }
                if (translatePhoneticToken.isNotEmpty()) {
                    translatePhoneticToken.deleteCharAt(translatePhoneticToken.length - 1)
                } else if (translateInputBuffer.isNotEmpty()) {
                    translateInputBuffer.deleteCharAt(translateInputBuffer.length - 1)
                } else {
                    // Forward backspace cleanly to host app (including Chrome/WebView/OTP boxes)
                    currentInputConnection?.let { performSmartBackspace(it) }
                    return true
                }
                refreshTranslateBarUi()
                scheduleLiveTranslation()
                true
            }
            KeyAction.Enter -> {
                stopTranslateVoiceIfActive(flushPartial = true)
                flushTranslatePhoneticToken()
                if (activeBanglaConsonant != null) {
                    activeBanglaConsonant = null
                    keyboardCanvasView.applyState(currentSettings, currentLayer, null)
                }
                val textNow = translateInputBuffer.toString().trim()
                if (textNow.isEmpty()) {
                    return false
                }
                commitTranslateBufferToHost(appendSpace = true)
                true
            }
            KeyAction.Shift,
            KeyAction.ToggleSymbols,
            KeyAction.ToggleSymbolsAlt,
            KeyAction.Globe -> false
            KeyAction.Emoji -> {
                flushTranslatePhoneticToken()
                activeBanglaConsonant = null
                togglePanel(ActivePanel.EMOJI)
                true
            }
        }
    }

    private fun clearTranslateBuffer(clearHostComposing: Boolean) {
        translateDebounceJob?.cancel()
        stopTranslateVoiceIfActive(flushPartial = false)
        translateInputBuffer.clear()
        translatePhoneticToken.clear()
        translateVoicePartial = ""
        translateLastOutput = ""
        translateLastSourceForOutput = ""
        translateStatusMessage = null
        if (activeBanglaConsonant != null) {
            activeBanglaConsonant = null
            if (::keyboardCanvasView.isInitialized) {
                keyboardCanvasView.applyState(currentSettings, currentLayer, null)
            }
        }
        if (clearHostComposing && translateHasComposing) {
            currentInputConnection?.setComposingText("", 1)
            currentInputConnection?.finishComposingText()
            translateHasComposing = false
        }
        refreshTranslateBarUi()
    }

    private fun commitTranslateBufferToHost(appendSpace: Boolean) {
        if (isTranslateVoiceListening) {
            val hadPartial = translateVoicePartial.isNotBlank()
            stopTranslateVoiceIfActive(flushPartial = true)
            if (hadPartial) {
                translateLastOutput = ""
                translateLastSourceForOutput = ""
            }
        }
        flushTranslatePhoneticToken()
        val raw = translateInputBuffer.toString().trim()
        if (raw.isEmpty()) {
            clearTranslateBuffer(clearHostComposing = true)
            return
        }
        val ic = currentInputConnection
        val readyOutput = translateLastOutput.trim()
        if (readyOutput.isNotEmpty() && translateLastSourceForOutput == raw) {
            val suffix = if (appendSpace) " " else ""
            ic?.commitText(readyOutput + suffix, 1)
            translateHasComposing = false
            translateInputBuffer.clear()
            translatePhoneticToken.clear()
            translateVoicePartial = ""
            translateLastOutput = ""
            translateLastSourceForOutput = ""
            translateStatusMessage = "Committed"
            if (activeBanglaConsonant != null) {
                activeBanglaConsonant = null
                if (::keyboardCanvasView.isInitialized) {
                    keyboardCanvasView.applyState(currentSettings, currentLayer, null)
                }
            }
            refreshTranslateBarUi()
            return
        }

        // If user tapped Confirm/Enter before debounce finished, translate immediately and commit
        val container = BornoVoiceApplication.container(this)
        translateDebounceJob?.cancel()
        translateDebounceJob = serviceScope.launch {
            val outcome = container.translationEngine.translate(
                text = raw,
                sourceCode = currentSettings.translateSourceLangCode,
                targetCode = currentSettings.translateTargetLangCode,
                scriptStyle = currentSettings.translateOutputScriptStyle,
                onStatus = { status ->
                    serviceScope.launch {
                        translateStatusMessage = status
                        refreshTranslateBarUi()
                    }
                }
            )
            val suffix = if (appendSpace) " " else ""
            val output = outcome.translatedText.ifBlank { raw }
            currentInputConnection?.commitText(output + suffix, 1)
            translateHasComposing = false
            translateInputBuffer.clear()
            translatePhoneticToken.clear()
            translateVoicePartial = ""
            translateLastOutput = ""
            translateLastSourceForOutput = ""
            translateStatusMessage = outcome.errorMessage
            if (activeBanglaConsonant != null) {
                activeBanglaConsonant = null
                if (::keyboardCanvasView.isInitialized) {
                    keyboardCanvasView.applyState(currentSettings, currentLayer, null)
                }
            }
            refreshTranslateBarUi()
        }
    }

    private fun scheduleLiveTranslation(immediate: Boolean = false) {
        translateDebounceJob?.cancel()
        val sourceText = currentTranslateDisplayBuffer().trim()
        if (sourceText.isEmpty()) {
            translateLastOutput = ""
            translateLastSourceForOutput = ""
            translateStatusMessage = null
            if (translateHasComposing) {
                currentInputConnection?.setComposingText("", 1)
                currentInputConnection?.finishComposingText()
                translateHasComposing = false
            }
            refreshTranslateBarUi()
            return
        }

        val container = BornoVoiceApplication.container(this)
        translateDebounceJob = serviceScope.launch {
            if (!immediate) {
                delay(220L)
            }
            val outcome = container.translationEngine.translate(
                text = sourceText,
                sourceCode = currentSettings.translateSourceLangCode,
                targetCode = currentSettings.translateTargetLangCode,
                scriptStyle = currentSettings.translateOutputScriptStyle,
                onStatus = { status ->
                    serviceScope.launch {
                        translateStatusMessage = status
                        refreshTranslateBarUi()
                    }
                }
            )
            if (!isTranslateModeActive) return@launch
            translateLastOutput = outcome.translatedText
            translateLastSourceForOutput = sourceText
            val detected = TranslationLanguageCatalog.byCode(outcome.detectedSourceCode)
            val target = TranslationLanguageCatalog.byCode(outcome.targetCode)
            val scriptTag = if (outcome.appliedStyle == OutputScriptStyle.ROMANIZED) {
                " (${target.romanizedLabel})"
            } else {
                ""
            }
            translateStatusMessage = outcome.errorMessage
                ?: "${detected.shortCode} → ${target.shortCode}$scriptTag"
            refreshTranslateBarUi()

            val ic = currentInputConnection
            if (ic != null && outcome.translatedText.isNotEmpty()) {
                ic.setComposingText(outcome.translatedText, 1)
                translateHasComposing = true
            }
        }
    }

    private fun refreshTranslateBarUi() {
        if (!::translateBarHolder.isInitialized || !isTranslateModeActive) return
        KeyboardTranslateViews.styleTranslateBar(
            context = this,
            holder = translateBarHolder,
            theme = currentTheme,
            sourceCode = currentSettings.translateSourceLangCode,
            targetCode = currentSettings.translateTargetLangCode,
            scriptStyle = currentSettings.translateOutputScriptStyle,
            inputBuffer = currentTranslateDisplayBuffer(),
            statusMessage = translateStatusMessage,
            isVoiceListening = isTranslateVoiceListening &&
                sessionController.state.value is VoiceSessionState.Listening,
        )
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
        refreshSuggestionsUI()

        if (activePanel == ActivePanel.KEYBOARD) {
            // Keep keyboardCanvasView attached if already showing so long-press Backspace repeat
            // is NOT interrupted when focus jumps between split OTP boxes (onStartInputView).
            if (bodyContainer.childCount != 2 ||
                bodyContainer.getChildAt(0) !== keyboardCanvasView ||
                bodyContainer.getChildAt(1) !== suggestionGridOverlay
            ) {
                bodyContainer.removeAllViews()
                bodyContainer.addView(keyboardCanvasView)
                bodyContainer.addView(suggestionGridOverlay)
            }
            keyboardCanvasView.applyState(currentSettings, currentLayer, activeBanglaConsonant)
            return
        }

        bodyContainer.removeAllViews()
        when (activePanel) {
            ActivePanel.KEYBOARD -> Unit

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
                        resizeOverlayView.resetOverlayState()
                        activePanel = ActivePanel.KEYBOARD
                        renderActiveBodyPanel()
                        applyThemeStyling()
                        resizeOverlayView.bringToFront()
                        resizeOverlayView.invalidate()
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
                        pasteFromClipboardPanel(item.text)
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

            ActivePanel.VOICE_LANG_PICKER -> {
                val panel = KeyboardTranslateViews.buildLanguagePickerPanel(
                    context = this,
                    theme = currentTheme,
                    title = "Voice Output Language",
                    subtitle = "Speak any language — output automatically translates offline",
                    options = TranslationLanguageCatalog.voiceTargetOptions,
                    selectedCode = currentSettings.voiceTargetLanguageCode,
                    onSelect = { opt ->
                        feedbackHelper.triggerKeyFeedback(currentSettings)
                        container.keyboardPreferences.setVoiceTargetLanguage(opt.code)
                        currentSettings = container.keyboardPreferences.settings.value
                        if (opt.code == TranslationLanguageCatalog.AUTO_CODE) {
                            activePanel = ActivePanel.KEYBOARD
                        } else {
                            // Immediately show Native vs. Phonetic/English script popup
                            activePanel = ActivePanel.VOICE_SCRIPT_POPUP
                        }
                        applyThemeStyling()
                        renderActiveBodyPanel()
                    },
                    onClose = {
                        activePanel = ActivePanel.KEYBOARD
                        applyThemeStyling()
                        renderActiveBodyPanel()
                    }
                )
                bodyContainer.addView(panel)
            }

            ActivePanel.VOICE_SCRIPT_POPUP -> {
                val lang = TranslationLanguageCatalog.byCode(currentSettings.voiceTargetLanguageCode)
                val panel = KeyboardTranslateViews.buildScriptStylePopupPanel(
                    context = this,
                    theme = currentTheme,
                    language = lang,
                    currentStyle = currentSettings.voiceOutputScriptStyle,
                    contextHint = "Choose how voice typing writes ${lang.displayName}:",
                    onSelectStyle = { style ->
                        feedbackHelper.triggerKeyFeedback(currentSettings)
                        container.keyboardPreferences.setVoiceOutputScriptStyle(style)
                        currentSettings = container.keyboardPreferences.settings.value
                        activePanel = ActivePanel.KEYBOARD
                        applyThemeStyling()
                        renderActiveBodyPanel()
                    },
                    onBackToLanguages = {
                        activePanel = ActivePanel.VOICE_LANG_PICKER
                        renderActiveBodyPanel()
                    },
                    onClose = {
                        activePanel = ActivePanel.KEYBOARD
                        applyThemeStyling()
                        renderActiveBodyPanel()
                    }
                )
                bodyContainer.addView(panel)
            }

            ActivePanel.TRANSLATE_SOURCE_PICKER -> {
                val panel = KeyboardTranslateViews.buildLanguagePickerPanel(
                    context = this,
                    theme = currentTheme,
                    title = "Translate From",
                    subtitle = "Auto Detect identifies your language automatically",
                    options = TranslationLanguageCatalog.translateSourceOptions,
                    selectedCode = currentSettings.translateSourceLangCode,
                    onSelect = { opt ->
                        feedbackHelper.triggerKeyFeedback(currentSettings)
                        container.keyboardPreferences.setTranslateSourceLanguage(opt.code)
                        currentSettings = container.keyboardPreferences.settings.value
                        activePanel = ActivePanel.KEYBOARD
                        if (isTranslateVoiceListening) {
                            startTranslateVoiceListening()
                        }
                        applyThemeStyling()
                        renderActiveBodyPanel()
                        scheduleLiveTranslation()
                    },
                    onClose = {
                        activePanel = ActivePanel.KEYBOARD
                        applyThemeStyling()
                        renderActiveBodyPanel()
                    }
                )
                bodyContainer.addView(panel)
            }

            ActivePanel.TRANSLATE_TARGET_PICKER -> {
                val panel = KeyboardTranslateViews.buildLanguagePickerPanel(
                    context = this,
                    theme = currentTheme,
                    title = "Translate To",
                    subtitle = "100% free offline on-device ML Kit translation",
                    options = TranslationLanguageCatalog.translateTargetOptions,
                    selectedCode = currentSettings.translateTargetLangCode,
                    onSelect = { opt ->
                        feedbackHelper.triggerKeyFeedback(currentSettings)
                        container.keyboardPreferences.setTranslateTargetLanguage(opt.code)
                        currentSettings = container.keyboardPreferences.settings.value
                        activePanel = ActivePanel.TRANSLATE_SCRIPT_POPUP
                        applyThemeStyling()
                        renderActiveBodyPanel()
                        scheduleLiveTranslation()
                    },
                    onClose = {
                        activePanel = ActivePanel.KEYBOARD
                        applyThemeStyling()
                        renderActiveBodyPanel()
                    }
                )
                bodyContainer.addView(panel)
            }

            ActivePanel.TRANSLATE_SCRIPT_POPUP -> {
                val lang = TranslationLanguageCatalog.byCode(currentSettings.translateTargetLangCode)
                val panel = KeyboardTranslateViews.buildScriptStylePopupPanel(
                    context = this,
                    theme = currentTheme,
                    language = lang,
                    currentStyle = currentSettings.translateOutputScriptStyle,
                    contextHint = "Choose how translated ${lang.displayName} is typed:",
                    onSelectStyle = { style ->
                        feedbackHelper.triggerKeyFeedback(currentSettings)
                        container.keyboardPreferences.setTranslateOutputScriptStyle(style)
                        currentSettings = container.keyboardPreferences.settings.value
                        activePanel = ActivePanel.KEYBOARD
                        applyThemeStyling()
                        renderActiveBodyPanel()
                        scheduleLiveTranslation()
                    },
                    onBackToLanguages = {
                        activePanel = ActivePanel.TRANSLATE_TARGET_PICKER
                        renderActiveBodyPanel()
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
