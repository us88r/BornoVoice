package com.offlinevoice.core.keyboard

import java.util.Locale

/**
 * Pure-Kotlin Backspace routing policy that inspects [EditorInfo.inputType], host `packageName`,
 * and OTP classification to decide when raw hardware `KEYCODE_DEL` events MUST be sent instead
 * of relying solely on `InputConnection.deleteSurroundingText(1, 0)`.
 */
object SmartBackspacePolicy {

    const val TYPE_MASK_CLASS = 0x0000000F
    const val TYPE_MASK_VARIATION = 0x00000FF0
    const val TYPE_NULL = 0x00000000
    const val TYPE_CLASS_TEXT = 0x00000001
    const val TYPE_CLASS_NUMBER = 0x00000002
    const val TYPE_CLASS_PHONE = 0x00000003

    const val TYPE_NUMBER_VARIATION_PASSWORD = 0x00000010
    const val TYPE_TEXT_VARIATION_PASSWORD = 0x00000080
    const val TYPE_TEXT_VARIATION_VISIBLE_PASSWORD = 0x00000090
    const val TYPE_TEXT_VARIATION_WEB_EDIT_TEXT = 0x000000A0
    const val TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS = 0x000000D0
    const val TYPE_TEXT_VARIATION_WEB_PASSWORD = 0x000000E0

    private val BROWSER_PACKAGES = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "org.chromium.webview_shell",
        "com.google.android.webview",
        "com.android.webview",
        "com.android.browser",
        "org.mozilla.firefox",
        "org.mozilla.firefox_beta",
        "org.mozilla.fenix",
        "org.mozilla.focus",
        "com.sec.android.app.sbrowser",
        "com.microsoft.emmx",
        "com.brave.browser",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.duckduckgo.mobile.android",
        "com.vivaldi.browser",
        "com.kiwibrowser.browser",
        "com.UCMobile.intl",
        "com.ecosia.android",
        "com.yandex.browser",
        "com.mi.globalbrowser"
    )

    fun isBrowserOrWebViewPackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        val lower = packageName.lowercase(Locale.ROOT)
        return lower in BROWSER_PACKAGES ||
            lower.contains("chrome") ||
            lower.contains("webview") ||
            lower.contains("browser") ||
            lower.contains("firefox")
    }

    fun isWebInput(inputType: Int, packageName: String?): Boolean {
        val inputClass = inputType and TYPE_MASK_CLASS
        val variation = inputType and TYPE_MASK_VARIATION
        val hasWebVariation = inputClass == TYPE_CLASS_TEXT && (
            variation == TYPE_TEXT_VARIATION_WEB_EDIT_TEXT ||
                variation == TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                variation == TYPE_TEXT_VARIATION_WEB_PASSWORD
            )
        return hasWebVariation || isBrowserOrWebViewPackage(packageName)
    }

    fun isPasswordInput(inputType: Int): Boolean {
        val inputClass = inputType and TYPE_MASK_CLASS
        val variation = inputType and TYPE_MASK_VARIATION
        return (inputClass == TYPE_CLASS_TEXT && (
            variation == TYPE_TEXT_VARIATION_PASSWORD ||
                variation == TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == TYPE_TEXT_VARIATION_WEB_PASSWORD
            )) || (inputClass == TYPE_CLASS_NUMBER && variation == TYPE_NUMBER_VARIATION_PASSWORD)
    }

    fun isNumericOrPhoneOrOtp(inputType: Int, isOtpField: Boolean): Boolean {
        if (isOtpField) return true
        val inputClass = inputType and TYPE_MASK_CLASS
        return inputClass == TYPE_CLASS_NUMBER || inputClass == TYPE_CLASS_PHONE
    }

    /**
     * Returns `true` when Backspace MUST always dispatch raw `KEYCODE_DEL` events
     * (`sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)` / `ACTION_DOWN` + `ACTION_UP`) instead of
     * relying on `deleteSurroundingText(1, 0)`.
     */
    fun shouldAlwaysUseRawDeleteKey(
        inputType: Int,
        packageName: String?,
        isOtpField: Boolean
    ): Boolean {
        if (inputType == TYPE_NULL || SmartEnterAction.isTerminalPackage(packageName)) {
            return true
        }
        return isWebInput(inputType, packageName) ||
            isPasswordInput(inputType) ||
            isNumericOrPhoneOrOtp(inputType, isOtpField)
    }
}
