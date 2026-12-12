package com.offlinevoice.android.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.offlinevoice.android.BornoVoiceApplication
import com.offlinevoice.android.accessibility.VoiceAccessibilityService
import com.offlinevoice.android.overlay.FloatingMicOverlayService
import com.offlinevoice.android.util.ClipboardHelper
import com.offlinevoice.android.util.SystemIntegrationStatus
import com.offlinevoice.android.util.SystemStatusChecker
import com.offlinevoice.core.ModelFilesStatus
import com.offlinevoice.core.OfflineVoiceSessionController
import com.offlinevoice.core.VoiceMode
import com.offlinevoice.core.VoiceSessionState
import com.offlinevoice.core.VoiceSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class WorkspaceScreen {
    MODEL_SETUP,
    HOME
}

data class VoiceWorkspaceUiState(
    val currentScreen: WorkspaceScreen,
    val modelStatus: ModelFilesStatus,
    val settings: VoiceSettings = VoiceSettings(),
    val systemStatus: SystemIntegrationStatus,
    val sessionState: VoiceSessionState = VoiceSessionState.Idle,
    val testPadText: String = "",
    val lastInferenceInfo: String? = null,
    val isImportingModels: Boolean = false,
    val importProgressMessage: String? = null,
    val feedbackBanner: String? = null
)

class VoiceWorkspaceViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val container = BornoVoiceApplication.container(appContext)

    private val sessionController = OfflineVoiceSessionController(
        audioCapture = container.audioRecorder,
        recognizer = container.whisperEngine,
        scope = viewModelScope
    )

    private val initialModelStatus = container.modelFileManager.refreshStatus()

    private val _uiState = MutableStateFlow(
        VoiceWorkspaceUiState(
            currentScreen = if (initialModelStatus.isReady) {
                WorkspaceScreen.HOME
            } else {
                WorkspaceScreen.MODEL_SETUP
            },
            modelStatus = initialModelStatus,
            systemStatus = SystemStatusChecker.check(
                appContext,
                FloatingMicOverlayService.isRunning.value
            )
        )
    )
    val uiState: StateFlow<VoiceWorkspaceUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                container.modelFileManager.status,
                container.settingsRepository.settingsFlow,
                sessionController.state,
                FloatingMicOverlayService.isRunning,
                VoiceAccessibilityService.isRunning
            ) { modelStatus, settings, sessionState, overlayRunning, _ ->
                Triple(modelStatus, settings, Pair(sessionState, overlayRunning))
            }.collect { (modelStatus, settings, pair) ->
                val (sessionState, overlayRunning) = pair
                _uiState.update { prev ->
                    prev.copy(
                        modelStatus = modelStatus,
                        settings = settings,
                        sessionState = sessionState,
                        systemStatus = SystemStatusChecker.check(appContext, overlayRunning)
                    )
                }
            }
        }
    }

    fun refreshSystemStatus() {
        val modelStatus = container.modelFileManager.refreshStatus()
        _uiState.update { prev ->
            prev.copy(
                modelStatus = modelStatus,
                systemStatus = SystemStatusChecker.check(
                    appContext,
                    FloatingMicOverlayService.isRunning.value
                )
            )
        }
    }

    fun openModelSetup() {
        _uiState.update { it.copy(currentScreen = WorkspaceScreen.MODEL_SETUP, feedbackBanner = null) }
    }

    fun openHome() {
        _uiState.update { it.copy(currentScreen = WorkspaceScreen.HOME, feedbackBanner = null) }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(feedbackBanner = null) }
    }

    fun copyModelsFromAssets() {
        if (_uiState.value.isImportingModels) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImportingModels = true,
                    importProgressMessage = "Checking APK assets/models/…",
                    feedbackBanner = null
                )
            }
            val result = container.modelFileManager.copyModelsFromAssets { progress ->
                _uiState.update { it.copy(importProgressMessage = progress) }
            }
            container.whisperEngine.invalidateCache()
            _uiState.update {
                it.copy(
                    isImportingModels = false,
                    importProgressMessage = null,
                    modelStatus = result.status,
                    feedbackBanner = result.message
                )
            }
        }
    }

    fun importModelFiles(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.isImportingModels) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImportingModels = true,
                    importProgressMessage = "Importing selected ONNX files…",
                    feedbackBanner = null
                )
            }
            val result = container.modelFileManager.importFromUris(uris) { progress ->
                _uiState.update { it.copy(importProgressMessage = progress) }
            }
            container.whisperEngine.invalidateCache()
            _uiState.update {
                it.copy(
                    isImportingModels = false,
                    importProgressMessage = null,
                    modelStatus = result.status,
                    feedbackBanner = result.message
                )
            }
        }
    }

    fun importModelFolder(treeUri: Uri) {
        if (_uiState.value.isImportingModels) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImportingModels = true,
                    importProgressMessage = "Scanning folder for Whisper ONNX files…",
                    feedbackBanner = null
                )
            }
            val result = container.modelFileManager.importFromTreeUri(treeUri) { progress ->
                _uiState.update { it.copy(importProgressMessage = progress) }
            }
            container.whisperEngine.invalidateCache()
            _uiState.update {
                it.copy(
                    isImportingModels = false,
                    importProgressMessage = null,
                    modelStatus = result.status,
                    feedbackBanner = result.message
                )
            }
        }
    }

    fun rescanModelDirectory() {
        val status = container.modelFileManager.refreshStatus()
        container.whisperEngine.invalidateCache()
        _uiState.update {
            it.copy(
                modelStatus = status,
                feedbackBanner = if (status.isReady) {
                    "All 3 Whisper ONNX files verified and ready."
                } else {
                    "Missing ${status.missingFileNames.size} file(s): ${status.missingFileNames.joinToString(", ")}"
                }
            )
        }
    }

    fun onMicButtonPressed(mode: VoiceMode) {
        val currentSession = _uiState.value.sessionState
        when (currentSession) {
            is VoiceSessionState.Listening -> {
                if (currentSession.mode == mode) {
                    stopAndTranscribeIntoTestPad()
                } else {
                    sessionController.cancel()
                    sessionController.startListening(mode)
                }
            }
            is VoiceSessionState.Processing -> {
                // Local inference in progress
            }
            is VoiceSessionState.Idle,
            is VoiceSessionState.Error -> {
                sessionController.clearError()
                sessionController.startListening(mode)
            }
        }
    }

    fun cancelListening() {
        sessionController.cancel()
    }

    private fun stopAndTranscribeIntoTestPad() {
        val settings = _uiState.value.settings
        sessionController.stopAndTranscribe(
            settings = settings,
            onResult = { result ->
                _uiState.update { prev ->
                    val existing = prev.testPadText
                    val spacer = if (existing.isNotEmpty() && !existing.last().isWhitespace()) " " else ""
                    val updatedText = existing + spacer + result.formattedText
                    prev.copy(
                        testPadText = updatedText,
                        lastInferenceInfo = "${result.mode.shortLabel} · ${result.inferenceDurationMs} ms"
                    )
                }
                if (settings.autoCopyToClipboard) {
                    ClipboardHelper.copyText(appContext, "BornoVoice", result.formattedText)
                    _uiState.update { it.copy(feedbackBanner = "Copied offline result to clipboard.") }
                }
            }
        )
    }

    fun updateTestPadText(newText: String) {
        _uiState.update { it.copy(testPadText = newText) }
    }

    fun clearTestPad() {
        _uiState.update { it.copy(testPadText = "", lastInferenceInfo = null) }
    }

    fun copyTestPadToClipboard() {
        val text = _uiState.value.testPadText
        if (text.isBlank()) return
        ClipboardHelper.copyText(appContext, "BornoVoice Test Pad", text)
        _uiState.update { it.copy(feedbackBanner = "Test Pad text copied to clipboard.") }
    }

    fun copyModelPathToClipboard() {
        val path = _uiState.value.modelStatus.directoryPath
        ClipboardHelper.copyText(appContext, "Whisper Model Folder", path)
        _uiState.update { it.copy(feedbackBanner = "Copied model path: $path") }
    }

    fun setAutoPunctuation(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setAutoPunctuation(enabled)
        }
    }

    fun setAutoCopyToClipboard(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setAutoCopyToClipboard(enabled)
        }
    }

    fun toggleFloatingBubble(shouldRun: Boolean) {
        if (shouldRun) {
            val started = FloatingMicOverlayService.start(appContext)
            if (!started) {
                SystemStatusChecker.openOverlayPermissionSettings(appContext)
            }
        } else {
            FloatingMicOverlayService.stop(appContext)
        }
        refreshSystemStatus()
    }

    override fun onCleared() {
        super.onCleared()
        sessionController.cancel()
    }
}
