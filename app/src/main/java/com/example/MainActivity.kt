package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.theme.BornoVoiceTheme
import com.offlinevoice.android.ui.VoiceWorkspaceViewModel
import com.offlinevoice.android.ui.WorkspaceScreen
import com.offlinevoice.android.ui.screens.ModelSetupScreen
import com.offlinevoice.android.ui.screens.VoiceHomeScreen
import com.offlinevoice.android.util.SystemStatusChecker
import com.offlinevoice.core.VoiceMode

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BornoVoiceTheme {
                BornoVoiceRoot()
            }
        }
    }
}

@Composable
private fun BornoVoiceRoot(
    viewModel: VoiceWorkspaceViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var pendingVoiceMode by remember { mutableStateOf<VoiceMode?>(null) }
    var pendingStartBubble by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshSystemStatus()
        if (granted) {
            pendingVoiceMode?.let { mode ->
                pendingVoiceMode = null
                viewModel.onMicButtonPressed(mode)
            }
            if (pendingStartBubble) {
                pendingStartBubble = false
                viewModel.toggleFloatingBubble(true)
            }
        } else {
            pendingVoiceMode = null
            pendingStartBubble = false
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Foreground microphone service can start even if notification is optional; proceed cleanly.
        if (pendingStartBubble) {
            pendingStartBubble = false
            viewModel.toggleFloatingBubble(true)
        }
    }

    val importFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importModelFiles(uris)
        }
    }

    val importFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.importModelFolder(treeUri)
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

    when (uiState.currentScreen) {
        WorkspaceScreen.MODEL_SETUP -> {
            ModelSetupScreen(
                uiState = uiState,
                onCopyFromAssets = viewModel::copyModelsFromAssets,
                onImportFiles = { importFilesLauncher.launch(arrayOf("*/*")) },
                onImportFolder = { importFolderLauncher.launch(null) },
                onRescan = viewModel::rescanModelDirectory,
                onCopyPath = viewModel::copyModelPathToClipboard,
                onContinueToHome = viewModel::openHome
            )
        }

        WorkspaceScreen.HOME -> {
            VoiceHomeScreen(
                uiState = uiState,
                onOpenModelSetup = viewModel::openModelSetup,
                onCopyModelPath = viewModel::copyModelPathToClipboard,
                onRequestMicPermission = {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                onOpenKeyboardSettings = {
                    SystemStatusChecker.openInputMethodSettings(context)
                },
                onSwitchKeyboardPicker = {
                    SystemStatusChecker.showInputMethodPicker(context)
                },
                onOpenOverlaySettings = {
                    SystemStatusChecker.openOverlayPermissionSettings(context)
                },
                onToggleFloatingBubble = { enable ->
                    if (!enable) {
                        viewModel.toggleFloatingBubble(false)
                    } else if (!SystemStatusChecker.hasMicPermission(context)) {
                        pendingStartBubble = true
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pendingStartBubble = true
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.toggleFloatingBubble(true)
                    }
                },
                onOpenAccessibilitySettings = {
                    SystemStatusChecker.openAccessibilitySettings(context)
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
                onToggleAutoPunctuation = viewModel::setAutoPunctuation,
                onToggleAutoCopy = viewModel::setAutoCopyToClipboard,
                onDismissBanner = viewModel::dismissBanner
            )
        }
    }
}
