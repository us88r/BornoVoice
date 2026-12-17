package com.offlinevoice.android.ime

import android.app.Notification
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.offlinevoice.android.BornoVoiceApplication
import com.offlinevoice.android.data.OtpInboxStore
import com.offlinevoice.core.keyboard.OtpDetector

/**
 * System NotificationListenerService that catches OTP / 2FA codes from incoming SMS, banking,
 * WhatsApp, or verification notifications and forwards them to [OtpInboxStore].
 */
class BornoVoiceOtpNotificationService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        runCatching {
            val now = System.currentTimeMillis()
            val recent = activeNotifications
                ?.filter { (now - it.postTime) <= OtpInboxStore.FRESHNESS_WINDOW_MS }
                ?.sortedByDescending { it.postTime }
                .orEmpty()
            for (sbn in recent) {
                if (inspectAndPublish(sbn)) break
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        inspectAndPublish(sbn)
    }

    private fun inspectAndPublish(sbn: StatusBarNotification): Boolean {
        if (sbn.packageName == packageName) return false
        val notification = sbn.notification ?: return false
        // Skip ongoing media/foreground service/group-summary notifications
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return false
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return false

        val extras = notification.extras ?: return false
        val parts = mutableListOf<String>()
        extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.let { parts.add(it) }
        extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.let { parts.add(it) }
        extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.let { parts.add(it) }
        extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.let { parts.add(it) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            @Suppress("DEPRECATION")
            val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            messages?.forEach { raw ->
                val bundle = raw as? android.os.Bundle
                bundle?.getCharSequence("text")?.toString()?.let { parts.add(it) }
            }
        }

        val combined = parts.joinToString(" ").trim()
        if (combined.isEmpty()) return false

        val code = OtpDetector.extractOtpCode(combined, requireContextKeyword = true) ?: return false
        BornoVoiceApplication.container(applicationContext).otpInboxStore.publishOtp(
            code = code,
            source = "Notification",
            receivedAtMs = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
        )
        return true
    }
}
