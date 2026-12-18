package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.core.content.ContextCompat
import com.offlinevoice.android.accessibility.ScreenReadingProjectionService
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.app.ActivityCompat
import com.example.ui.theme.BornoVoiceTheme
import com.offlinevoice.android.ui.SettingsSection
import com.offlinevoice.android.ui.VoiceWorkspaceViewModel
import com.offlinevoice.android.ui.WorkspaceTab
import com.offlinevoice.android.ui.screens.ClipboardManagerScreen
import com.offlinevoice.android.ui.screens.KeyboardLanguagesScreen
import com.offlinevoice.android.ui.screens.KeyboardPermissionsScreen
import com.offlinevoice.android.ui.screens.KeyboardPreferencesScreen
import com.offlinevoice.android.ui.screens.KeyboardSettingsMenuScreen
import com.offlinevoice.android.ui.screens.SuggestionsManagerScreen
import com.offlinevoice.android.ui.screens.ThemeGalleryScreen
import com.offlinevoice.android.ui.screens.VoiceHomeScreen
import com.offlinevoice.android.util.SystemStatusChecker
import com.offlinevoice.core.VoiceMode

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_DESTINATION = "borno_voice_destination"
        const val DEST_THEMES = "themes"
        const val DEST_SETTINGS = "settings"
        const val DEST_CLIPBOARD = "clipboard"
    }

    private var externalDestination by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        externalDestination = intent?.getStringExtra(EXTRA_DESTINATION)
        setContent {
            BornoVoiceTheme {
                BornoVoiceRoot(
                    externalDestination = externalDestination,
                    onDestinationConsumed = { externalDestination = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        externalDestination = intent.getStringExtra(EXTRA_DESTINATION)
    }
}

@Composable
private fun BornoVoiceRoot(
    externalDestination: String?,
    onDestinationConsumed: () -> Unit,
    viewModel: VoiceWorkspaceViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var pendingVoiceMode by remember { mutableStateOf<VoiceMode?>(null) }

    LaunchedEffect(externalDestination) {
        when (externalDestination) {
            MainActivity.DEST_THEMES -> viewModel.openSettingsSection(SettingsSection.THEMES)
            MainActivity.DEST_SETTINGS -> viewModel.openSettingsSection(SettingsSection.MENU)
            MainActivity.DEST_CLIPBOARD -> viewModel.openSettingsSection(SettingsSection.CLIPBOARD)
        }
        if (externalDestination != null) {
            onDestinationConsumed()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshSystemStatus()
        if (granted) {
            pendingVoiceMode?.let { mode ->
                pendingVoiceMode = null
                viewModel.onMicButtonPressed(mode)
            }
        } else {
            pendingVoiceMode = null
            val activity = context as? android.app.Activity
            val canShowRationale = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
            } ?: true
            if (!canShowRationale && uiState.settingsSection == SettingsSection.PERMISSIONS) {
                SystemStatusChecker.openAppDetailsSettings(context)
            }
        }
    }

    val smsPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        viewModel.refreshSystemStatus()
        val allGranted = result.values.isNotEmpty() && result.values.all { it }
        if (!allGranted) {
            val activity = context as? android.app.Activity
            val canAskSms = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECEIVE_SMS) ||
                    ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.READ_SMS)
            } ?: true
            if (!canAskSms) {
                SystemStatusChecker.openAppDetailsSettings(context)
            }
        }
    }

    val storagePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        viewModel.refreshSystemStatus()
        val allGranted = result.values.isNotEmpty() && result.values.all { it }
        if (!allGranted) {
            SystemStatusChecker.openStoragePermissionSettings(context)
        }
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        val data = activityResult.data
        if (activityResult.resultCode == Activity.RESULT_OK && data != null) {
            ScreenReadingProjectionService.start(context, activityResult.resultCode, data)
        }
        viewModel.refreshSystemStatus()
    }

    val launchMediaProjectionConsent: () -> Unit = {
        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        if (mpm != null) {
            mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
        }
    }

    val notificationsForProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        // Proceed with MediaProjection prompt regardless of notification preference
        launchMediaProjectionConsent()
    }

    // Zero-permission Android Photo Picker for custom keyboard background photo
    val backgroundPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importCustomBackgroundPhoto(uri)
        }
    }

    // Zero-permission Storage Access Framework launchers for dedicated Clipboard & Suggestions JSON import
    val importClipboardJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.restoreClipboardFromUri(uri)
        }
    }

    val importSuggestionsJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.restoreSuggestionsFromUri(uri)
        }
    }

    // Zero-permission Storage Access Framework launcher for custom keypress audio file (.mp3 / .wav / .ogg)
    val importCustomSoundLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importCustomKeypressSound(uri)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    if (uiState.selectedTab == WorkspaceTab.SETTINGS && uiState.settingsSection == SettingsSection.MENU) {
        BackHandler {
            viewModel.selectTab(WorkspaceTab.HOME)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                WorkspaceTab.entries.forEach { tab ->
                    val selected = uiState.selectedTab == tab
                    val icon = when (tab) {
                        WorkspaceTab.HOME -> if (selected) Icons.Filled.Mic else Icons.Outlined.Mic
                        WorkspaceTab.SETTINGS -> if (selected) Icons.Filled.Tune else Icons.Outlined.Tune
                    }
                    NavigationBarItem(
                        selected = selected,
                        onClick = { viewModel.selectTab(tab) },
                        icon = { Icon(icon, contentDescription = tab.label) },
                        label = {
                            Text(
                                text = tab.label,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (uiState.selectedTab) {
                WorkspaceTab.HOME -> {
                    VoiceHomeScreen(
                        uiState = uiState,
                        onRequestMicPermission = {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onOpenKeyboardSettings = {
                            SystemStatusChecker.openInputMethodSettings(context)
                        },
                        onSwitchKeyboardPicker = {
                            SystemStatusChecker.showInputMethodPicker(context)
                        },
                        onTestPadTextChange = viewModel::updateTestPadText,
                        onClearTestPad = viewModel::clearTestPad,
                        onCopyTestPad = viewModel::copyTestPadToClipboard,
                        onMicModePressed = { mode ->
                            if (!SystemStatusChecker.hasMicPermission(context)) {
                                pendingVoiceMode = mode
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                viewModel.onMicButtonPressed(mode)
                            }
                        },
                        onCancelListening = viewModel::cancelListening,
                        onSelectVoiceTargetLanguage = viewModel::setVoiceTargetLanguage,
                        onSelectVoiceScriptStyle = viewModel::setVoiceOutputScriptStyle,
                        onToggleAutoPunctuation = viewModel::setAutoPunctuation,
                        onToggleAutoCopy = viewModel::setAutoCopyToClipboard,
                        onDismissBanner = viewModel::dismissBanner
                    )
                }

                WorkspaceTab.SETTINGS -> {
                    when (uiState.settingsSection) {
                        SettingsSection.MENU -> {
                            KeyboardSettingsMenuScreen(
                                keyboardSettings = uiState.keyboardSettings,
                                clipboardCount = uiState.clipboardItems.size,
                                customDictionaryCount = uiState.customDictionaryCount,
                                systemStatus = uiState.systemStatus,
                                onOpenSection = viewModel::openSettingsSection
                            )
                        }

                        SettingsSection.LANGUAGES -> {
                            KeyboardLanguagesScreen(
                                keyboardSettings = uiState.keyboardSettings,
                                onToggleLanguage = viewModel::toggleLanguageEnabled,
                                onSetActiveLanguage = viewModel::setActiveLanguage,
                                onBack = viewModel::navigateBackFromSettingsSection
                            )
                        }

                        SettingsSection.PREFERENCES -> {
                            KeyboardPreferencesScreen(
                                keyboardSettings = uiState.keyboardSettings,
                                onShowSuggestionStripChange = viewModel::setShowSuggestionStrip,
                                onShowNumberRowChange = viewModel::setShowNumberRow,
                                onShowCommaKeyChange = viewModel::setShowCommaKey,
                                onShowPeriodKeyChange = viewModel::setShowPeriodKey,
                                onLongPressForSymbolsChange = viewModel::setLongPressForSymbols,
                                onAllCapsLockChange = viewModel::setAllCapsLock,
                                onAutoCapChange = viewModel::setAutoCapitalization,
                                onDoubleSpaceChange = viewModel::setDoubleSpacePeriod,
                                onLongPressDelayChange = viewModel::setLongPressDelayMs,
                                onSoundEnabledChange = viewModel::setKeypressSoundEnabled,
                                onSoundVolumeChange = viewModel::setKeypressSoundVolume,
                                onSelectSoundStyle = viewModel::selectKeypressSoundStyle,
                                onPreviewSoundStyle = viewModel::previewKeypressSoundStyle,
                                onImportCustomSound = {
                                    importCustomSoundLauncher.launch(arrayOf("audio/*"))
                                },
                                onClearCustomSound = viewModel::clearCustomKeypressSound,
                                onResetSoundStyle = viewModel::resetKeypressSoundStyle,
                                onHapticEnabledChange = viewModel::setHapticEnabled,
                                onHapticIntensityChange = viewModel::setHapticIntensity,
                                onKeyPopupChange = viewModel::setKeyPopupEnabled,
                                onSpacebarCursorChange = viewModel::setSpacebarCursorControl,
                                onSwipeDeleteChange = viewModel::setSwipeDeleteEnabled,
                                onHeightPresetChange = viewModel::setKeyboardHeightPreset,
                                onOneHandedModeChange = viewModel::setOneHandedMode,
                                onResetPositionAndSize = viewModel::resetKeyboardPositionAndSize,
                                onShowKeyBordersChange = viewModel::setShowKeyBorders,
                                onKeyCornerRadiusChange = viewModel::setKeyCornerRadiusDp,
                                onShowKeyShadowChange = viewModel::setShowKeyShadow,
                                onBack = viewModel::navigateBackFromSettingsSection
                            )
                        }

                        SettingsSection.THEMES -> {
                            ThemeGalleryScreen(
                                keyboardSettings = uiState.keyboardSettings,
                                onSelectTheme = viewModel::selectTheme,
                                onToggleKeyBorders = viewModel::setShowKeyBorders,
                                onSelectCornerStyle = viewModel::setKeyCornerStyle,
                                onToggleKeyShadow = viewModel::setShowKeyShadow,
                                onPickBackgroundPhoto = {
                                    backgroundPhotoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onClearBackgroundPhoto = viewModel::clearCustomBackgroundPhoto,
                                onBlurChange = viewModel::setBackgroundBlur,
                                onDimChange = viewModel::setBackgroundDimOpacity,
                                onNavigateBack = viewModel::navigateBackFromSettingsSection
                            )
                        }

                        SettingsSection.CLIPBOARD -> {
                            ClipboardManagerScreen(
                                items = uiState.clipboardItems,
                                clipboardFilePath = uiState.clipboardFilePath,
                                lastAutoSaveMs = uiState.lastAutoSaveMs,
                                isBackupBusy = uiState.isClipboardBackupBusy,
                                backupMessage = uiState.clipboardBackupMessage,
                                backupSucceeded = uiState.clipboardBackupSucceeded,
                                onAddManualClip = viewModel::addManualClip,
                                onTogglePin = viewModel::togglePinClip,
                                onCopyClip = viewModel::copyClipToSystem,
                                onDeleteClip = viewModel::deleteClip,
                                onClearUnpinned = viewModel::clearUnpinnedClips,
                                onSaveBackupNow = viewModel::saveClipboardBackup,
                                onRestoreFromFolder = viewModel::restoreClipboardFromFolder,
                                onImportJsonFile = {
                                    importClipboardJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                                onNavigateBack = viewModel::navigateBackFromSettingsSection
                            )
                        }

                        SettingsSection.SUGGESTIONS -> {
                            SuggestionsManagerScreen(
                                learnedWords = uiState.learnedWords,
                                suggestionFilePath = uiState.suggestionFilePath,
                                lastAutoSaveMs = uiState.lastAutoSaveMs,
                                isBackupBusy = uiState.isSuggestionBackupBusy,
                                backupMessage = uiState.suggestionBackupMessage,
                                backupSucceeded = uiState.suggestionBackupSucceeded,
                                onAddWord = viewModel::addOrUpdateLearnedWord,
                                onEditWord = viewModel::editLearnedWord,
                                onDeleteWord = viewModel::deleteLearnedWord,
                                onSaveBackupNow = viewModel::saveSuggestionsBackup,
                                onRestoreFromFolder = viewModel::restoreSuggestionsFromFolder,
                                onImportJsonFile = {
                                    importSuggestionsJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                                onNavigateBack = viewModel::navigateBackFromSettingsSection
                            )
                        }

                        SettingsSection.PERMISSIONS -> {
                            KeyboardPermissionsScreen(
                                systemStatus = uiState.systemStatus,
                                onRequestSmsPermissions = {
                                    if (SystemStatusChecker.hasReceiveSmsPermission(context) &&
                                        SystemStatusChecker.hasReadSmsPermission(context)
                                    ) {
                                        SystemStatusChecker.openAppDetailsSettings(context)
                                    } else {
                                        smsPermissionsLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.RECEIVE_SMS,
                                                Manifest.permission.READ_SMS
                                            )
                                        )
                                    }
                                },
                                onRequestStoragePermission = {
                                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R ||
                                        SystemStatusChecker.hasStorageAccess(context)
                                    ) {
                                        SystemStatusChecker.openStoragePermissionSettings(context)
                                    } else {
                                        storagePermissionsLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.READ_EXTERNAL_STORAGE,
                                                Manifest.permission.WRITE_EXTERNAL_STORAGE
                                            )
                                        )
                                    }
                                },
                                onOpenNotificationListenerSettings = {
                                    SystemStatusChecker.openNotificationListenerSettings(context)
                                },
                                onOpenAccessibilitySettings = {
                                    SystemStatusChecker.openAccessibilitySettings(context)
                                },
                                onRequestScreenReadingPermission = {
                                    if (ScreenReadingProjectionService.isProjectionActive()) {
                                        ScreenReadingProjectionService.stop(context)
                                        viewModel.refreshSystemStatus()
                                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.POST_NOTIFICATIONS
                                        ) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        notificationsForProjectionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        launchMediaProjectionConsent()
                                    }
                                },
                                onOpenImeSettings = {
                                    SystemStatusChecker.openInputMethodSettings(context)
                                },
                                onSwitchDefaultIme = {
                                    SystemStatusChecker.showInputMethodPicker(context)
                                },
                                onRequestMicPermission = {
                                    if (SystemStatusChecker.hasMicPermission(context)) {
                                        SystemStatusChecker.openAppDetailsSettings(context)
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                onOpenBatteryOptimizationSettings = {
                                    SystemStatusChecker.openBatteryOptimizationSettings(context)
                                },
                                onOpenAppInfoSettings = {
                                    SystemStatusChecker.openAppDetailsSettings(context)
                                },
                                onBack = viewModel::navigateBackFromSettingsSection
                            )
                        }
                    }
                }
            }
        }
    }
}
