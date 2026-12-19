package com.offlinevoice.android.ime

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.util.Log
import android.view.inputmethod.EditorInfo
import androidx.core.content.ContextCompat
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.offlinevoice.android.data.ClipboardHistoryStore
import com.offlinevoice.android.data.OtpInboxStore
import com.offlinevoice.core.keyboard.OtpDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Unified, lifecycle-safe OTP Auto-Detection & Auto-Fill controller for [VoiceKeyboardIME].
 *
 * Aggregates OTP codes reliably from all available sources:
 * 1. [SmsOtpBroadcastReceiver] (`RECEIVE_SMS` when granted)
 * 2. Recent SMS Inbox (`READ_SMS` when granted)
 * 3. [BornoVoiceOtpNotificationService] (`NotificationListenerService` when enabled)
 * 4. Google Play Services [SmsRetriever] API (zero-permission)
 * 5. Live [ClipboardManager] & recent [ClipboardHistoryStore]
 */
class OtpAutoFillController(
    context: Context,
    private val otpInboxStore: OtpInboxStore,
    private val scope: CoroutineScope,
    private val onOtpDetected: (code: String, shouldAutoFill: Boolean) -> Unit
) {
    companion object {
        private const val TAG = "OtpAutoFillController"
        private const val OTP_FRESHNESS_WINDOW_MS = OtpInboxStore.FRESHNESS_WINDOW_MS
        private const val LIVE_SMS_AUTOFILL_WINDOW_MS = 60_000L
        private val TRUSTED_LIVE_SMS_SOURCES = setOf("SMS", "SMS Retriever")
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val clipboardManager =
        appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    private var smsRetrieverRegistered = false
    private var clipboardListenerRegistered = false
    private var inboxObserverJob: Job? = null
    private var smsQueryJob: Job? = null

    private var isOtpFieldFocused = false
    private var isNumericFieldFocused = false
    private var currentFieldKey: String = ""
    private var attemptedFieldFailureKey: String? = null
    private var lastQueriedSmsId: Long = -1L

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
                        otpInboxStore.publishOtp(code, source = "SMS Retriever")
                    }
                }
                CommonStatusCodes.TIMEOUT -> {
                    if (isOtpFieldFocused || isNumericFieldFocused) {
                        startSmsRetrieverClient()
                    }
                }
            }
        }
    }

    private val primaryClipListener = ClipboardManager.OnPrimaryClipChangedListener {
        inspectSystemClipboard()
    }

    /**
     * Extracts normalized Android `autofillHints` strings from [EditorInfo].
     */
    fun extractAutofillHints(info: EditorInfo?): List<String> {
        if (info == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return emptyList()
        val extrasHints = info.extras?.getStringArray("autofillHints")?.toList().orEmpty()
        val singleExtra = info.extras?.getString("autofillHints")?.let { listOf(it) }.orEmpty()
        return (extrasHints + singleExtra).distinct()
    }

    /**
     * Call from [VoiceKeyboardIME.onStartInputView] when the keyboard activates on an input field.
     */
    fun onInputViewStarted(info: EditorInfo?, clipboardHistory: ClipboardHistoryStore) {
        val inputType = info?.inputType ?: 0
        val autofillHints = extractAutofillHints(info)
        val hintText = info?.hintText?.toString()
        val labelText = info?.label?.toString()
        val fieldName = info?.fieldName?.toString()

        currentFieldKey = "${info?.packageName.orEmpty()}:${info?.fieldId ?: 0}:${inputType}"
        isOtpFieldFocused = OtpDetector.isOtpField(
            inputType = inputType,
            autofillHints = autofillHints,
            hintText = hintText,
            labelText = labelText,
            fieldName = fieldName
        )
        isNumericFieldFocused = OtpDetector.isNumericInput(inputType)

        registerClipboardListener()
        startObservingOtpStore()

        if (isOtpFieldFocused || isNumericFieldFocused) {
            registerSmsRetrieverReceiver()
            startSmsRetrieverClient()
        } else {
            unregisterSmsRetrieverReceiver()
        }

        // 1. Check live shared OTP store first (only fresh live SMS auto-fills on verified OTP fields)
        val liveEntry = otpInboxStore.getFreshUnconsumedOtp()
        if (liveEntry != null) {
            evaluateAndDispatch(
                code = liveEntry.code,
                receivedAtMs = liveEntry.receivedAtMs,
                isFromLiveIncomingSms = liveEntry.source in TRUSTED_LIVE_SMS_SOURCES
            )
            return
        }

        // 2. If READ_SMS is granted on an OTP field, query recent SMS inbox as suggestion chip only
        if (hasReadSmsPermission() && isOtpFieldFocused) {
            queryRecentSmsInboxAsync()
        }

        // 3. Check current system clipboard only as a suggestion chip (never auto-filled blindly)
        if (isOtpFieldFocused && inspectSystemClipboard()) {
            return
        }

        // 4. Inspect recent clipboard history only for verified OTP fields (suggestion chip only)
        if (isOtpFieldFocused) {
            val now = System.currentTimeMillis()
            for (item in clipboardHistory.items.value) {
                if ((now - item.timestampMs) > OTP_FRESHNESS_WINDOW_MS) continue
                val extracted = OtpDetector.extractOtpCode(
                    message = item.text,
                    requireContextKeyword = true
                )
                if (!extracted.isNullOrEmpty()) {
                    otpInboxStore.publishOtp(extracted, source = "Clipboard", receivedAtMs = item.timestampMs)
                    return
                }
            }
        }
    }

    /**
     * Call when an OTP code has been committed to the host input connection.
     */
    fun markOtpConsumed(code: String) {
        attemptedFieldFailureKey = null
        otpInboxStore.markConsumed(code)
    }

    /**
     * Call when automatic fill failed on a target field so the controller switches cleanly to
     * showing the one-tap suggestion chip instead of failing repeatedly.
     */
    fun markAutoFillAttemptFailed(code: String) {
        attemptedFieldFailureKey = "$currentFieldKey:$code"
    }

    fun onInputViewFinished() {
        isOtpFieldFocused = false
        isNumericFieldFocused = false
        inboxObserverJob?.cancel()
        inboxObserverJob = null
        smsQueryJob?.cancel()
        smsQueryJob = null
        unregisterSmsRetrieverReceiver()
        unregisterClipboardListener()
    }

    fun onDestroy() {
        onInputViewFinished()
        mainHandler.removeCallbacksAndMessages(null)
    }

    private fun startObservingOtpStore() {
        inboxObserverJob?.cancel()
        inboxObserverJob = scope.launch {
            otpInboxStore.latestOtp.collectLatest { entry ->
                if (entry == null) return@collectLatest
                val fresh = otpInboxStore.getFreshUnconsumedOtp() ?: return@collectLatest
                evaluateAndDispatch(
                    code = fresh.code,
                    receivedAtMs = fresh.receivedAtMs,
                    isFromLiveIncomingSms = fresh.source in TRUSTED_LIVE_SMS_SOURCES
                )
            }
        }
    }

    private fun evaluateAndDispatch(
        code: String,
        receivedAtMs: Long,
        isFromLiveIncomingSms: Boolean
    ) {
        val now = System.currentTimeMillis()
        val ageMs = (now - receivedAtMs).coerceAtLeast(0L)
        val attemptKey = "$currentFieldKey:$code"
        val notPreviouslyFailed = attemptedFieldFailureKey != attemptKey

        // Strictly auto-fill ONLY when BOTH:
        // 1) The focused field is explicitly verified as an OTP input field
        // 2) The code came from a fresh live incoming SMS / SMS Retriever broadcast (<= 60s)
        // All other sources (Clipboard, old SMS Inbox, generic Notification) show a suggestion chip only.
        val shouldAutoFill = notPreviouslyFailed &&
            isOtpFieldFocused &&
            isFromLiveIncomingSms &&
            ageMs <= LIVE_SMS_AUTOFILL_WINDOW_MS
        notifyOnMain(code, shouldAutoFill)
    }

    private fun hasReadSmsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_SMS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun queryRecentSmsInboxAsync() {
        smsQueryJob?.cancel()
        smsQueryJob = scope.launch(Dispatchers.IO) {
            val cutoff = System.currentTimeMillis() - OTP_FRESHNESS_WINDOW_MS
            try {
                appContext.contentResolver.query(
                    Telephony.Sms.Inbox.CONTENT_URI,
                    arrayOf(Telephony.Sms._ID, Telephony.Sms.BODY, Telephony.Sms.DATE),
                    "${Telephony.Sms.DATE} >= ?",
                    arrayOf(cutoff.toString()),
                    "${Telephony.Sms.DATE} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndex(Telephony.Sms._ID)
                    val bodyCol = cursor.getColumnIndex(Telephony.Sms.BODY)
                    val dateCol = cursor.getColumnIndex(Telephony.Sms.DATE)
                    var inspected = 0
                    while (cursor.moveToNext() && inspected < 4) {
                        inspected++
                        val smsId = if (idCol >= 0) cursor.getLong(idCol) else -1L
                        if (smsId > 0L && smsId == lastQueriedSmsId) {
                            // Already checked this latest SMS; avoid re-triggering if consumed
                            break
                        }
                        val body = if (bodyCol >= 0) cursor.getString(bodyCol).orEmpty() else ""
                        val date = if (dateCol >= 0) cursor.getLong(dateCol) else System.currentTimeMillis()
                        val extracted = OtpDetector.extractOtpCode(body, requireContextKeyword = true)
                        if (!extracted.isNullOrEmpty()) {
                            lastQueriedSmsId = smsId
                            withContext(Dispatchers.Main) {
                                otpInboxStore.publishOtp(
                                    code = extracted,
                                    source = "SMS Inbox",
                                    receivedAtMs = date
                                )
                            }
                            break
                        }
                    }
                }
            } catch (_: SecurityException) {
                // Permission was revoked; skip silently without failing repeatedly
            } catch (e: Exception) {
                Log.w(TAG, "Recent SMS query skipped: ${e.message}")
            }
        }
    }

    private fun inspectSystemClipboard(): Boolean {
        return try {
            val clip = clipboardManager?.primaryClip ?: return false
            if (clip.itemCount <= 0) return false
            val text = clip.getItemAt(0)?.coerceToText(appContext)?.toString()?.trim().orEmpty()
            if (text.isEmpty()) return false

            val extracted = OtpDetector.extractOtpCode(
                message = text,
                requireContextKeyword = true
            )
            if (!extracted.isNullOrEmpty()) {
                otpInboxStore.publishOtp(extracted, source = "Clipboard")
                true
            } else {
                false
            }
        } catch (e: Exception) {
            Log.w(TAG, "Clipboard OTP inspection skipped: ${e.message}")
            false
        }
    }

    private fun notifyOnMain(code: String, shouldAutoFill: Boolean) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            onOtpDetected(code, shouldAutoFill)
        } else {
            mainHandler.post { onOtpDetected(code, shouldAutoFill) }
        }
    }

    private fun registerSmsRetrieverReceiver() {
        if (smsRetrieverRegistered) return
        try {
            val filter = IntentFilter(SmsRetriever.SMS_RETRIEVED_ACTION)
            ContextCompat.registerReceiver(
                appContext,
                smsBroadcastReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            smsRetrieverRegistered = true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to register SMS Retriever receiver: ${e.message}")
        }
    }

    private fun unregisterSmsRetrieverReceiver() {
        if (!smsRetrieverRegistered) return
        try {
            appContext.unregisterReceiver(smsBroadcastReceiver)
        } catch (_: IllegalArgumentException) {
        } catch (e: Exception) {
            Log.w(TAG, "Error unregistering SMS Retriever receiver: ${e.message}")
        } finally {
            smsRetrieverRegistered = false
        }
    }

    private fun startSmsRetrieverClient() {
        try {
            val client = SmsRetriever.getClient(appContext)
            client.startSmsRetriever()
                .addOnFailureListener { e ->
                    Log.d(TAG, "SMS Retriever unavailable: ${e.message}")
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
