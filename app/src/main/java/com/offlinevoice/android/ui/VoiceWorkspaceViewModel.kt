package com.offlinevoice.android.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.offlinevoice.android.BornoVoiceApplication
import com.offlinevoice.android.util.ClipboardHelper
import com.offlinevoice.android.util.SystemIntegrationStatus
import com.offlinevoice.android.util.SystemStatusChecker
import com.offlinevoice.core.ModelFilesStatus
import com.offlinevoice.core.OfflineVoiceSessionController
import com.offlinevoice.core.VoiceMode
import com.offlinevoice.core.VoiceSessionState
import com.offlinevoice.core.VoiceSettings
import com.offlinevoice.core.keyboard.ClipboardItem
import com.offlinevoice.core.keyboard.KeyCornerStyle
import com.offlinevoice.core.keyboard.KeyboardHeightPreset
import com.offlinevoice.core.keyboard.KeyboardLanguageId
import com.offlinevoice.core.keyboard.KeyboardSettings
import com.offlinevoice.core.keyboard.OneHandedMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class WorkspaceTab(val label: String) {
    HOME("Voice"),
    SETTINGS("KB Settings")
}

enum class SettingsSection(val title: String) {
    MENU("Keyboard Settings"),
    LANGUAGES("Languages"),
    PREFERENCES("Preferences"),
    THEMES("Theme"),
    CLIPBOARD("Clipboard")
}

data class VoiceWorkspaceUiState(
    val showModelSetup: Boolean,
    val selectedTab: WorkspaceTab = WorkspaceTab.HOME,
    val settingsSection: SettingsSection = SettingsSection.MENU,
    val modelStatus: ModelFilesStatus,
    val settings: VoiceSettings = VoiceSettings(),
    val keyboardSettings: KeyboardSettings = KeyboardSettings(),
    val clipboardItems: List<ClipboardItem> = emptyList(),
    val customDictionaryCount: Int = 0,
    val systemStatus: SystemIntegrationStatus,
    val sessionState: VoiceSessionState = VoiceSessionState.Idle,
    val testPadText: String = "",
    val lastInferenceInfo: String? = null,
    val isImportingModels: Boolean = false,
    val importProgressMessage: String? = null,
    val isBackupBusy: Boolean = false,
    val lastBackupMessage: String? = null,
    val lastBackupFilePath: String? = null,
    val lastBackupSucceeded: Boolean = true,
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
            showModelSetup = !initialModelStatus.isReady,
            selectedTab = WorkspaceTab.HOME,
            modelStatus = initialModelStatus,
            keyboardSettings = container.keyboardPreferences.settings.value,
            clipboardItems = container.clipboardHistory.items.value,
            customDictionaryCount = container.userDictionary.words.value.size,
            systemStatus = SystemStatusChecker.check(appContext)
        )
    )
    val uiState: StateFlow<VoiceWorkspaceUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                container.modelFileManager.status,
                container.settingsRepository.settingsFlow,
                container.keyboardPreferences.settings,
                container.clipboardHistory.items,
                sessionController.state
            ) { modelStatus, voiceSettings, kbSettings, clips, sessionState ->
                Snapshot(modelStatus, voiceSettings, kbSettings, clips, sessionState)
            }.collect { snap ->
                _uiState.update { prev ->
                    prev.copy(
                        modelStatus = snap.modelStatus,
                        settings = snap.voiceSettings,
                        keyboardSettings = snap.kbSettings,
                        clipboardItems = snap.clips,
                        sessionState = snap.sessionState,
                        systemStatus = SystemStatusChecker.check(appContext)
                    )
                }
            }
        }
        viewModelScope.launch {
            container.userDictionary.words.collect { dict ->
                _uiState.update { it.copy(customDictionaryCount = dict.size) }
            }
        }
    }

    private data class Snapshot(
        val modelStatus: ModelFilesStatus,
        val voiceSettings: VoiceSettings,
        val kbSettings: KeyboardSettings,
        val clips: List<ClipboardItem>,
        val sessionState: VoiceSessionState
    )

    fun refreshSystemStatus() {
        container.clipboardHistory.syncSystemClipboard()
        val modelStatus = container.modelFileManager.refreshStatus()
        _uiState.update { prev ->
            prev.copy(
                modelStatus = modelStatus,
                systemStatus = SystemStatusChecker.check(appContext)
            )
        }
    }

    fun selectTab(tab: WorkspaceTab) {
        _uiState.update {
            it.copy(
                selectedTab = tab,
                settingsSection = if (tab == WorkspaceTab.SETTINGS) SettingsSection.MENU else it.settingsSection,
                showModelSetup = false,
                feedbackBanner = null
            )
        }
    }

    fun openSettingsSection(section: SettingsSection) {
        _uiState.update {
            it.copy(
                selectedTab = WorkspaceTab.SETTINGS,
                settingsSection = section,
                showModelSetup = false,
                feedbackBanner = null
            )
        }
    }

    fun navigateBackFromSettingsSection() {
        _uiState.update { it.copy(settingsSection = SettingsSection.MENU, feedbackBanner = null) }
    }

    fun openModelSetup() {
        _uiState.update { it.copy(showModelSetup = true, feedbackBanner = null) }
    }

    fun openHome() {
        _uiState.update { it.copy(showModelSetup = false, feedbackBanner = null) }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(feedbackBanner = null) }
    }

    // -------------------------------------------------------------------------
    // Offline Model Management
    // -------------------------------------------------------------------------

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

    // -------------------------------------------------------------------------
    // Offline Test Pad & Voice Capture
    // -------------------------------------------------------------------------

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
            is VoiceSessionState.Processing -> Unit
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
                    container.clipboardHistory.addClip(result.formattedText)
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
        container.clipboardHistory.addClip(text)
        _uiState.update { it.copy(feedbackBanner = "Test Pad text copied & saved to Clipboard.") }
    }

    fun copyModelPathToClipboard() {
        val path = _uiState.value.modelStatus.directoryPath
        ClipboardHelper.copyText(appContext, "Whisper Model Folder", path)
        _uiState.update { it.copy(feedbackBanner = "Copied model path: $path") }
    }

    // -------------------------------------------------------------------------
    // Offline Voice Formatting Settings
    // -------------------------------------------------------------------------

    fun setAutoPunctuation(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setAutoPunctuation(enabled) }
    }

    fun setAutoCopyToClipboard(enabled: Boolean) {
        viewModelScope.launch { container.settingsRepository.setAutoCopyToClipboard(enabled) }
    }

    // -------------------------------------------------------------------------
    // Theme Gallery & Key Design Customization
    // -------------------------------------------------------------------------

    fun selectTheme(themeId: String) {
        container.keyboardPreferences.selectTheme(themeId)
    }

    fun setShowKeyBorders(enabled: Boolean) {
        container.keyboardPreferences.updateKeyDesign { it.copy(showKeyBorders = enabled) }
    }

    fun setKeyCornerStyle(style: KeyCornerStyle) {
        container.keyboardPreferences.updateKeyDesign {
            it.copy(cornerStyle = style, cornerRadiusDp = style.radiusDp)
        }
    }

    fun setKeyCornerRadiusDp(radiusDp: Float) {
        val clamped = radiusDp.coerceIn(0f, 20f)
        val nearestStyle = when {
            clamped <= 4.5f -> KeyCornerStyle.SQUARE
            clamped >= 14f -> KeyCornerStyle.PILL
            else -> KeyCornerStyle.ROUNDED
        }
        container.keyboardPreferences.updateKeyDesign {
            it.copy(cornerStyle = nearestStyle, cornerRadiusDp = clamped)
        }
    }

    fun setShowKeyShadow(enabled: Boolean) {
        container.keyboardPreferences.updateKeyDesign { it.copy(showKeyShadow = enabled) }
    }

    fun setBackgroundBlur(radius: Float) {
        container.keyboardPreferences.updateKeyDesign { it.copy(backgroundBlurRadius = radius.coerceIn(0f, 25f)) }
    }

    fun setBackgroundDimOpacity(opacity: Float) {
        container.keyboardPreferences.updateKeyDesign { it.copy(backgroundDimOpacity = opacity.coerceIn(0f, 0.9f)) }
    }

    fun importCustomBackgroundPhoto(uri: Uri) {
        viewModelScope.launch {
            val savedPath = container.keyboardPreferences.saveCustomBackgroundImage(uri)
            _uiState.update {
                it.copy(
                    feedbackBanner = if (savedPath != null) {
                        "Custom keyboard background applied."
                    } else {
                        "Unable to load selected image."
                    }
                )
            }
        }
    }

    fun clearCustomBackgroundPhoto() {
        container.keyboardPreferences.clearCustomBackgroundImage()
        _uiState.update { it.copy(feedbackBanner = "Custom keyboard background removed.") }
    }

    // -------------------------------------------------------------------------
    // Clipboard Manager Actions
    // -------------------------------------------------------------------------

    fun syncClipboard() {
        container.clipboardHistory.syncSystemClipboard()
    }

    fun addManualClip(text: String) {
        if (text.isBlank()) return
        container.clipboardHistory.addClip(text)
    }

    fun togglePinClip(id: String) {
        container.clipboardHistory.togglePin(id)
    }

    fun deleteClip(id: String) {
        container.clipboardHistory.deleteClip(id)
    }

    fun clearUnpinnedClips() {
        container.clipboardHistory.clearUnpinned()
    }

    fun copyClipToSystem(text: String) {
        ClipboardHelper.copyText(appContext, "BornoVoice Clip", text)
        _uiState.update { it.copy(feedbackBanner = "Clip copied to clipboard.") }
    }

    // -------------------------------------------------------------------------
    // Dedicated Keyboard Settings
    // -------------------------------------------------------------------------

    fun setAllCapsLock(enabled: Boolean) {
        container.keyboardPreferences.setAllCapsLock(enabled)
    }

    fun setShowNumberRow(enabled: Boolean) {
        container.keyboardPreferences.updateSettings { it.copy(showNumberRow = enabled) }
    }

    fun setShowCommaKey(enabled: Boolean) {
        container.keyboardPreferences.updateSettings { it.copy(showCommaKey = enabled) }
    }

    fun setShowPeriodKey(enabled: Boolean) {
        container.keyboardPreferences.updateSettings { it.copy(showPeriodKey = enabled) }
    }

    fun setLongPressForSymbols(enabled: Boolean) {
        container.keyboardPreferences.updateSettings { it.copy(longPressForSymbols = enabled) }
    }

    fun setShowSuggestionStrip(enabled: Boolean) {
        container.keyboardPreferences.updateSettings { it.copy(showSuggestionStrip = enabled) }
    }

    fun setKeypressSoundEnabled(enabled: Boolean) {
        container.keyboardPreferences.updateSettings { it.copy(keypressSoundEnabled = enabled) }
    }

    fun setKeypressSoundVolume(volume: Float) {
        container.keyboardPreferences.updateSettings { it.copy(keypressSoundVolume = volume.coerceIn(0f, 1f)) }
    }

    fun setHapticEnabled(enabled: Boolean) {
        container.keyboardPreferences.updateSettings { it.copy(hapticEnabled = enabled) }
    }

    fun setHapticIntensity(intensity: Float) {
        container.keyboardPreferences.updateSettings { it.copy(hapticIntensity = intensity.coerceIn(0f, 1f)) }
    }

    fun setKeyPopupEnabled(enabled: Boolean) {
        container.keyboardPreferences.updateSettings { it.copy(keyPopupEnabled = enabled) }
    }

    fun setAutoCapitalization(enabled: Boolean) {
        container.keyboardPreferences.updateSettings { it.copy(autoCapitalization = enabled) }
    }

    fun setDoubleSpacePeriod(enabled: Boolean) {
        container.keyboardPreferences.updateSettings { it.copy(doubleSpacePeriod = enabled) }
    }

    fun setLongPressDelayMs(delayMs: Int) {
        container.keyboardPreferences.updateSettings { it.copy(longPressDelayMs = delayMs.coerceIn(150, 500)) }
    }

    fun setSwipeDeleteEnabled(enabled: Boolean) {
        container.keyboardPreferences.updateSettings { it.copy(swipeDeleteEnabled = enabled) }
    }

    fun setSpacebarCursorControl(enabled: Boolean) {
        container.keyboardPreferences.updateSettings { it.copy(spacebarCursorControl = enabled) }
    }

    fun setKeyboardHeightPreset(preset: KeyboardHeightPreset) {
        container.keyboardPreferences.updateSettings {
            it.copy(heightPreset = preset, keyboardHeightDp = 0, customRowHeightDp = 0)
        }
    }

    fun setOneHandedMode(mode: OneHandedMode) {
        container.keyboardPreferences.updateSettings {
            it.copy(
                oneHandedMode = mode,
                isFloatingMode = false,
                customWidthFraction = 1.0f,
                floatingWidthFraction = 1.0f,
                floatingOffsetXDp = 0,
                floatingBottomLiftDp = 0
            )
        }
    }

    fun resetKeyboardPositionAndSize() {
        container.keyboardPreferences.resetPositionAndSize()
    }

    // -------------------------------------------------------------------------
    // JSON Backup & Restore (SAF)
    // -------------------------------------------------------------------------

    fun exportBackupToUri(uri: Uri) {
        if (_uiState.value.isBackupBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBackupBusy = true, lastBackupMessage = null) }
            val result = container.backupManager.exportToUri(uri)
            _uiState.update {
                it.copy(
                    isBackupBusy = false,
                    lastBackupSucceeded = result.success,
                    lastBackupMessage = result.message,
                    lastBackupFilePath = result.filePathDisplay
                )
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        if (_uiState.value.isBackupBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBackupBusy = true, lastBackupMessage = null) }
            val result = container.backupManager.importFromUri(uri)
            _uiState.update {
                it.copy(
                    isBackupBusy = false,
                    lastBackupSucceeded = result.success,
                    lastBackupMessage = result.message,
                    lastBackupFilePath = result.filePathDisplay
                )
            }
        }
    }

    fun toggleLanguageEnabled(language: KeyboardLanguageId, enabled: Boolean) {
        container.keyboardPreferences.toggleLanguageEnabled(language, enabled)
    }

    fun setActiveLanguage(language: KeyboardLanguageId) {
        container.keyboardPreferences.setActiveLanguage(language)
    }

    override fun onCleared() {
        super.onCleared()
        sessionController.cancel()
    }
}
