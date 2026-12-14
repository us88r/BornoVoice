package com.offlinevoice.android.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.offlinevoice.android.ui.VoiceWorkspaceUiState
import com.offlinevoice.android.ui.components.VoiceMeterStrip
import com.offlinevoice.android.ui.components.VoiceScriptStylePopupDialog
import com.offlinevoice.android.ui.components.VoiceTargetLanguagePickerDialog
import com.offlinevoice.core.VoiceMode
import com.offlinevoice.core.VoiceSessionState
import com.offlinevoice.core.keyboard.OutputScriptStyle
import com.offlinevoice.core.keyboard.TranslationLanguageCatalog

@Composable
fun VoiceHomeScreen(
    uiState: VoiceWorkspaceUiState,
    onRequestMicPermission: () -> Unit,
    onOpenKeyboardSettings: () -> Unit,
    onSwitchKeyboardPicker: () -> Unit,
    onTestPadTextChange: (String) -> Unit,
    onClearTestPad: () -> Unit,
    onCopyTestPad: () -> Unit,
    onMicModePressed: (VoiceMode) -> Unit,
    onCancelListening: () -> Unit,
    onSelectVoiceTargetLanguage: (String) -> Unit,
    onSelectVoiceScriptStyle: (OutputScriptStyle) -> Unit,
    onToggleAutoPunctuation: (Boolean) -> Unit,
    onToggleAutoCopy: (Boolean) -> Unit,
    onDismissBanner: () -> Unit
) {
    var showLanguagePickerDialog by remember { mutableStateOf(false) }
    var showScriptStylePopup by remember { mutableStateOf(false) }

    val activeTargetLang = remember(uiState.keyboardSettings.voiceTargetLanguageCode) {
        TranslationLanguageCatalog.byCode(uiState.keyboardSettings.voiceTargetLanguageCode)
    }

    if (showLanguagePickerDialog) {
        VoiceTargetLanguagePickerDialog(
            selectedCode = uiState.keyboardSettings.voiceTargetLanguageCode,
            onSelectLanguage = { chosen ->
                onSelectVoiceTargetLanguage(chosen.code)
                showLanguagePickerDialog = false
                if (chosen.code != TranslationLanguageCatalog.AUTO_CODE) {
                    showScriptStylePopup = true
                }
            },
            onDismiss = { showLanguagePickerDialog = false }
        )
    }

    if (showScriptStylePopup) {
        VoiceScriptStylePopupDialog(
            language = activeTargetLang,
            selectedStyle = uiState.keyboardSettings.voiceOutputScriptStyle,
            onSelectStyle = { style ->
                onSelectVoiceScriptStyle(style)
                showScriptStylePopup = false
            },
            onDismiss = { showScriptStylePopup = false }
        )
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
                // 1. Minimal Top Brand Header
                BornoVoiceHeaderCard()

                // Concise feedback strip (clipboard copy messages)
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

                // 2. Built-in Voice Test Pad with Auto-Detect Mic + Select Language + Script Style
                OfflineTestPadCard(
                    text = uiState.testPadText,
                    sessionState = uiState.sessionState,
                    lastInferenceInfo = uiState.lastInferenceInfo,
                    voiceTranslationStatus = uiState.voiceTranslationStatus,
                    targetLanguageCode = uiState.keyboardSettings.voiceTargetLanguageCode,
                    outputScriptStyle = uiState.keyboardSettings.voiceOutputScriptStyle,
                    onTextChange = onTestPadTextChange,
                    onClear = onClearTestPad,
                    onCopy = onCopyTestPad,
                    onAutoMicPressed = { onMicModePressed(VoiceMode.AUTO_DETECT) },
                    onOpenSelectLanguage = { showLanguagePickerDialog = true },
                    onOpenScriptStylePopup = { showScriptStylePopup = true },
                    onCancelListening = onCancelListening
                )

                // 3. Step-by-Step Quick Setup for System Voice Typing
                SystemVoiceTypingCard(
                    uiState = uiState,
                    onRequestMicPermission = onRequestMicPermission,
                    onOpenKeyboardSettings = onOpenKeyboardSettings,
                    onSwitchKeyboardPicker = onSwitchKeyboardPicker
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

@Composable
private fun BornoVoiceHeaderCard() {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("borno_voice_header_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Keyboard,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.home_header_subtitle),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
    voiceTranslationStatus: String?,
    targetLanguageCode: String,
    outputScriptStyle: OutputScriptStyle,
    onTextChange: (String) -> Unit,
    onClear: () -> Unit,
    onCopy: () -> Unit,
    onAutoMicPressed: () -> Unit,
    onOpenSelectLanguage: () -> Unit,
    onOpenScriptStylePopup: () -> Unit,
    onCancelListening: () -> Unit
) {
    val listeningState = sessionState as? VoiceSessionState.Listening
    val isProcessing = sessionState is VoiceSessionState.Processing
    val isListening = listeningState != null
    val targetLangOption = remember(targetLanguageCode) {
        TranslationLanguageCatalog.byCode(targetLanguageCode)
    }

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
                lastInferenceInfo = lastInferenceInfo,
                translationStatus = voiceTranslationStatus
            )

            // Active Output Language & Script Style Badge (tap to switch Native vs Phonetic/English)
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (targetLangOption.code == TranslationLanguageCatalog.AUTO_CODE) {
                            onOpenSelectLanguage()
                        } else {
                            onOpenScriptStylePopup()
                        }
                    }
                    .testTag("voice_active_output_badge")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Translate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    val targetSummary = if (targetLangOption.code == TranslationLanguageCatalog.AUTO_CODE) {
                        "Output: Auto Detect (Same as spoken)"
                    } else {
                        val scriptLabel = TranslationLanguageCatalog.styleDisplayLabel(
                            targetLangOption.code,
                            outputScriptStyle
                        )
                        "Output: ${targetLangOption.displayName} · $scriptLabel"
                    }
                    Text(
                        text = targetSummary,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (targetLangOption.code == TranslationLanguageCatalog.AUTO_CODE) {
                            "Change"
                        } else {
                            "Switch Script"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Two Voice Action Buttons: (a) Auto-Detect Mic Button, (b) Select Language Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onAutoMicPressed,
                    enabled = !isProcessing,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isListening) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        contentColor = if (isListening) {
                            MaterialTheme.colorScheme.onTertiary
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("mic_auto_detect_button")
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = stringResource(R.string.cd_mic_auto),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isListening) {
                            stringResource(R.string.btn_stop_auto_voice)
                        } else {
                            stringResource(R.string.btn_auto_voice)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = onOpenSelectLanguage,
                    enabled = !isProcessing,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("voice_select_language_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Language,
                        contentDescription = stringResource(R.string.cd_select_language),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (targetLangOption.code == TranslationLanguageCatalog.AUTO_CODE) {
                            stringResource(R.string.btn_select_language)
                        } else {
                            targetLangOption.displayName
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
    onSwitchKeyboardPicker: () -> Unit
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
