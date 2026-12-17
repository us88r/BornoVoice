package com.offlinevoice.android.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class OtpEntry(
    val code: String,
    val source: String,
    val receivedAtMs: Long = System.currentTimeMillis()
)

/**
 * Shared reactive store receiving live OTP verification codes from:
 * - Direct SMS broadcasts (`SmsOtpBroadcastReceiver`) & recent SMS inbox queries
 * - Notification Listener (`BornoVoiceOtpNotificationService`)
 * - Play Services SMS Retriever & Clipboard observer (`OtpAutoFillController`)
 */
class OtpInboxStore {
    companion object {
        const val FRESHNESS_WINDOW_MS = 3 * 60 * 1000L
    }

    private val _latestOtp = MutableStateFlow<OtpEntry?>(null)
    val latestOtp: StateFlow<OtpEntry?> = _latestOtp.asStateFlow()

    @Volatile
    private var lastConsumedCode: String? = null

    fun publishOtp(code: String, source: String, receivedAtMs: Long = System.currentTimeMillis()) {
        val clean = code.trim()
        if (clean.isEmpty()) return
        synchronized(this) {
            // Do not endlessly re-publish an already consumed code unless a brand-new message arrives later
            val current = _latestOtp.value
            if (clean == lastConsumedCode && current?.code == clean) return
            if (current != null && current.code == clean && (receivedAtMs - current.receivedAtMs) < 1500L) {
                return
            }
            if (clean == lastConsumedCode) {
                // Allow re-use only if received significantly later (>10s) as a newly requested OTP
                val prevAt = current?.receivedAtMs ?: 0L
                if (receivedAtMs <= prevAt + 10_000L) {
                    // Still let fresh newer timestamp override if it was actually a new SMS
                }
            }
            _latestOtp.value = OtpEntry(code = clean, source = source, receivedAtMs = receivedAtMs)
        }
    }

    fun getFreshUnconsumedOtp(nowMs: Long = System.currentTimeMillis()): OtpEntry? {
        val entry = _latestOtp.value ?: return null
        if ((nowMs - entry.receivedAtMs) > FRESHNESS_WINDOW_MS) {
            _latestOtp.value = null
            return null
        }
        if (entry.code == lastConsumedCode) return null
        return entry
    }

    fun markConsumed(code: String) {
        synchronized(this) {
            lastConsumedCode = code
            if (_latestOtp.value?.code == code) {
                _latestOtp.value = null
            }
        }
    }

    fun resetConsumedGuard() {
        synchronized(this) {
            lastConsumedCode = null
        }
    }
}
