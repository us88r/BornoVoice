package com.offlinevoice.android.ime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.offlinevoice.android.BornoVoiceApplication
import com.offlinevoice.core.keyboard.OtpDetector

/**
 * Receives incoming SMS broadcasts when `RECEIVE_SMS` permission is granted, extracts any OTP
 * verification code, and publishes it to [com.offlinevoice.android.data.OtpInboxStore] so the
 * active keyboard can auto-fill it immediately.
 */
class SmsOtpBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = runCatching {
            Telephony.Sms.Intents.getMessagesFromIntent(intent)
        }.getOrNull() ?: return

        if (messages.isEmpty()) return
        val fullBody = buildString {
            for (sms in messages) {
                val part = sms?.displayMessageBody ?: sms?.messageBody
                if (!part.isNullOrEmpty()) {
                    append(part)
                }
            }
        }.trim()
        if (fullBody.isEmpty()) return

        val code = OtpDetector.extractOtpCode(fullBody, requireContextKeyword = true) ?: return
        BornoVoiceApplication.container(context).otpInboxStore.publishOtp(
            code = code,
            source = "SMS",
            receivedAtMs = System.currentTimeMillis()
        )
    }
}
