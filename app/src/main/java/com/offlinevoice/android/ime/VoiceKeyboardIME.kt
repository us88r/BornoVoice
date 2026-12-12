package com.offlinevoice.android.ime

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.example.MainActivity
import com.offlinevoice.android.BornoVoiceApplication
import com.offlinevoice.android.ui.views.CompactWaveformView
import com.offlinevoice.android.util.ClipboardHelper
import com.offlinevoice.core.OfflineVoiceSessionController
import com.offlinevoice.core.VoiceMode
import com.offlinevoice.core.VoiceSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Custom Android Input Method Service (Keyboard) for 100% offline Bangla voice typing
 * and direct Bangla-to-English voice translation inside any app via `commitText`.
 */
class VoiceKeyboardIME : InputMethodService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var sessionController: OfflineVoiceSessionController

    private lateinit var statusTextView: TextView
    private lateinit var waveformView: CompactWaveformView
    private lateinit var processingBar: ProgressBar
    private lateinit var banglaButton: TextView
    private lateinit var englishButton: TextView

    override fun onCreate() {
        super.onCreate()
        val container = BornoVoiceApplication.container(this)
        sessionController = OfflineVoiceSessionController(
            audioCapture = container.audioRecorder,
            recognizer = container.whisperEngine,
            scope = serviceScope
        )
    }

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF101615.toInt())
            setPadding(dp(12), dp(10), dp(12), dp(14))
        }

        // Top status & quick switch bar
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }

        statusTextView = TextView(this).apply {
            text = "100% Offline · Whisper ONNX"
            setTextColor(0xFFC9D6D2.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val setupBtn = createSmallActionButton("Setup") {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }

        val switchKbBtn = createSmallActionButton("⌨ Switch") {
            val switched = switchToPreviousInputMethod()
            if (!switched) {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showInputMethodPicker()
            }
        }

        topRow.addView(statusTextView)
        topRow.addView(setupBtn)
        topRow.addView(switchKbBtn)
        root.addView(topRow)

        // Live waveform + processing container
        val meterContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = roundedBg(0xFF172220.toInt(), dp(12).toFloat(), 0xFF263834.toInt())
            setPadding(dp(12), dp(6), dp(12), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(40)
            ).apply { bottomMargin = dp(10) }
        }

        waveformView = CompactWaveformView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }

        processingBar = ProgressBar(this, null, android.R.attr.progressBarStyleSmall).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
        }

        meterContainer.addView(waveformView)
        meterContainer.addView(processingBar)
        root.addView(meterContainer)

        // Primary dual voice buttons row: বাংলা টাইপ & EN অনুবাদ
        val micRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(60)
            ).apply { bottomMargin = dp(10) }
        }

        banglaButton = createPrimaryMicButton(
            label = "🎤  বাংলা টাইপ",
            bgColor = 0xFF0B6E4F.toInt(),
            marginEndPx = dp(6)
        ) {
            onMicTapped(VoiceMode.BANGLA_TRANSCRIBE)
        }

        englishButton = createPrimaryMicButton(
            label = "🌐  EN অনুবাদ",
            bgColor = 0xFF2B4C7E.toInt(),
            marginEndPx = 0
        ) {
            onMicTapped(VoiceMode.ENGLISH_TRANSLATE)
        }

        micRow.addView(banglaButton)
        micRow.addView(englishButton)
        root.addView(micRow)

        // Utility row: Space, Dari, Question, Backspace, Enter
        val utilRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(44)
            )
        }

        utilRow.addView(createUtilityKey("।", 1f) { currentInputConnection?.commitText("। ", 1) })
        utilRow.addView(createUtilityKey(",", 1f) { currentInputConnection?.commitText(", ", 1) })
        utilRow.addView(createUtilityKey("Space", 2.2f) { currentInputConnection?.commitText(" ", 1) })
        utilRow.addView(createUtilityKey("?", 1f) { currentInputConnection?.commitText("? ", 1) })
        utilRow.addView(createUtilityKey("⌫", 1.3f) {
            val ic = currentInputConnection ?: return@createUtilityKey
            val selected = ic.getSelectedText(0)
            if (!selected.isNullOrEmpty()) {
                ic.commitText("", 1)
            } else {
                ic.deleteSurroundingText(1, 0)
            }
        })
        utilRow.addView(createUtilityKey("↵", 1.3f) {
            val ic = currentInputConnection ?: return@createUtilityKey
            val imeAction = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
                ?: EditorInfo.IME_ACTION_NONE
            if (imeAction != EditorInfo.IME_ACTION_NONE && imeAction != EditorInfo.IME_ACTION_UNSPECIFIED) {
                ic.performEditorAction(imeAction)
            } else {
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
            }
        })

        root.addView(utilRow)

        observeSessionState()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val container = BornoVoiceApplication.container(this)
        val status = container.modelFileManager.refreshStatus()
        if (!status.isReady && sessionController.state.value is VoiceSessionState.Idle) {
            statusTextView.text = "Offline model missing · Tap Setup"
            statusTextView.setTextColor(0xFFF59E0B.toInt())
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        if (sessionController.state.value is VoiceSessionState.Listening) {
            sessionController.cancel()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        sessionController.cancel()
        serviceScope.cancel()
    }

    private fun onMicTapped(mode: VoiceMode) {
        val currentState = sessionController.state.value
        when (currentState) {
            is VoiceSessionState.Listening -> {
                if (currentState.mode == mode) {
                    stopAndCommit()
                } else {
                    sessionController.cancel()
                    sessionController.startListening(mode)
                }
            }
            is VoiceSessionState.Processing -> {
                // Wait for local Whisper decoding to finish
            }
            is VoiceSessionState.Idle,
            is VoiceSessionState.Error -> {
                sessionController.clearError()
                sessionController.startListening(mode)
            }
        }
    }

    private fun stopAndCommit() {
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
                    }
                    statusTextView.text = "Inserted (${result.inferenceDurationMs} ms)"
                    statusTextView.setTextColor(0xFF34D399.toInt())
                },
                onError = { msg ->
                    statusTextView.text = msg
                    statusTextView.setTextColor(0xFFF87171.toInt())
                }
            )
        }
    }

    private fun observeSessionState() {
        serviceScope.launch {
            sessionController.state.collectLatest { state ->
                when (state) {
                    is VoiceSessionState.Idle -> {
                        processingBar.visibility = View.GONE
                        waveformView.visibility = View.VISIBLE
                        waveformView.setBarColor(0xFF2D4A43.toInt())
                        waveformView.updateLevels(List(24) { 0.08f })
                        resetButtons()
                        val modelReady = BornoVoiceApplication.container(this@VoiceKeyboardIME)
                            .modelFileManager.status.value.isReady
                        if (!modelReady) {
                            statusTextView.text = "Offline model missing · Tap Setup"
                            statusTextView.setTextColor(0xFFF59E0B.toInt())
                        }
                    }
                    is VoiceSessionState.Listening -> {
                        processingBar.visibility = View.GONE
                        waveformView.visibility = View.VISIBLE
                        val isBangla = state.mode == VoiceMode.BANGLA_TRANSCRIBE
                        waveformView.setBarColor(
                            if (isBangla) 0xFF34D399.toInt() else 0xFF7AA2F7.toInt()
                        )
                        waveformView.updateLevels(state.waveformBars)
                        val seconds = state.elapsedMs / 1000.0
                        statusTextView.text = String.format(
                            "%s · %.1fs (Tap again to stop)",
                            if (isBangla) "Listening Bangla" else "Listening EN Translate",
                            seconds
                        )
                        statusTextView.setTextColor(0xFFF4F7F5.toInt())

                        if (isBangla) {
                            banglaButton.text = "■  থামুন & টাইপ"
                            banglaButton.background = roundedBg(0xFFC83E37.toInt(), dp(14).toFloat())
                            englishButton.text = "🌐  EN অনুবাদ"
                            englishButton.background = roundedBg(0xFF2B4C7E.toInt(), dp(14).toFloat())
                        } else {
                            englishButton.text = "■  Stop & Translate"
                            englishButton.background = roundedBg(0xFFC83E37.toInt(), dp(14).toFloat())
                            banglaButton.text = "🎤  বাংলা টাইপ"
                            banglaButton.background = roundedBg(0xFF0B6E4F.toInt(), dp(14).toFloat())
                        }
                    }
                    is VoiceSessionState.Processing -> {
                        waveformView.visibility = View.GONE
                        processingBar.visibility = View.VISIBLE
                        statusTextView.text = "Running Whisper ONNX locally…"
                        statusTextView.setTextColor(0xFF93C5FD.toInt())
                        resetButtons()
                    }
                    is VoiceSessionState.Error -> {
                        processingBar.visibility = View.GONE
                        waveformView.visibility = View.VISIBLE
                        waveformView.setBarColor(0xFF7F1D1D.toInt())
                        statusTextView.text = state.message
                        statusTextView.setTextColor(0xFFF87171.toInt())
                        resetButtons()
                    }
                }
            }
        }
    }

    private fun resetButtons() {
        banglaButton.text = "🎤  বাংলা টাইপ"
        banglaButton.background = roundedBg(0xFF0B6E4F.toInt(), dp(14).toFloat())
        englishButton.text = "🌐  EN অনুবাদ"
        englishButton.background = roundedBg(0xFF2B4C7E.toInt(), dp(14).toFloat())
    }

    private fun createPrimaryMicButton(
        label: String,
        bgColor: Int,
        marginEndPx: Int,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            background = roundedBg(bgColor, dp(14).toFloat())
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.MATCH_PARENT,
                1f
            ).apply {
                marginEnd = marginEndPx
            }
            setOnClickListener { onClick() }
        }
    }

    private fun createSmallActionButton(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(0xFFD6E3DF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = roundedBg(0xFF1C2926.toInt(), dp(10).toFloat(), 0xFF2D403C.toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(6) }
            setOnClickListener { onClick() }
        }
    }

    private fun createUtilityKey(label: String, weight: Float, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(0xFFE5EEEB.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            background = roundedBg(0xFF1B2624.toInt(), dp(10).toFloat())
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.MATCH_PARENT,
                weight
            ).apply {
                marginStart = dp(2)
                marginEnd = dp(2)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun roundedBg(fillColor: Int, radiusPx: Float, strokeColor: Int? = null): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fillColor)
            if (strokeColor != null) {
                setStroke(dp(1), strokeColor)
            }
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
