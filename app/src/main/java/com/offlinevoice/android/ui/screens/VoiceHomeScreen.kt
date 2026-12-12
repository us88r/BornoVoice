package com.offlinevoice.android.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.AmberWarningBgDark
import com.example.ui.theme.AmberWarningBgLight
import com.example.ui.theme.AmberWarningDark
import com.example.ui.theme.AmberWarningLight
import com.example.ui.theme.MonoFontFamily
import com.offlinevoice.android.ui.VoiceWorkspaceUiState
import com.offlinevoice.android.ui.components.VoiceMeterStrip
import com.offlinevoice.core.VoiceMode
import com.offlinevoice.core.VoiceSessionState

@Composable
fun VoiceHomeScreen(
    uiState: VoiceWorkspaceUiState,
    onOpenModelSetup: () -> Unit,
    onCopyModelPath: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onOpenKeyboardSettings: () -> Unit,
    onSwitchKeyboardPicker: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onToggleFloatingBubble: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onTestPadTextChange: (String) -> Unit,
    onClearTestPad: () -> Unit,
    onCopyTestPad: () -> Unit,
    onMicModePressed: (VoiceMode) -> Unit,
    onCancelListening: () -> Unit,
    onToggleAutoPunctuation: (Boolean) -> Unit,
    onToggleAutoCopy: (Boolean) -> Unit,
    onDismissBanner: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val warningColor = if (isDark) AmberWarningDark else AmberWarningLight
    val warningBg = if (isDark) AmberWarningBgDark else AmberWarningBgLight

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Minimal Top Brand & Offline Model Status Bar
                OfflineModelStatusBar(
                    isReady = uiState.modelStatus.isReady,
                    presentCount = uiState.modelStatus.presentCount,
                    totalCount = uiState.modelStatus.totalCount,
                    folderPath = uiState.modelStatus.directoryPath,
                    warningColor = warningColor,
                    warningBg = warningBg,
                    onOpenModelSetup = onOpenModelSetup,
                    onCopyPath = onCopyModelPath
                )

                // Concise feedback strip (clipboard copy / model scan messages)
                AnimatedVisibility(visible = uiState.feedbackBanner != null) {
                    uiState.feedbackBanner?.let { banner ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = banner,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = onDismissBanner,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.btn_cancel),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Built-in Offline Test Pad with Dual Mic Buttons
                OfflineTestPadCard(
                    text = uiState.testPadText,
                    sessionState = uiState.sessionState,
                    lastInferenceInfo = uiState.lastInferenceInfo,
                    onTextChange = onTestPadTextChange,
                    onClear = onClearTestPad,
                    onCopy = onCopyTestPad,
                    onMicModePressed = onMicModePressed,
                    onCancelListening = onCancelListening
                )

                // 3. Step-by-Step Quick Toggles for Universal Voice Typing
                SystemVoiceTypingCard(
                    uiState = uiState,
                    onRequestMicPermission = onRequestMicPermission,
                    onOpenKeyboardSettings = onOpenKeyboardSettings,
                    onSwitchKeyboardPicker = onSwitchKeyboardPicker,
                    onOpenOverlaySettings = onOpenOverlaySettings,
                    onToggleFloatingBubble = onToggleFloatingBubble,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings
                )

                // 4. Formatting & Clipboard Toggles
                FormattingSettingsCard(
                    autoPunctuation = uiState.settings.autoPunctuation,
                    autoCopyToClipboard = uiState.settings.autoCopyToClipboard,
                    onToggleAutoPunctuation = onToggleAutoPunctuation,
                    onToggleAutoCopy = onToggleAutoCopy
                )

                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun OfflineModelStatusBar(
    isReady: Boolean,
    presentCount: Int,
    totalCount: Int,
    folderPath: String,
    warningColor: Color,
    warningBg: Color,
    onOpenModelSetup: () -> Unit,
    onCopyPath: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("offline_model_status_bar"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (isReady) {
                MaterialTheme.colorScheme.outlineVariant
            } else {
                warningColor.copy(alpha = 0.5f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(
                                if (isReady) MaterialTheme.colorScheme.primary else warningColor
                            )
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isReady) {
                                "${stringResource(R.string.status_model_ready)} · $presentCount/$totalCount ONNX"
                            } else {
                                "${stringResource(R.string.status_model_missing)} · $presentCount/$totalCount ONNX"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isReady) MaterialTheme.colorScheme.primary else warningColor
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isReady) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        warningBg
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenModelSetup)
                        .minimumInteractiveComponentSize()
                        .testTag("open_model_setup_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = stringResource(R.string.cd_open_model_setup),
                            tint = if (isReady) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                warningColor
                            },
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (isReady) "Models" else "Setup",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isReady) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                warningColor
                            }
                        )
                    }
                }
            }

            // Local model folder path row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(onClick = onCopyPath)
                    .padding(horizontal = 10.dp, vertical = 7.dp)
                    .testTag("home_copy_model_path"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = folderPath,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = stringResource(R.string.cd_copy_path),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun OfflineTestPadCard(
    text: String,
    sessionState: VoiceSessionState,
    lastInferenceInfo: String?,
    onTextChange: (String) -> Unit,
    onClear: () -> Unit,
    onCopy: () -> Unit,
    onMicModePressed: (VoiceMode) -> Unit,
    onCancelListening: () -> Unit
) {
    val listeningState = sessionState as? VoiceSessionState.Listening
    val isProcessing = sessionState is VoiceSessionState.Processing
    val isBanglaListening = listeningState?.mode == VoiceMode.BANGLA_TRANSCRIBE
    val isEnglishListening = listeningState?.mode == VoiceMode.ENGLISH_TRANSLATE

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.home_test_pad_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onCopy,
                        enabled = text.isNotBlank(),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("test_pad_copy_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = stringResource(R.string.cd_copy_text),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onClear,
                        enabled = text.isNotBlank(),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("test_pad_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_clear_text),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.home_test_pad_hint),
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                textStyle = MaterialTheme.typography.bodyLarge,
                minLines = 4,
                maxLines = 7,
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedContainerColor = MaterialTheme.colorScheme.background,
                    unfocusedContainerColor = MaterialTheme.colorScheme.background
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("offline_test_pad_input")
            )

            // Live Waveform / Processing Strip
            VoiceMeterStrip(
                sessionState = sessionState,
                lastInferenceInfo = lastInferenceInfo
            )

            // Dual Mic Action Buttons ("বাংলা বলুন" and "English Translate")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onMicModePressed(VoiceMode.BANGLA_TRANSCRIBE) },
                    enabled = !isProcessing,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isBanglaListening) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        contentColor = if (isBanglaListening) {
                            MaterialTheme.colorScheme.onTertiary
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("mic_bangla_button")
                ) {
                    Icon(
                        imageVector = if (isBanglaListening) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = stringResource(R.string.cd_mic_bangla),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isBanglaListening) {
                            "থামুন & টাইপ"
                        } else {
                            stringResource(R.string.btn_bangla_speak)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = { onMicModePressed(VoiceMode.ENGLISH_TRANSLATE) },
                    enabled = !isProcessing,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isEnglishListening) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.secondary
                        },
                        contentColor = if (isEnglishListening) {
                            MaterialTheme.colorScheme.onTertiary
                        } else {
                            MaterialTheme.colorScheme.onSecondary
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("mic_english_translate_button")
                ) {
                    Icon(
                        imageVector = if (isEnglishListening) Icons.Filled.Stop else Icons.Filled.Translate,
                        contentDescription = stringResource(R.string.cd_mic_english),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isEnglishListening) {
                            "Stop & EN"
                        } else {
                            stringResource(R.string.btn_english_translate)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            AnimatedVisibility(visible = listeningState != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onCancelListening,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("cancel_listening_button")
                    ) {
                        Text(
                            text = stringResource(R.string.btn_cancel),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SystemVoiceTypingCard(
    uiState: VoiceWorkspaceUiState,
    onRequestMicPermission: () -> Unit,
    onOpenKeyboardSettings: () -> Unit,
    onSwitchKeyboardPicker: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onToggleFloatingBubble: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit
) {
    val sys = uiState.systemStatus

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.home_setup_section_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Step 1: Microphone Permission
            SetupStepRow(
                icon = Icons.Filled.Mic,
                title = stringResource(R.string.setup_mic_title),
                subtitle = stringResource(R.string.setup_mic_desc),
                isActive = sys.hasMicPermission,
                trailingContent = {
                    if (sys.hasMicPermission) {
                        StatusChip(label = "Granted", active = true)
                    } else {
                        OutlinedButton(
                            onClick = onRequestMicPermission,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("grant_mic_permission_button")
                        ) {
                            Text("Grant")
                        }
                    }
                }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Step 2: Custom Voice Keyboard IME
            SetupStepRow(
                icon = Icons.Filled.Keyboard,
                title = stringResource(R.string.setup_ime_title),
                subtitle = stringResource(R.string.setup_ime_desc),
                isActive = sys.isImeEnabled,
                trailingContent = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (sys.isImeEnabled) {
                            OutlinedButton(
                                onClick = onSwitchKeyboardPicker,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("switch_keyboard_button")
                            ) {
                                Text(if (sys.isImeDefault) "Active" else "Select")
                            }
                        } else {
                            OutlinedButton(
                                onClick = onOpenKeyboardSettings,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("enable_keyboard_button")
                            ) {
                                Text("Enable")
                            }
                        }
                    }
                }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Step 3: Floating Mic Overlay Bubble
            SetupStepRow(
                icon = Icons.Filled.Layers,
                title = stringResource(R.string.setup_overlay_title),
                subtitle = stringResource(R.string.setup_overlay_desc),
                isActive = sys.hasOverlayPermission && sys.isOverlayRunning,
                trailingContent = {
                    if (sys.hasOverlayPermission) {
                        Switch(
                            checked = sys.isOverlayRunning,
                            onCheckedChange = onToggleFloatingBubble,
                            modifier = Modifier.testTag("floating_bubble_switch")
                        )
                    } else {
                        OutlinedButton(
                            onClick = onOpenOverlaySettings,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("grant_overlay_permission_button")
                        ) {
                            Text("Allow")
                        }
                    }
                }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Step 4: Auto-Insert Accessibility Service
            SetupStepRow(
                icon = Icons.Filled.AccessibilityNew,
                title = stringResource(R.string.setup_accessibility_title),
                subtitle = stringResource(R.string.setup_accessibility_desc),
                isActive = sys.isAccessibilityEnabled,
                trailingContent = {
                    if (sys.isAccessibilityEnabled) {
                        StatusChip(label = "Active", active = true)
                    } else {
                        OutlinedButton(
                            onClick = onOpenAccessibilitySettings,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("enable_accessibility_button")
                        ) {
                            Text("Enable")
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun SetupStepRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isActive: Boolean,
    trailingContent: @Composable () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (isActive) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        trailingContent()
    }
}

@Composable
private fun StatusChip(label: String, active: Boolean) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (active) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun FormattingSettingsCard(
    autoPunctuation: Boolean,
    autoCopyToClipboard: Boolean,
    onToggleAutoPunctuation: (Boolean) -> Unit,
    onToggleAutoCopy: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.home_settings_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.setting_auto_punctuation_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.setting_auto_punctuation_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = autoPunctuation,
                    onCheckedChange = onToggleAutoPunctuation,
                    modifier = Modifier.testTag("auto_punctuation_switch")
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.setting_auto_copy_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.setting_auto_copy_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = autoCopyToClipboard,
                    onCheckedChange = onToggleAutoCopy,
                    modifier = Modifier.testTag("auto_copy_clipboard_switch")
                )
            }
        }
    }
}
