package com.offlinevoice.android

import android.app.Application
import android.content.Context
import com.offlinevoice.android.data.BornoVoiceDataBackupManager
import com.offlinevoice.android.data.ClipboardHistoryStore
import com.offlinevoice.android.data.KeyboardPreferencesRepository
import com.offlinevoice.android.data.OtpInboxStore
import com.offlinevoice.android.data.ScreenCaptchaStore
import com.offlinevoice.android.data.UserDictionaryStore
import com.offlinevoice.android.data.VoiceSettingsRepository
import com.offlinevoice.android.ime.KeyboardFeedbackHelper
import com.offlinevoice.android.translate.OnDeviceTranslationEngine

/**
 * Shared singleton container so MainActivity and VoiceKeyboardIME share keyboard preferences,
 * unlimited-pin clipboard history, custom suggestion dictionary, dedicated 5-minute JSON folder
 * auto-backup (`BornoVoice/Clipboard/` & `BornoVoice/Suggestion/`), sound feedback engine,
 * on-device ML Kit offline translation engine, live OTP inbox store, and formatting settings.
 */
class VoiceAppContainer(context: Context) {
    private val appContext = context.applicationContext

    val settingsRepository: VoiceSettingsRepository = VoiceSettingsRepository(appContext)
    val keyboardPreferences: KeyboardPreferencesRepository = KeyboardPreferencesRepository(appContext)
    val clipboardHistory: ClipboardHistoryStore = ClipboardHistoryStore(appContext)
    val userDictionary: UserDictionaryStore = UserDictionaryStore(appContext)
    val otpInboxStore: OtpInboxStore = OtpInboxStore()
    val screenCaptchaStore: ScreenCaptchaStore = ScreenCaptchaStore()
    val feedbackHelper: KeyboardFeedbackHelper = KeyboardFeedbackHelper(appContext)
    val translationEngine: OnDeviceTranslationEngine = OnDeviceTranslationEngine()
    val dataBackupManager: BornoVoiceDataBackupManager = BornoVoiceDataBackupManager(
        context = appContext,
        clipboardHistory = clipboardHistory,
        userDictionary = userDictionary
    )
}

class BornoVoiceApplication : Application() {
    lateinit var container: VoiceAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = VoiceAppContainer(this)
    }

    companion object {
        fun container(context: Context): VoiceAppContainer {
            val app = context.applicationContext as BornoVoiceApplication
            return app.container
        }
    }
}
