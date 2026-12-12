package com.offlinevoice.android

import android.app.Application
import android.content.Context
import com.offlinevoice.android.audio.AndroidAudioRecorder
import com.offlinevoice.android.data.VoiceSettingsRepository
import com.offlinevoice.android.engine.SherpaWhisperEngine
import com.offlinevoice.android.model.ModelFileManager

/**
 * Shared singleton container so MainActivity, VoiceKeyboardIME, and FloatingMicOverlayService
 * reuse a single Whisper ONNX recognizer instance, model manager, and settings repository.
 */
class VoiceAppContainer(context: Context) {
    private val appContext = context.applicationContext

    val modelFileManager: ModelFileManager = ModelFileManager(appContext)
    val settingsRepository: VoiceSettingsRepository = VoiceSettingsRepository(appContext)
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
