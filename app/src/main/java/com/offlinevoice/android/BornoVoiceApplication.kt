package com.offlinevoice.android

import android.app.Application
import android.content.Context
import com.offlinevoice.android.audio.AndroidAudioRecorder
import com.offlinevoice.android.data.ClipboardHistoryStore
import com.offlinevoice.android.data.KeyboardBackupManager
import com.offlinevoice.android.data.KeyboardPreferencesRepository
import com.offlinevoice.android.data.UserDictionaryStore
import com.offlinevoice.android.data.VoiceSettingsRepository
import com.offlinevoice.android.engine.SherpaWhisperEngine
import com.offlinevoice.android.model.ModelFileManager

/**
 * Shared singleton container so MainActivity and VoiceKeyboardIME reuse a single Whisper ONNX
 * recognizer instance, model manager, clipboard store, custom dictionary, backup manager, and settings.
 */
class VoiceAppContainer(context: Context) {
    private val appContext = context.applicationContext

    val modelFileManager: ModelFileManager = ModelFileManager(appContext)
    val settingsRepository: VoiceSettingsRepository = VoiceSettingsRepository(appContext)
    val keyboardPreferences: KeyboardPreferencesRepository = KeyboardPreferencesRepository(appContext)
    val clipboardHistory: ClipboardHistoryStore = ClipboardHistoryStore(appContext)
    val userDictionary: UserDictionaryStore = UserDictionaryStore(appContext)
    val backupManager: KeyboardBackupManager = KeyboardBackupManager(
        context = appContext,
        keyboardPreferences = keyboardPreferences,
        userDictionary = userDictionary,
        clipboardHistory = clipboardHistory
    )
    val audioRecorder: AndroidAudioRecorder = AndroidAudioRecorder(appContext)
    val whisperEngine: SherpaWhisperEngine = SherpaWhisperEngine(modelFileManager)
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
