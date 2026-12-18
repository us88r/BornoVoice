package com.offlinevoice.android.util

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.view.autofill.AutofillManager
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import com.offlinevoice.android.accessibility.BornoAccessibilityService
import com.offlinevoice.android.accessibility.ScreenReadingProjectionService
import com.offlinevoice.android.ime.BornoVoiceOtpNotificationService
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
    val hasReceiveSmsPermission: Boolean = false,
    val hasReadSmsPermission: Boolean = false,
    val hasStorageAccessPermission: Boolean = false,
    val isNotificationListenerEnabled: Boolean = false,
    val isAccessibilityServiceEnabled: Boolean = false,
    val isScreenReadingGranted: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val hasSystemAutofillEnabled: Boolean = true
) {
    val hasAllSmsOtpPermissions: Boolean
        get() = hasReceiveSmsPermission && hasReadSmsPermission

    val isOtpAutoFillReady: Boolean
        get() = hasAllSmsOtpPermissions || isNotificationListenerEnabled

    val isCaptchaAssistantReady: Boolean
        get() = isAccessibilityServiceEnabled
}

object SystemStatusChecker {

    fun check(context: Context): SystemIntegrationStatus {
        return SystemIntegrationStatus(
            hasMicPermission = hasMicPermission(context),
            isImeEnabled = isVoiceKeyboardEnabled(context),
            isImeDefault = isVoiceKeyboardSelected(context),
            hasReceiveSmsPermission = hasReceiveSmsPermission(context),
            hasReadSmsPermission = hasReadSmsPermission(context),
            hasStorageAccessPermission = hasStorageAccess(context),
            isNotificationListenerEnabled = isNotificationListenerEnabled(context),
            isAccessibilityServiceEnabled = isAccessibilityServiceEnabled(context),
            isScreenReadingGranted = isScreenReadingGranted(),
            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations(context),
            hasSystemAutofillEnabled = hasSystemAutofillEnabled(context)
        )
    }

    fun hasMicPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun hasReceiveSmsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun hasReadSmsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun hasStorageAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        val component = ComponentName(context, BornoVoiceOtpNotificationService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm != null) {
                val granted = runCatching { nm.isNotificationListenerAccessGranted(component) }
                    .getOrDefault(false)
                if (granted) return true
            }
        }
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val shortName = component.flattenToShortString()
        val fullName = component.flattenToString()
        return flat.split(":").any { entry ->
            entry.equals(shortName, ignoreCase = true) || entry.equals(fullName, ignoreCase = true)
        }
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        if (BornoAccessibilityService.isConnected()) return true
        val enabled = Settings.Secure.getInt(
            context.contentResolver,
            Settings.Secure.ACCESSIBILITY_ENABLED,
            0
        ) == 1
        if (!enabled) return false
        val flat = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val component = ComponentName(context, BornoAccessibilityService::class.java)
        val shortName = component.flattenToShortString()
        val fullName = component.flattenToString()
        return flat.split(":").any { entry ->
            entry.equals(shortName, ignoreCase = true) || entry.equals(fullName, ignoreCase = true)
        }
    }

    fun isScreenReadingGranted(): Boolean {
        return ScreenReadingProjectionService.isProjectionActive()
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
    }

    fun hasSystemAutofillEnabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        val am = context.getSystemService(AutofillManager::class.java) ?: return true
        return runCatching {
            !am.isAutofillSupported || am.hasEnabledAutofillServices()
        }.getOrDefault(true)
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

    fun openInputMethodSettings(context: Context) {
        startSafely(context, Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
    }

    fun showInputMethodPicker(context: Context) {
        if (!isVoiceKeyboardEnabled(context)) {
            openInputMethodSettings(context)
            return
        }
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    }

    fun openStoragePermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val appIntent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            if (startSafely(context, appIntent)) return
            val generalIntent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            if (startSafely(context, generalIntent)) return
        }
        openAppDetailsSettings(context)
    }

    fun openNotificationListenerSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val detailIntent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(context, BornoVoiceOtpNotificationService::class.java).flattenToString()
                )
            }
            if (startSafely(context, detailIntent)) return
        }
        startSafely(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    fun openAccessibilitySettings(context: Context) {
        startSafely(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    @SuppressLint("BatteryLife")
    fun openBatteryOptimizationSettings(context: Context) {
        val directIntent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        )
        if (!startSafely(context, directIntent)) {
            startSafely(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        startSafely(context, intent)
    }

    fun openAutofillSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            if (startSafely(context, intent)) return
        }
        startSafely(context, Intent(Settings.ACTION_SETTINGS))
    }

    private fun startSafely(context: Context, intent: Intent): Boolean {
        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
