package com.offlinevoice.android.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.offlinevoice.android.BornoVoiceApplication
import com.offlinevoice.android.util.ClipboardHelper
import com.offlinevoice.android.util.SystemIntegrationStatus
import com.offlinevoice.android.util.SystemStatusChecker
import com.offlinevoice.android.voice.AndroidSpeechRecognizerController
import com.offlinevoice.core.VoiceMode
import com.offlinevoice.core.VoiceSessionState
import com.offlinevoice.core.VoiceSettings
import com.offlinevoice.core.keyboard.AddCustomWordResult
import com.offlinevoice.core.keyboard.ClipboardItem
import com.offlinevoice.core.keyboard.KeyCornerStyle
import com.offlinevoice.core.keyboard.KeyboardHeightPreset
import com.offlinevoice.core.keyboard.KeyboardLanguageId
import com.offlinevoice.core.keyboard.KeyboardSettings
import com.offlinevoice.core.keyboard.KeypressSoundCatalog
import com.offlinevoice.core.keyboard.OneHandedMode
import com.offlinevoice.core.keyboard.OutputScriptStyle
import com.offlinevoice.core.keyboard.TranslationLanguageCatalog
import com.offlinevoice.core.keyboard.TransliterationEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    CLIPBOARD("Clipboard"),
    SUGGESTIONS("Suggestions"),
    PERMISSIONS("Permissions")
}

data class VoiceWorkspaceUiState(
    val selectedTab: WorkspaceTab = WorkspaceTab.HOME,
    val settingsSection: SettingsSection = SettingsSection.MENU,
    val settings: VoiceSettings = VoiceSettings(),
    val keyboardSettings: KeyboardSettings = KeyboardSettings(),
    val clipboardItems: List<ClipboardItem> = emptyList(),
    val learnedWords: Map<String, Int> = emptyMap(),
    val customDictionaryCount: Int = 0,
    val deletedWordsCount: Int = 0,
    val systemStatus: SystemIntegrationStatus,
    val sessionState: VoiceSessionState = VoiceSessionState.Idle,
    val testPadText: String = "",
    val lastInferenceInfo: String? = null,
    val voiceTranslationStatus: String? = null,
    val clipboardFilePath: String = "",
    val suggestionFilePath: String = "",
    val lastAutoSaveMs: Long? = null,
    val isClipboardBackupBusy: Boolean = false,
    val clipboardBackupMessage: String? = null,
    val clipboardBackupSucceeded: Boolean = true,
    val isSuggestionBackupBusy: Boolean = false,
    val suggestionBackupMessage: String? = null,
    val suggestionBackupSucceeded: Boolean = true,
    val customWordFeedback: String? = null,
    val customWordFeedbackIsError: Boolean = false,
    val feedbackBanner: String? = null
)

class VoiceWorkspaceViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val container = BornoVoiceApplication.container(appContext)

    private val speechController = AndroidSpeechRecognizerController(
        context = appContext,
        scope = viewModelScope
    )

    // Tracks committed test pad text during continuous live streaming so partial text updates cleanly
    private var liveCommittedPadPrefix: String = ""

    private val _uiState = MutableStateFlow(
        VoiceWorkspaceUiState(
            selectedTab = WorkspaceTab.HOME,
            keyboardSettings = container.keyboardPreferences.settings.value,
            clipboardItems = container.clipboardHistory.items.value,
            learnedWords = container.userDictionary.words.value,
            customDictionaryCount = container.userDictionary.words.value.size,
            deletedWordsCount = container.userDictionary.deletedWords.value.size,
            systemStatus = SystemStatusChecker.check(appContext),
            clipboardFilePath = container.dataBackupManager.clipboardFilePath,
            suggestionFilePath = container.dataBackupManager.suggestionFilePath,
            lastAutoSaveMs = container.dataBackupManager.lastAutoSaveMs.value
        )
    )
    val uiState: StateFlow<VoiceWorkspaceUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                container.settingsRepository.settingsFlow,
                container.keyboardPreferences.settings,
                container.clipboardHistory.items,
                speechController.state
            ) { voiceSettings, kbSettings, clips, sessionState ->
                Snapshot(voiceSettings, kbSettings, clips, sessionState)
            }.collect { snap ->
                _uiState.update { prev ->
                    prev.copy(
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
            combine(
                container.userDictionary.words,
                container.userDictionary.deletedWords,
                container.dataBackupManager.lastAutoSaveMs
            ) { dict, deleted, autoSaveMs ->
                Triple(dict, deleted, autoSaveMs)
            }.collect { (dict, deleted, autoSaveMs) ->
                _uiState.update {
                    it.copy(
                        learnedWords = dict,
                        customDictionaryCount = dict.size,
                        deletedWordsCount = deleted.size,
                        lastAutoSaveMs = autoSaveMs
                    )
                }
            }
        }
    }

    private data class Snapshot(
        val voiceSettings: VoiceSettings,
        val kbSettings: KeyboardSettings,
        val clips: List<ClipboardItem>,
        val sessionState: VoiceSessionState
    )

    private var statusRecheckJob: Job? = null

    fun refreshSystemStatus() {
        container.clipboardHistory.syncSystemClipboard()
        val status = SystemStatusChecker.check(appContext)
        if (status.hasStorageAccessPermission) {
            container.dataBackupManager.syncToPublicStorageIfReady()
        }
        _uiState.update { prev ->
            prev.copy(
                systemStatus = status,
                clipboardItems = container.clipboardHistory.items.value,
                learnedWords = container.userDictionary.words.value,
                customDictionaryCount = container.userDictionary.words.value.size,
                deletedWordsCount = container.userDictionary.deletedWords.value.size,
                clipboardFilePath = container.dataBackupManager.clipboardFilePath,
                suggestionFilePath = container.dataBackupManager.suggestionFilePath
            )
        }

        // Re-check once after a brief delay because some OEMs (Xiaomi/HyperOS/MIUI/Samsung)
        // commit battery optimization toggles slightly after ON_RESUME fires.
        statusRecheckJob?.cancel()
        statusRecheckJob = viewModelScope.launch {
            kotlinx.coroutines.delay(350L)
            val refreshed = SystemStatusChecker.check(appContext)
            if (!status.hasStorageAccessPermission && refreshed.hasStorageAccessPermission) {
                container.dataBackupManager.syncToPublicStorageIfReady()
            }
            _uiState.update { prev ->
                prev.copy(
                    systemStatus = refreshed,
                    clipboardFilePath = container.dataBackupManager.clipboardFilePath,
                    suggestionFilePath = container.dataBackupManager.suggestionFilePath
                )
            }
        }
    }

    fun selectTab(tab: WorkspaceTab) {
        _uiState.update {
            it.copy(
                selectedTab = tab,
                settingsSection = if (tab == WorkspaceTab.SETTINGS) SettingsSection.MENU else it.settingsSection,
                feedbackBanner = null
            )
        }
    }

    fun openSettingsSection(section: SettingsSection) {
        _uiState.update {
            it.copy(
                selectedTab = WorkspaceTab.SETTINGS,
                settingsSection = section,
                feedbackBanner = null
            )
        }
        if (section == SettingsSection.PERMISSIONS ||
            section == SettingsSection.CLIPBOARD ||
            section == SettingsSection.SUGGESTIONS
        ) {
            refreshSystemStatus()
        }
    }

    fun navigateBackFromSettingsSection() {
        _uiState.update { it.copy(settingsSection = SettingsSection.MENU, feedbackBanner = null) }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(feedbackBanner = null) }
    }

    // -------------------------------------------------------------------------
    // Continuous Live Voice Typing (Bangla & English)
    // -------------------------------------------------------------------------

    fun onMicButtonPressed(mode: VoiceMode) {
        val currentSession = _uiState.value.sessionState
        when (currentSession) {
            is VoiceSessionState.Listening -> {
                if (currentSession.mode == mode) {
                    speechController.stopListening()
                } else {
                    speechController.cancel()
                    startVoiceCapture(mode)
                }
            }
            is VoiceSessionState.Processing -> {
                speechController.stopListening()
            }
            is VoiceSessionState.Idle,
            is VoiceSessionState.Error -> {
                speechController.clearError()
                startVoiceCapture(mode)
            }
        }
    }

    fun setVoiceTargetLanguage(code: String) {
        container.keyboardPreferences.setVoiceTargetLanguage(code)
    }

    fun setVoiceOutputScriptStyle(style: OutputScriptStyle) {
        container.keyboardPreferences.setVoiceOutputScriptStyle(style)
    }

    fun cancelListening() {
        speechController.cancel()
        _uiState.update { it.copy(testPadText = liveCommittedPadPrefix, voiceTranslationStatus = null) }
    }

    private fun startVoiceCapture(mode: VoiceMode) {
        liveCommittedPadPrefix = _uiState.value.testPadText
        _uiState.update { it.copy(voiceTranslationStatus = null) }
        speechController.startContinuousListening(
            mode = mode,
            settingsProvider = { _uiState.value.settings },
            onPartialResult = { partial ->
                val kb = _uiState.value.keyboardSettings
                _uiState.update { prev ->
                    if (partial.isBlank()) {
                        prev.copy(testPadText = liveCommittedPadPrefix)
                    } else {
                        val displayPartial = if (
                            kb.voiceTargetLanguageCode == TranslationLanguageCatalog.AUTO_CODE &&
                            kb.voiceOutputScriptStyle == OutputScriptStyle.ROMANIZED
                        ) {
                            TransliterationEngine.toPhoneticRomanized(partial)
                        } else {
                            partial
                        }
                        val spacer = if (liveCommittedPadPrefix.isNotEmpty() && !liveCommittedPadPrefix.last().isWhitespace()) " " else ""
                        prev.copy(testPadText = liveCommittedPadPrefix + spacer + displayPartial)
                    }
                }
            },
            onSegmentResult = { result ->
                viewModelScope.launch {
                    val settings = _uiState.value.settings
                    val kb = _uiState.value.keyboardSettings
                    val targetCode = kb.voiceTargetLanguageCode
                    val scriptStyle = kb.voiceOutputScriptStyle

                    val finalText: String
                    val infoLabel: String
                    if (targetCode != TranslationLanguageCatalog.AUTO_CODE || scriptStyle == OutputScriptStyle.ROMANIZED) {
                        val outcome = container.translationEngine.translate(
                            text = result.formattedText,
                            sourceCode = TranslationLanguageCatalog.AUTO_CODE,
                            targetCode = targetCode,
                            scriptStyle = scriptStyle,
                            onStatus = { status ->
                                _uiState.update { it.copy(voiceTranslationStatus = status) }
                            }
                        )
                        finalText = outcome.translatedText.ifBlank { result.formattedText }
                        val srcOpt = TranslationLanguageCatalog.byCode(outcome.detectedSourceCode)
                        val tgtOpt = TranslationLanguageCatalog.byCode(outcome.targetCode)
                        val scriptSuffix = if (outcome.appliedStyle == OutputScriptStyle.ROMANIZED) {
                            " (${tgtOpt.romanizedLabel})"
                        } else {
                            ""
                        }
                        infoLabel = outcome.errorMessage
                            ?: "${srcOpt.shortCode} → ${tgtOpt.shortCode}$scriptSuffix · Offline (${result.inferenceDurationMs} ms)"
                    } else {
                        finalText = result.formattedText
                        infoLabel = "${result.mode.shortLabel} · Live (${result.inferenceDurationMs} ms)"
                    }

                    val spacer = if (liveCommittedPadPrefix.isNotEmpty() && !liveCommittedPadPrefix.last().isWhitespace()) " " else ""
                    liveCommittedPadPrefix = liveCommittedPadPrefix + spacer + finalText
                    _uiState.update { prev ->
                        prev.copy(
                            testPadText = liveCommittedPadPrefix,
                            lastInferenceInfo = infoLabel,
                            voiceTranslationStatus = null
                        )
                    }
                    if (settings.autoCopyToClipboard) {
                        ClipboardHelper.copyText(appContext, "BornoVoice", finalText)
                        container.clipboardHistory.addClip(finalText)
                        container.dataBackupManager.triggerClipboardSaveAsync()
                    }
                }
            }
        )
    }

    fun updateTestPadText(newText: String) {
        liveCommittedPadPrefix = newText
        _uiState.update { it.copy(testPadText = newText) }
    }

    fun clearTestPad() {
        liveCommittedPadPrefix = ""
        _uiState.update { it.copy(testPadText = "", lastInferenceInfo = null) }
    }

    fun copyTestPadToClipboard() {
        val text = _uiState.value.testPadText
        if (text.isBlank()) return
        ClipboardHelper.copyText(appContext, "BornoVoice Test Pad", text)
        container.clipboardHistory.addClip(text)
        container.dataBackupManager.triggerClipboardSaveAsync()
        _uiState.update { it.copy(feedbackBanner = "Test Pad text copied & saved to Clipboard.") }
    }

    // -------------------------------------------------------------------------
    // Voice Formatting Settings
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
    // Clipboard Manager & Dedicated BornoVoice/Clipboard/ JSON Backup
    // -------------------------------------------------------------------------

    fun syncClipboard() {
        container.clipboardHistory.syncSystemClipboard()
    }

    fun addManualClip(text: String) {
        if (text.isBlank()) return
        container.clipboardHistory.addClip(text)
        container.dataBackupManager.triggerClipboardSaveAsync()
    }

    fun togglePinClip(id: String) {
        container.clipboardHistory.togglePin(id)
        container.dataBackupManager.triggerClipboardSaveAsync(allowShrink = true)
    }

    fun deleteClip(id: String) {
        container.clipboardHistory.deleteClip(id)
        container.dataBackupManager.triggerClipboardSaveAsync(allowShrink = true)
    }

    fun clearUnpinnedClips() {
        container.clipboardHistory.clearUnpinned()
        container.dataBackupManager.triggerClipboardSaveAsync(allowShrink = true)
    }

    fun copyClipToSystem(text: String) {
        ClipboardHelper.copyText(appContext, "BornoVoice Clip", text)
        _uiState.update { it.copy(feedbackBanner = "Clip copied to clipboard.") }
    }

    fun saveClipboardBackup() {
        if (_uiState.value.isClipboardBackupBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isClipboardBackupBusy = true, clipboardBackupMessage = null) }
            val result = container.dataBackupManager.saveClipboardNow()
            _uiState.update {
                it.copy(
                    isClipboardBackupBusy = false,
                    clipboardBackupSucceeded = result.success,
                    clipboardBackupMessage = result.message,
                    clipboardFilePath = container.dataBackupManager.clipboardFilePath
                )
            }
        }
    }

    fun restoreClipboardFromFolder() {
        if (_uiState.value.isClipboardBackupBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isClipboardBackupBusy = true, clipboardBackupMessage = null) }
            val result = container.dataBackupManager.restoreClipboardFromFolder()
            _uiState.update {
                it.copy(
                    isClipboardBackupBusy = false,
                    clipboardItems = container.clipboardHistory.items.value,
                    clipboardFilePath = container.dataBackupManager.clipboardFilePath,
                    clipboardBackupSucceeded = result.success,
                    clipboardBackupMessage = result.message
                )
            }
        }
    }

    fun restoreClipboardFromUri(uri: Uri) {
        if (_uiState.value.isClipboardBackupBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isClipboardBackupBusy = true, clipboardBackupMessage = null) }
            val result = container.dataBackupManager.restoreClipboardFromUri(uri)
            _uiState.update {
                it.copy(
                    isClipboardBackupBusy = false,
                    clipboardItems = container.clipboardHistory.items.value,
                    clipboardFilePath = container.dataBackupManager.clipboardFilePath,
                    clipboardBackupSucceeded = result.success,
                    clipboardBackupMessage = result.message
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Learned Suggestions & Dedicated BornoVoice/Suggestion/ JSON Backup
    // -------------------------------------------------------------------------

    fun clearCustomWordFeedback() {
        _uiState.update { it.copy(customWordFeedback = null, customWordFeedbackIsError = false) }
    }

    fun addOrUpdateLearnedWord(word: String) {
        when (val result = container.userDictionary.addCustomWord(word)) {
            is AddCustomWordResult.Added -> {
                val words = container.userDictionary.words.value
                container.dataBackupManager.triggerSuggestionSaveAsync()
                _uiState.update {
                    it.copy(
                        learnedWords = words,
                        customDictionaryCount = words.size,
                        customWordFeedback = "Added \"${result.word}\".",
                        customWordFeedbackIsError = false
                    )
                }
            }
            is AddCustomWordResult.Duplicate -> {
                _uiState.update {
                    it.copy(
                        customWordFeedback = "\"${result.existingWord}\" already exists (Used ${result.existingFrequency}×). Duplicate blocked.",
                        customWordFeedbackIsError = true
                    )
                }
            }
            is AddCustomWordResult.Invalid -> {
                _uiState.update {
                    it.copy(
                        customWordFeedback = result.reason,
                        customWordFeedbackIsError = true
                    )
                }
            }
        }
    }

    fun editLearnedWord(oldWord: String, newWord: String) {
        if (container.userDictionary.editWord(oldWord, newWord)) {
            container.dataBackupManager.triggerSuggestionSaveAsync(allowShrink = true)
        }
    }

    fun deleteLearnedWord(word: String) {
        container.userDictionary.deleteWord(word)
        container.dataBackupManager.triggerSuggestionSaveAsync(allowShrink = true)
    }

    fun saveSuggestionsBackup() {
        if (_uiState.value.isSuggestionBackupBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSuggestionBackupBusy = true, suggestionBackupMessage = null) }
            val result = container.dataBackupManager.saveSuggestionsNow()
            _uiState.update {
                it.copy(
                    isSuggestionBackupBusy = false,
                    suggestionBackupSucceeded = result.success,
                    suggestionBackupMessage = result.message,
                    suggestionFilePath = container.dataBackupManager.suggestionFilePath
                )
            }
        }
    }

    fun restoreSuggestionsFromFolder() {
        if (_uiState.value.isSuggestionBackupBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSuggestionBackupBusy = true, suggestionBackupMessage = null) }
            val result = container.dataBackupManager.restoreSuggestionsFromFolder()
            val words = container.userDictionary.words.value
            val deleted = container.userDictionary.deletedWords.value
            _uiState.update {
                it.copy(
                    isSuggestionBackupBusy = false,
                    learnedWords = words,
                    customDictionaryCount = words.size,
                    deletedWordsCount = deleted.size,
                    suggestionFilePath = container.dataBackupManager.suggestionFilePath,
                    suggestionBackupSucceeded = result.success,
                    suggestionBackupMessage = result.message
                )
            }
        }
    }

    fun restoreSuggestionsFromUri(uri: Uri) {
        if (_uiState.value.isSuggestionBackupBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSuggestionBackupBusy = true, suggestionBackupMessage = null) }
            val result = container.dataBackupManager.restoreSuggestionsFromUri(uri)
            val words = container.userDictionary.words.value
            val deleted = container.userDictionary.deletedWords.value
            _uiState.update {
                it.copy(
                    isSuggestionBackupBusy = false,
                    learnedWords = words,
                    customDictionaryCount = words.size,
                    deletedWordsCount = deleted.size,
                    suggestionFilePath = container.dataBackupManager.suggestionFilePath,
                    suggestionBackupSucceeded = result.success,
                    suggestionBackupMessage = result.message
                )
            }
        }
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

    fun selectKeypressSoundStyle(styleId: String) {
        container.keyboardPreferences.updateSettings {
            it.copy(
                keypressSoundEnabled = true,
                keypressSoundStyleId = styleId
            )
        }
        previewKeypressSoundStyle(styleId)
    }

    fun previewKeypressSoundStyle(styleId: String) {
        val kb = container.keyboardPreferences.settings.value
        container.feedbackHelper.previewSoundStyle(
            styleId = styleId,
            volume = kb.keypressSoundVolume.coerceAtLeast(0.45f),
            customSoundPath = kb.customKeypressSoundPath
        )
    }

    fun importCustomKeypressSound(uri: Uri) {
        viewModelScope.launch {
            val saved = container.keyboardPreferences.saveCustomKeypressSound(uri)
            if (saved != null) {
                val (path, name) = saved
                val vol = container.keyboardPreferences.settings.value.keypressSoundVolume.coerceAtLeast(0.5f)
                container.feedbackHelper.previewSoundStyle(
                    styleId = com.offlinevoice.core.keyboard.KeypressSoundCatalog.CUSTOM_STYLE_ID,
                    volume = vol,
                    customSoundPath = path
                )
                _uiState.update { it.copy(feedbackBanner = "Custom keypress sound applied: $name") }
            } else {
                _uiState.update { it.copy(feedbackBanner = "Unable to import selected audio file.") }
            }
        }
    }

    fun clearCustomKeypressSound() {
        container.keyboardPreferences.clearCustomKeypressSound()
        _uiState.update { it.copy(feedbackBanner = "Custom keypress sound removed.") }
    }

    fun resetKeypressSoundStyle() {
        container.keyboardPreferences.resetKeypressSoundStyle()
        val kb = container.keyboardPreferences.settings.value
        container.feedbackHelper.previewSoundStyle(
            styleId = KeypressSoundCatalog.DEFAULT_STYLE_ID,
            volume = kb.keypressSoundVolume.coerceAtLeast(0.5f),
            customSoundPath = null
        )
        _uiState.update { it.copy(feedbackBanner = "Keypress sound reset to original default.") }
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

    fun toggleLanguageEnabled(language: KeyboardLanguageId, enabled: Boolean) {
        container.keyboardPreferences.toggleLanguageEnabled(language, enabled)
    }

    fun setActiveLanguage(language: KeyboardLanguageId) {
        container.keyboardPreferences.setActiveLanguage(language)
    }

    override fun onCleared() {
        super.onCleared()
        speechController.release()
    }
}
