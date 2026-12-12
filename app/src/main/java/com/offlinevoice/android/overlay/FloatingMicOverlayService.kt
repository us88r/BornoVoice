package com.offlinevoice.android.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.offlinevoice.android.BornoVoiceApplication
import com.offlinevoice.android.accessibility.VoiceAccessibilityService
import com.offlinevoice.android.ui.views.CompactWaveformView
import com.offlinevoice.android.util.ClipboardHelper
import com.offlinevoice.core.OfflineVoiceSessionController
import com.offlinevoice.core.VoiceMode
import com.offlinevoice.core.VoiceSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Foreground service displaying a compact, draggable Floating Mic Bubble over any Android app.
 *
 * Features two quick-tap or press-and-hold controls:
 * - Button 1: "বাংলা টাইপ" (Bangla / Banglish -> Bengali text)
 * - Button 2: "EN অনুবাদ" (Bangla speech -> translated English text)
 *
 * Automatically inserts transcribed text into the active input field via
 * [VoiceAccessibilityService] or copies to clipboard as fallback.
 */
class FloatingMicOverlayService : Service() {

    companion object {
        private const val TAG = "FloatingMicOverlaySvc"
        private const val CHANNEL_ID = "borno_voice_floating_mic"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_STOP = "com.offlinevoice.android.overlay.ACTION_STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            val intent = Intent(context, FloatingMicOverlayService::class.java)
            ContextCompat.startForegroundService(context, intent)
            return true
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingMicOverlayService::class.java)
            context.stopService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private lateinit var layoutParams: WindowManager.LayoutParams
    private lateinit var sessionController: OfflineVoiceSessionController

    private var rootView: LinearLayout? = null
    private lateinit var expandedControls: LinearLayout
    private lateinit var statusLine: TextView
    private lateinit var waveformView: CompactWaveformView
    private lateinit var progressBar: ProgressBar
    private lateinit var banglaBtn: TextView
    private lateinit var englishBtn: TextView
    private lateinit var collapseToggleBtn: TextView

    private var isExpanded = true

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        startAsForeground()

        val container = BornoVoiceApplication.container(this)
        sessionController = OfflineVoiceSessionController(
            audioCapture = container.audioRecorder,
            recognizer = container.whisperEngine,
            scope = serviceScope
        )

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        attachOverlayWindow()
        observeSession()
        _isRunning.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        _isRunning.value = false
        if (::sessionController.isInitialized) {
            sessionController.cancel()
        }
        rootView?.let { view ->
            try {
                windowManager.removeView(view)
            } catch (e: Exception) {
                Log.w(TAG, "Failed removing overlay view: ${e.message}")
            }
        }
        rootView = null
        serviceScope.cancel()
    }

    private fun startAsForeground() {
        ensureNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.overlay_notification_channel_desc)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingMicOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.overlay_action_stop), stopIntent)
            .build()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOverlayWindow() {
        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(18)
            y = dp(180)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(0xF2101816.toInt(), dp(18).toFloat(), 0xFF28423B.toInt())
            setPadding(dp(10), dp(8), dp(10), dp(10))
            elevation = dp(8).toFloat()
        }

        // Top drag bar + collapse + close
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val dragHandle = TextView(this).apply {
            text = "⋮⋮ BornoVoice"
            contentDescription = getString(R.string.cd_drag_bubble)
            setTextColor(0xFFD5E6E1.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), dp(4), dp(10), dp(4))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        attachDragTouchListener(dragHandle)

        collapseToggleBtn = TextView(this).apply {
            text = "−"
            gravity = Gravity.CENTER
            setTextColor(0xFFC2D6D0.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(2), dp(8), dp(2))
            setOnClickListener {
                isExpanded = !isExpanded
                expandedControls.visibility = if (isExpanded) View.VISIBLE else View.GONE
                text = if (isExpanded) "−" else "🎤"
            }
        }

        val closeBtn = TextView(this).apply {
            text = "×"
            contentDescription = getString(R.string.cd_close_bubble)
            gravity = Gravity.CENTER
            setTextColor(0xFFFCA5A5.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(2), dp(6), dp(2))
            setOnClickListener { stopSelf() }
        }

        headerRow.addView(dragHandle)
        headerRow.addView(collapseToggleBtn)
        headerRow.addView(closeBtn)
        container.addView(headerRow)

        expandedControls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }

        // Status + live waveform strip
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(24)
            ).apply { bottomMargin = dp(6) }
        }

        statusLine = TextView(this).apply {
            text = "Offline ready"
            setTextColor(0xFF9DB5AE.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        waveformView = CompactWaveformView(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(20))
        }

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleSmall).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
        }

        statusRow.addView(statusLine)
        statusRow.addView(waveformView)
        statusRow.addView(progressBar)
        expandedControls.addView(statusRow)

        // Two quick-tap/hold buttons: বাংলা টাইপ & EN অনুবাদ
        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(46)
            )
        }

        banglaBtn = createBubbleModeButton(
            label = getString(R.string.btn_bangla_type_short),
            bgColor = 0xFF0B6E4F.toInt(),
            mode = VoiceMode.BANGLA_TRANSCRIBE,
            marginEndPx = dp(6)
        )

        englishBtn = createBubbleModeButton(
            label = getString(R.string.btn_en_translate_short),
            bgColor = 0xFF2B4C7E.toInt(),
            mode = VoiceMode.ENGLISH_TRANSLATE,
            marginEndPx = 0
        )

        buttonRow.addView(banglaBtn)
        buttonRow.addView(englishBtn)
        expandedControls.addView(buttonRow)

        container.addView(expandedControls)
        rootView = container

        try {
            windowManager.addView(container, layoutParams)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach floating overlay window", e)
            stopSelf()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createBubbleModeButton(
        label: String,
        bgColor: Int,
        mode: VoiceMode,
        marginEndPx: Int
    ): TextView {
        var pressDownTime = 0L
        var startedOnDown = false

        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(8), dp(14), dp(8))
            minWidth = dp(98)
            background = roundedBg(bgColor, dp(12).toFloat())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            ).apply { marginEnd = marginEndPx }

            // Supports both quick-tap (tap to start, tap to stop) and press-and-hold (>= 420ms)
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        pressDownTime = System.currentTimeMillis()
                        if (!BornoVoiceApplication.container(this@FloatingMicOverlayService)
                                .audioRecorder.hasRecordPermission()
                        ) {
                            statusLine.text = "Grant Mic permission in app"
                            statusLine.setTextColor(0xFFFBBF24.toInt())
                            Toast.makeText(
                                this@FloatingMicOverlayService,
                                "Please grant Microphone permission in BornoVoice first.",
                                Toast.LENGTH_SHORT
                            ).show()
                            return@setOnTouchListener true
                        }
                        val state = sessionController.state.value
                        if (state is VoiceSessionState.Idle || state is VoiceSessionState.Error) {
                            sessionController.clearError()
                            startedOnDown = sessionController.startListening(mode)
                        } else if (state is VoiceSessionState.Listening) {
                            startedOnDown = false
                            if (state.mode == mode) {
                                stopAndInsertText()
                            } else {
                                sessionController.cancel()
                                startedOnDown = sessionController.startListening(mode)
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val heldMs = System.currentTimeMillis() - pressDownTime
                        if (startedOnDown && heldMs >= 420L &&
                            sessionController.state.value is VoiceSessionState.Listening
                        ) {
                            stopAndInsertText()
                        }
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        if (startedOnDown && sessionController.state.value is VoiceSessionState.Listening) {
                            sessionController.cancel()
                        }
                        true
                    }
                    else -> false
                }
            }
        }
    }

    private fun stopAndInsertText() {
        val container = BornoVoiceApplication.container(this)
        serviceScope.launch {
            val settings = container.settingsRepository.currentSettings()
            sessionController.stopAndTranscribe(
                settings = settings,
                onResult = { result ->
                    val inserted = VoiceAccessibilityService.insertTextIntoFocusedField(
                        this@FloatingMicOverlayService,
                        result.formattedText
                    )
                    if (inserted) {
                        if (settings.autoCopyToClipboard) {
                            ClipboardHelper.copyText(
                                this@FloatingMicOverlayService,
                                "BornoVoice",
                                result.formattedText
                            )
                        }
                        statusLine.text = "Inserted ✓"
                        statusLine.setTextColor(0xFF34D399.toInt())
                    } else {
                        ClipboardHelper.copyText(
                            this@FloatingMicOverlayService,
                            "BornoVoice",
                            result.formattedText
                        )
                        statusLine.text = "Copied ✓ (Paste)"
                        statusLine.setTextColor(0xFFFBBF24.toInt())
                        Toast.makeText(
                            this@FloatingMicOverlayService,
                            "Copied to clipboard: ${result.formattedText}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onError = { msg ->
                    statusLine.text = msg
                    statusLine.setTextColor(0xFFF87171.toInt())
                }
            )
        }
    }

    private fun observeSession() {
        serviceScope.launch {
            sessionController.state.collectLatest { state ->
                when (state) {
                    is VoiceSessionState.Idle -> {
                        progressBar.visibility = View.GONE
                        waveformView.visibility = View.GONE
                        resetBubbleButtons()
                    }
                    is VoiceSessionState.Listening -> {
                        progressBar.visibility = View.GONE
                        waveformView.visibility = View.VISIBLE
                        val isBangla = state.mode == VoiceMode.BANGLA_TRANSCRIBE
                        waveformView.setBarColor(
                            if (isBangla) 0xFF34D399.toInt() else 0xFF7AA2F7.toInt()
                        )
                        waveformView.updateLevels(state.waveformBars)
                        statusLine.text = if (isBangla) "Listening BN…" else "Listening EN…"
                        statusLine.setTextColor(0xFFFFFFFF.toInt())

                        if (isBangla) {
                            banglaBtn.text = "■ থামুন"
                            banglaBtn.background = roundedBg(0xFFC83E37.toInt(), dp(12).toFloat())
                            englishBtn.text = getString(R.string.btn_en_translate_short)
                            englishBtn.background = roundedBg(0xFF2B4C7E.toInt(), dp(12).toFloat())
                        } else {
                            englishBtn.text = "■ Stop"
                            englishBtn.background = roundedBg(0xFFC83E37.toInt(), dp(12).toFloat())
                            banglaBtn.text = getString(R.string.btn_bangla_type_short)
                            banglaBtn.background = roundedBg(0xFF0B6E4F.toInt(), dp(12).toFloat())
                        }
                    }
                    is VoiceSessionState.Processing -> {
                        waveformView.visibility = View.GONE
                        progressBar.visibility = View.VISIBLE
                        statusLine.text = "Whisper decoding…"
                        statusLine.setTextColor(0xFF93C5FD.toInt())
                        resetBubbleButtons()
                    }
                    is VoiceSessionState.Error -> {
                        waveformView.visibility = View.GONE
                        progressBar.visibility = View.GONE
                        statusLine.text = state.message
                        statusLine.setTextColor(0xFFF87171.toInt())
                        resetBubbleButtons()
                    }
                }
            }
        }
    }

    private fun resetBubbleButtons() {
        banglaBtn.text = getString(R.string.btn_bangla_type_short)
        banglaBtn.background = roundedBg(0xFF0B6E4F.toInt(), dp(12).toFloat())
        englishBtn.text = getString(R.string.btn_en_translate_short)
        englishBtn.background = roundedBg(0xFF2B4C7E.toInt(), dp(12).toFloat())
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragTouchListener(handle: View) {
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f

        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = layoutParams.x
                    initialY = layoutParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 2 || abs(dy) > 2) {
                        layoutParams.x = initialX + dx
                        layoutParams.y = initialY + dy
                        rootView?.let { view ->
                            try {
                                windowManager.updateViewLayout(view, layoutParams)
                            } catch (_: Exception) {
                            }
                        }
                    }
                    true
                }
                else -> false
            }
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
