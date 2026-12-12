package com.offlinevoice.android.util

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import com.offlinevoice.android.accessibility.VoiceAccessibilityService
import com.offlinevoice.android.ime.VoiceKeyboardIME

object ClipboardHelper {
    fun copyText(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

data class SystemIntegrationStatus(
    val hasMicPermission: Boolean,
    val isImeEnabled: Boolean,
    val isImeDefault: Boolean,
    val hasOverlayPermission: Boolean,
    val isOverlayRunning: Boolean,
    val isAccessibilityEnabled: Boolean
)

object SystemStatusChecker {

    fun check(context: Context, isOverlayRunning: Boolean): SystemIntegrationStatus {
        return SystemIntegrationStatus(
            hasMicPermission = hasMicPermission(context),
            isImeEnabled = isVoiceKeyboardEnabled(context),
            isImeDefault = isVoiceKeyboardSelected(context),
            hasOverlayPermission = hasOverlayPermission(context),
            isOverlayRunning = isOverlayRunning,
            isAccessibilityEnabled = isAccessibilityServiceEnabled(context)
        )
    }

    fun hasMicPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun hasOverlayPermission(context: Context): Boolean {
        return Settings.canDrawOverlays(context)
    }

    fun isVoiceKeyboardEnabled(context: Context): Boolean {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            ?: return false
        val targetClass = VoiceKeyboardIME::class.java.name
        return imm.enabledInputMethodList.any { info ->
            info.packageName == context.packageName && info.serviceName == targetClass
        }
    }

    fun isVoiceKeyboardSelected(context: Context): Boolean {
        val defaultIme = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        ) ?: return false
        val expectedComponent = ComponentName(context, VoiceKeyboardIME::class.java)
        return defaultIme.equals(expectedComponent.flattenToShortString(), ignoreCase = true) ||
            defaultIme.equals(expectedComponent.flattenToString(), ignoreCase = true)
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        if (VoiceAccessibilityService.isRunning.value) return true
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val expected = ComponentName(context, VoiceAccessibilityService::class.java)
        return enabled.split(':').any { entry ->
            entry.equals(expected.flattenToString(), ignoreCase = true) ||
                entry.equals(expected.flattenToShortString(), ignoreCase = true)
        }
    }

    fun openInputMethodSettings(context: Context) {
        val intent = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun showInputMethodPicker(context: Context) {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    }

    fun openOverlayPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
