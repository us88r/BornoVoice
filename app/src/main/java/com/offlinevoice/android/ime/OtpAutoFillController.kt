package com.offlinevoice.android.ime

import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.inputmethod.EditorInfo
import androidx.core.content.ContextCompat
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.offlinevoice.android.data.ClipboardHistoryStore
import com.offlinevoice.core.keyboard.OtpDetector

/**
 * Lifecycle-safe OTP Auto-Detection controller for [VoiceKeyboardIME].
 *
 * Uses Google Play Services [SmsRetriever] API (zero `READ_SMS` / `RECEIVE_SMS` permissions)
 * combined with live [ClipboardManager] and recent [ClipboardHistoryStore] observation so
 * verification codes from both SMS Retriever and third-party banking/login notifications are
 * detected immediately and either shown as a one-tap suggestion chip or auto-filled into an
 * empty OTP input field.
 */
class OtpAutoFillController(
    context: Context,
    private val onOtpDetected: (code: String, shouldAutoFill: Boolean) -> Unit
) {
    companion object {
        private const val TAG = "OtpAutoFillController"
        private const val OTP_FRESHNESS_WINDOW_MS = 3 * 60 * 1000L // 3 minutes
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val clipboardManager =
        appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    private var smsReceiverRegistered = false
    private var clipboardListenerRegistered = false
    private var isOtpFieldFocused = false
    private var isNumericFieldFocused = false

    private var latestOtpCode: String? = null
    private var latestOtpTimestampMs: Long = 0L
    private var lastAutoFilledCode: String? = null

    private val smsBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != SmsRetriever.SMS_RETRIEVED_ACTION) return
            val extras = intent.extras ?: return
            val status = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(SmsRetriever.EXTRA_STATUS, Status::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.get(SmsRetriever.EXTRA_STATUS) as? Status
            } ?: return

            when (status.statusCode) {
                CommonStatusCodes.SUCCESS -> {
                    val message = extras.getString(SmsRetriever.EXTRA_SMS_MESSAGE).orEmpty()
                    val code = OtpDetector.extractOtpCode(message, requireContextKeyword = false)
                    if (!code.isNullOrEmpty()) {
                        dispatchDetectedOtp(code, allowAutoFill = true)
                    }
                }
                CommonStatusCodes.TIMEOUT -> {
                    // Restart retriever silently if the user is still focused on an OTP input field
                    if (isOtpFieldFocused) {
                        startSmsRetrieverClient()
                    }
                }
            }
        }
    }

    private val primaryClipListener = ClipboardManager.OnPrimaryClipChangedListener {
        inspectSystemClipboard(allowAutoFill = isOtpFieldFocused || isNumericFieldFocused)
    }

    /**
     * Call from [VoiceKeyboardIME.onStartInputView] when the keyboard becomes active on a field.
     */
    fun onInputViewStarted(info: EditorInfo?, clipboardHistory: ClipboardHistoryStore) {
        val inputType = info?.inputType ?: 0
        val autofillHints = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            info?.extras?.getStringArray("autofillHints")?.toList().orEmpty()
        } else {
            emptyList()
        }
        val hintText = info?.hintText?.toString()
        val labelText = info?.label?.toString()
        val fieldName = info?.fieldName?.toString()

        isOtpFieldFocused = OtpDetector.isOtpField(
            inputType = inputType,
            autofillHints = autofillHints,
            hintText = hintText,
            labelText = labelText,
            fieldName = fieldName
        )
        isNumericFieldFocused = OtpDetector.isNumericInput(inputType)

        registerClipboardListener()

        if (isOtpFieldFocused || isNumericFieldFocused) {
            registerSmsRetrieverReceiver()
            startSmsRetrieverClient()
        } else {
            unregisterSmsRetrieverReceiver()
        }

        // Check if we already hold a fresh OTP from SMS or recent clipboard copy
        val now = System.currentTimeMillis()
        val cached = latestOtpCode
        if (!cached.isNullOrEmpty() && (now - latestOtpTimestampMs) <= OTP_FRESHNESS_WINDOW_MS) {
            val shouldFill = isOtpFieldFocused && cached != lastAutoFilledCode
            notifyOnMain(cached, shouldFill)
            return
        }

        // Inspect current system clipboard first
        if (inspectSystemClipboard(allowAutoFill = isOtpFieldFocused)) {
            return
        }

        // Inspect recent clipboard history items (e.g. copied from a banking SMS notification)
        val recentItems = clipboardHistory.items.value
        for (item in recentItems) {
            if ((now - item.timestampMs) > OTP_FRESHNESS_WINDOW_MS) continue
            val extracted = OtpDetector.extractOtpCode(
                message = item.text,
                requireContextKeyword = !isOtpFieldFocused
            )
            if (!extracted.isNullOrEmpty()) {
                dispatchDetectedOtp(extracted, allowAutoFill = isOtpFieldFocused)
                return
            }
        }
    }

    /**
     * Call when an OTP code has been inserted (via auto-fill or tapping the suggestion chip).
     */
    fun markOtpConsumed(code: String) {
        lastAutoFilledCode = code
        if (latestOtpCode == code) {
            latestOtpCode = null
        }
    }

    /**
     * Call from [VoiceKeyboardIME.onFinishInputView] to release active receivers cleanly.
     */
    fun onInputViewFinished() {
        isOtpFieldFocused = false
        isNumericFieldFocused = false
        unregisterSmsRetrieverReceiver()
        unregisterClipboardListener()
    }

    /**
     * Call from [VoiceKeyboardIME.onDestroy] to guarantee zero leaked receivers or callbacks.
     */
    fun onDestroy() {
        onInputViewFinished()
        mainHandler.removeCallbacksAndMessages(null)
    }

    private fun inspectSystemClipboard(allowAutoFill: Boolean): Boolean {
        return try {
            val clip = clipboardManager?.primaryClip ?: return false
            if (clip.itemCount <= 0) return false
            val text = clip.getItemAt(0)?.coerceToText(appContext)?.toString()?.trim().orEmpty()
            if (text.isEmpty()) return false

            val extracted = OtpDetector.extractOtpCode(
                message = text,
                requireContextKeyword = !isOtpFieldFocused
            )
            if (!extracted.isNullOrEmpty()) {
                dispatchDetectedOtp(extracted, allowAutoFill = allowAutoFill)
                true
            } else {
                false
            }
        } catch (e: Exception) {
            Log.w(TAG, "Clipboard OTP inspection skipped: ${e.message}")
            false
        }
    }

    private fun dispatchDetectedOtp(code: String, allowAutoFill: Boolean) {
        latestOtpCode = code
        latestOtpTimestampMs = System.currentTimeMillis()
        val shouldAutoFill = allowAutoFill && isOtpFieldFocused && code != lastAutoFilledCode
        notifyOnMain(code, shouldAutoFill)
    }

    private fun notifyOnMain(code: String, shouldAutoFill: Boolean) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            onOtpDetected(code, shouldAutoFill)
        } else {
            mainHandler.post { onOtpDetected(code, shouldAutoFill) }
        }
    }

    private fun registerSmsRetrieverReceiver() {
        if (smsReceiverRegistered) return
        try {
            val filter = IntentFilter(SmsRetriever.SMS_RETRIEVED_ACTION)
            ContextCompat.registerReceiver(
                appContext,
                smsBroadcastReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            smsReceiverRegistered = true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to register SMS Retriever receiver: ${e.message}")
        }
    }

    private fun unregisterSmsRetrieverReceiver() {
        if (!smsReceiverRegistered) return
        try {
            appContext.unregisterReceiver(smsBroadcastReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered
        } catch (e: Exception) {
            Log.w(TAG, "Error unregistering SMS Retriever receiver: ${e.message}")
        } finally {
            smsReceiverRegistered = false
        }
    }

    private fun startSmsRetrieverClient() {
        try {
            val client = SmsRetriever.getClient(appContext)
            client.startSmsRetriever()
                .addOnFailureListener { e ->
                    Log.d(TAG, "SMS Retriever client unavailable on this device: ${e.message}")
                }
        } catch (e: Exception) {
            Log.d(TAG, "SMS Retriever start skipped: ${e.message}")
        }
    }

    private fun registerClipboardListener() {
        if (clipboardListenerRegistered) return
        try {
            clipboardManager?.addPrimaryClipChangedListener(primaryClipListener)
            clipboardListenerRegistered = true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to attach OTP clipboard listener: ${e.message}")
        }
    }

    private fun unregisterClipboardListener() {
        if (!clipboardListenerRegistered) return
        try {
            clipboardManager?.removePrimaryClipChangedListener(primaryClipListener)
        } catch (_: Exception) {
        } finally {
            clipboardListenerRegistered = false
        }
    }
}
