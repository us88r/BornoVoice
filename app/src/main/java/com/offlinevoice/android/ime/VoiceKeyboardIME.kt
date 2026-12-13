package com.offlinevoice.android.ime

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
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
import com.offlinevoice.core.OfflineVoiceSessionController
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
 * - Built-in offline Whisper AI voice typing (`বাংলা Voice` + `EN Translate`) with live waveform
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
    private lateinit var sessionController: OfflineVoiceSessionController
    private lateinit var feedbackHelper: KeyboardFeedbackHelper

    private var currentSettings: KeyboardSettings = KeyboardSettings()
    private var currentTheme: KeyboardThemeSpec = KeyboardThemeCatalog.findById(currentSettings.selectedThemeId)
    private var currentLayer: KeyboardLayer = KeyboardLayer.NORMAL
    private var activePanel: ActivePanel = ActivePanel.KEYBOARD

    // Phonetic composing & smart typing state
    private val composingBuffer = StringBuilder()
    private var lastShiftTapTime = 0L
    private var lastSpaceTapTime = 0L

    // Sub-panel local UI state
    private var selectedEmojiCategory = EmojiCategory.SMILEYS
    private var emojiSearchQuery = ""
    private var selectedThemeCategory = ThemeCategory.SOLID_MINIMAL

    // View references
    private lateinit var rootLayout: LinearLayout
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
        feedbackHelper = KeyboardFeedbackHelper(this)
        sessionController = OfflineVoiceSessionController(
            audioCapture = container.audioRecorder,
            recognizer = container.whisperEngine,
            scope = serviceScope
        )
    }

    override fun onCreateInputView(): View {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(currentTheme.bgStart.toInt())
        }

        // ---------------------------------------------------------------------
        // 1. Top Utility Bar (Utility Tools + Dual Offline Voice Mics / Suggestions)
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

        // Phonetic candidate suggestion strip (shown dynamically while typing Avro Bangla / Hindi / Japanese)
        suggestionStripScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(36)
            )
        }
        suggestionStripRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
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
            text = "✓ Done"
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = rounded(0xFF0B6E4F.toInt(), 9f)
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
        topUtilityBar.addView(suggestionStripScroll)
        topUtilityBar.addView(inlineVoiceBar)
        rootLayout.addView(topUtilityBar)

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
        rootLayout.addView(bodyContainer)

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
        }
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { view, insets ->
            val navAndCutout = insets.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(navAndCutout.left, 0, navAndCutout.right, 0)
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

    override fun onWindowShown() {
        super.onWindowShown()
        if (::rootLayout.isInitialized) {
            ViewCompat.requestApplyInsets(rootLayout)
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val container = BornoVoiceApplication.container(this)
        container.clipboardHistory.syncSystemClipboard()
        container.modelFileManager.refreshStatus()

        composingBuffer.clear()
        refreshSuggestionsUI()
        activePanel = ActivePanel.KEYBOARD
        renderActiveBodyPanel()

        currentLayer = when {
            currentSettings.allCapsLock -> KeyboardLayer.CAPS_LOCK
            currentSettings.autoCapitalization && shouldAutoCapitalize() -> KeyboardLayer.SHIFT
            else -> KeyboardLayer.NORMAL
        }
        applyThemeStyling()
        keyboardCanvasView.applyState(currentSettings, currentLayer)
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
        sessionController.cancel()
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
    }

    private fun applyThemeStyling() {
        rootLayout.setBackgroundColor(currentTheme.bgStart.toInt())
        topUtilityBar.setBackgroundColor(currentTheme.toolbarBg.toInt())
        navBarSpacer.setBackgroundColor(currentTheme.bgEnd.toInt())
        inlineVoiceBar.background = rounded(
            currentTheme.keyBg.toInt(),
            10f,
            currentTheme.accent.toInt()
        )
        voiceStatusText.setTextColor(currentTheme.keyText.toInt())

        val iconBg = currentTheme.functionalKeyBg.toInt()
        val activeBg = currentTheme.accent.toInt()
        val isToolsActive = activePanel == ActivePanel.TOOLS || activePanel == ActivePanel.THEMES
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
            imeWindow.navigationBarColor = currentTheme.bgEnd.toInt()
            WindowCompat.getInsetsController(imeWindow, rootLayout)
                .isAppearanceLightNavigationBars = !currentTheme.isDark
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
            }

            KeyAction.Backspace -> {
                if (composingBuffer.isNotEmpty()) {
                    composingBuffer.deleteCharAt(composingBuffer.length - 1)
                    if (composingBuffer.isEmpty()) {
                        ic.commitText("", 1)
                    } else {
                        ic.setComposingText(composingBuffer.toString(), 1)
                    }
                    refreshSuggestionsUI()
                } else {
                    val selected = ic.getSelectedText(0)
                    if (!selected.isNullOrEmpty()) {
                        ic.commitText("", 1)
                    } else {
                        ic.deleteSurroundingText(1, 0)
                    }
                }
                updateAutoShiftAfterEdit()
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
                    refreshSuggestionsUI()
                } else if (currentSettings.doubleSpacePeriod && now - lastSpaceTapTime < 360L) {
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
                lastSpaceTapTime = now
                updateAutoShiftAfterEdit()
            }

            KeyAction.Enter -> {
                commitComposingIfNeeded()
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
                currentLayer = if (currentSettings.allCapsLock) KeyboardLayer.CAPS_LOCK else KeyboardLayer.NORMAL
                applyThemeStyling()
                keyboardCanvasView.applyState(currentSettings.copy(activeLanguage = next), currentLayer)
            }

            KeyAction.Emoji -> {
                commitComposingIfNeeded()
                togglePanel(ActivePanel.EMOJI)
            }
        }
    }

    override fun onBackspaceWordSwipe() {
        val ic = currentInputConnection ?: return
        if (composingBuffer.isNotEmpty()) {
            composingBuffer.clear()
            ic.commitText("", 1)
            refreshSuggestionsUI()
            return
        }
        val before = ic.getTextBeforeCursor(48, 0)?.toString().orEmpty()
        if (before.isEmpty()) return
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
            feedbackHelper.triggerKeyFeedback(currentSettings, isDelete = true)
        }
    }

    override fun onSpacebarCursorDelta(delta: Int) {
        val ic = currentInputConnection ?: return
        commitComposingIfNeeded()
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
        currentLayer = if (currentSettings.allCapsLock) KeyboardLayer.CAPS_LOCK else KeyboardLayer.NORMAL
        applyThemeStyling()
        keyboardCanvasView.applyState(currentSettings.copy(activeLanguage = next), currentLayer)
    }

    private fun handleTextInput(output: String) {
        val ic = currentInputConnection ?: return
        val isPhonetic = currentSettings.activeLanguage.isPhonetic &&
            currentLayer != KeyboardLayer.SYMBOLS_1 &&
            currentLayer != KeyboardLayer.SYMBOLS_2

        if (isPhonetic && output.length == 1 && (output[0].isLetter() || output[0] == '^')) {
            composingBuffer.append(output)
            ic.setComposingText(composingBuffer.toString(), 1)
            refreshSuggestionsUI()
        } else {
            if (composingBuffer.isNotEmpty()) {
                val converted = PhoneticEngine.primaryConversion(
                    composingBuffer.toString(),
                    currentSettings.activeLanguage
                )
                composingBuffer.clear()
                ic.commitText(converted + output, 1)
                refreshSuggestionsUI()
            } else {
                ic.commitText(output, 1)
            }
        }

        // Release single-shot Shift after typing a character
        if (currentLayer == KeyboardLayer.SHIFT) {
            currentLayer = KeyboardLayer.NORMAL
            keyboardCanvasView.applyState(currentSettings, currentLayer)
        }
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
        refreshSuggestionsUI()
    }

    private fun refreshSuggestionsUI() {
        val query = composingBuffer.toString()
        if (query.isEmpty() || !currentSettings.activeLanguage.isPhonetic) {
            suggestionStripScroll.visibility = View.GONE
            if (sessionController.state.value is VoiceSessionState.Idle) {
                utilityIconsScroll.visibility = View.VISIBLE
            }
            return
        }

        val candidates = PhoneticEngine.suggest(query, currentSettings.activeLanguage)
        suggestionStripRow.removeAllViews()
        candidates.forEachIndexed { index, word ->
            val chip = TextView(this).apply {
                text = word
                gravity = Gravity.CENTER
                setTextColor(
                    if (index == 0) contrastText(currentTheme.accent.toInt()) else currentTheme.keyText.toInt()
                )
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = if (index == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setPadding(dp(14), dp(6), dp(14), dp(6))
                background = rounded(
                    if (index == 0) currentTheme.accent.toInt() else currentTheme.keyBg.toInt(),
                    10f
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
                setOnClickListener {
                    composingBuffer.clear()
                    currentInputConnection?.commitText("$word ", 1)
                    refreshSuggestionsUI()
                }
            }
            suggestionStripRow.addView(chip)
        }
        utilityIconsScroll.visibility = View.GONE
        suggestionStripScroll.visibility = View.VISIBLE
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
        return (last == '.' || last == '!' || last == '?' || last == '\n') &&
            before.last().isWhitespace()
    }

    // -------------------------------------------------------------------------
    // Offline AI Voice Typing inside Keyboard
    // -------------------------------------------------------------------------

    private fun onVoiceButtonTapped(mode: VoiceMode) {
        commitComposingIfNeeded()
        val container = BornoVoiceApplication.container(this)

        if (!container.audioRecorder.hasRecordPermission()) {
            showInlineVoiceError("Mic permission needed · Tap ⚙️")
            return
        }
        if (!container.modelFileManager.refreshStatus().isReady) {
            showInlineVoiceError("Model missing · Tap ⚙️ Setup")
            return
        }

        when (val state = sessionController.state.value) {
            is VoiceSessionState.Listening -> {
                if (state.mode == mode) {
                    stopAndCommitVoice()
                } else {
                    sessionController.cancel()
                    sessionController.startListening(mode)
                }
            }
            is VoiceSessionState.Processing -> Unit
            is VoiceSessionState.Idle,
            is VoiceSessionState.Error -> {
                sessionController.clearError()
                sessionController.startListening(mode)
            }
        }
    }

    private fun stopAndCommitVoice() {
        val container = BornoVoiceApplication.container(this)
        serviceScope.launch {
            val settings = container.settingsRepository.currentSettings()
            sessionController.stopAndTranscribe(
                settings = settings,
                onResult = { result ->
                    val ic = currentInputConnection
                    if (ic != null) {
                        val before = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
                        val spacer = if (before.isNotEmpty() && !before.last().isWhitespace()) " " else ""
                        ic.commitText(spacer + result.formattedText, 1)
                    }
                    if (settings.autoCopyToClipboard) {
                        ClipboardHelper.copyText(this@VoiceKeyboardIME, "BornoVoice", result.formattedText)
                        container.clipboardHistory.addClip(result.formattedText)
                    }
                },
                onError = { msg ->
                    showInlineVoiceError(msg)
                }
            )
        }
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
                if (composingBuffer.isEmpty()) {
                    utilityIconsScroll.visibility = View.VISIBLE
                } else {
                    suggestionStripScroll.visibility = View.VISIBLE
                }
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
                voiceStatusText.text = "Processing Whisper offline…"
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

        when (activePanel) {
            ActivePanel.KEYBOARD -> {
                bodyContainer.addView(keyboardCanvasView)
                keyboardCanvasView.applyState(currentSettings, currentLayer)
            }

            ActivePanel.TOOLS -> {
                val oneHandedLabel = when (currentSettings.oneHandedMode) {
                    OneHandedMode.OFF -> "One-Hand"
                    OneHandedMode.LEFT -> "Left Hand"
                    OneHandedMode.RIGHT -> "Right Hand"
                }
                val panel = KeyboardOverlayPanels.buildToolsPanel(
                    context = this,
                    theme = currentTheme,
                    isCapsLockOn = currentSettings.allCapsLock || currentLayer == KeyboardLayer.CAPS_LOCK,
                    isNumberRowOn = currentSettings.showNumberRow,
                    oneHandedLabel = oneHandedLabel,
                    activeLanguageBadge = currentSettings.activeLanguage.shortCode,
                    onOpenThemes = { togglePanel(ActivePanel.THEMES) },
                    onOpenSettings = { openAppDestination(MainActivity.DEST_SETTINGS) },
                    onToggleCapsLock = {
                        toggleAllCapsLock()
                        renderActiveBodyPanel()
                    },
                    onCycleOneHanded = {
                        val nextMode = when (currentSettings.oneHandedMode) {
                            OneHandedMode.OFF -> OneHandedMode.RIGHT
                            OneHandedMode.RIGHT -> OneHandedMode.LEFT
                            OneHandedMode.LEFT -> OneHandedMode.OFF
                        }
                        container.keyboardPreferences.updateSettings { it.copy(oneHandedMode = nextMode) }
                        currentSettings = currentSettings.copy(oneHandedMode = nextMode)
                        feedbackHelper.triggerKeyFeedback(currentSettings)
                        renderActiveBodyPanel()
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
                    },
                    onDelete = { item ->
                        container.clipboardHistory.deleteClip(item.id)
                    },
                    onClearUnpinned = {
                        container.clipboardHistory.clearUnpinned()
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
