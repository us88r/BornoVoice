package com.offlinevoice.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.offlinevoice.core.VoiceSettings
import com.offlinevoice.core.keyboard.KeyboardHeightPreset
import com.offlinevoice.core.keyboard.KeyboardLanguageId
import com.offlinevoice.core.keyboard.KeyboardSettings
import com.offlinevoice.core.keyboard.OneHandedMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyboardSettingsScreen(
    keyboardSettings: KeyboardSettings,
    voiceSettings: VoiceSettings,
    onShowNumberRowChange: (Boolean) -> Unit,
    onSoundEnabledChange: (Boolean) -> Unit,
    onSoundVolumeChange: (Float) -> Unit,
    onHapticEnabledChange: (Boolean) -> Unit,
    onHapticIntensityChange: (Float) -> Unit,
    onKeyPopupChange: (Boolean) -> Unit,
    onAutoCapChange: (Boolean) -> Unit,
    onDoubleSpaceChange: (Boolean) -> Unit,
    onLongPressDelayChange: (Int) -> Unit,
    onSwipeDeleteChange: (Boolean) -> Unit,
    onSpacebarCursorChange: (Boolean) -> Unit,
    onHeightPresetChange: (KeyboardHeightPreset) -> Unit,
    onOneHandedModeChange: (OneHandedMode) -> Unit,
    onToggleLanguage: (KeyboardLanguageId, Boolean) -> Unit,
    onSetActiveLanguage: (KeyboardLanguageId) -> Unit,
    onToggleAutoPunctuation: (Boolean) -> Unit,
    onToggleAutoCopy: (Boolean) -> Unit,
    onOpenModelSetup: () -> Unit
) {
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
            Text(
                text = "Keyboard Settings",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )

            // 1. Preferences
            SettingsSectionCard(title = "Preferences") {
                ToggleRow(
                    title = "Number Row Always Visible",
                    subtitle = "Display 1–0 (or localized digits) above the top letter row",
                    checked = keyboardSettings.showNumberRow,
                    onCheckedChange = onShowNumberRowChange,
                    tag = "setting_number_row"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Keypress Sound",
                    subtitle = "Subtle audio click on each key tap",
                    checked = keyboardSettings.keypressSoundEnabled,
                    onCheckedChange = onSoundEnabledChange,
                    tag = "setting_sound_enabled"
                )
                if (keyboardSettings.keypressSoundEnabled) {
                    SliderRow(
                        label = "Sound Volume: ${(keyboardSettings.keypressSoundVolume * 100).toInt()}%",
                        value = keyboardSettings.keypressSoundVolume,
                        range = 0.05f..1f,
                        onValueChange = onSoundVolumeChange
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Haptic Vibration",
                    subtitle = "Tactile vibration feedback when typing",
                    checked = keyboardSettings.hapticEnabled,
                    onCheckedChange = onHapticEnabledChange,
                    tag = "setting_haptic_enabled"
                )
                if (keyboardSettings.hapticEnabled) {
                    SliderRow(
                        label = "Vibration Intensity: ${(keyboardSettings.hapticIntensity * 100).toInt()}%",
                        value = keyboardSettings.hapticIntensity,
                        range = 0.1f..1f,
                        onValueChange = onHapticIntensityChange
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Key Popup Preview",
                    subtitle = "Show enlarged character bubble above tapped key",
                    checked = keyboardSettings.keyPopupEnabled,
                    onCheckedChange = onKeyPopupChange,
                    tag = "setting_key_popup"
                )
            }

            // 2. Typing & Smart Features
            SettingsSectionCard(title = "Typing & Smart Features") {
                ToggleRow(
                    title = "Auto-Capitalization",
                    subtitle = "Automatically capitalize the first word of every sentence",
                    checked = keyboardSettings.autoCapitalization,
                    onCheckedChange = onAutoCapChange,
                    tag = "setting_auto_cap"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Double-Space Period (. / ।)",
                    subtitle = "Double-tap Spacebar to insert a full stop or Bengali dari",
                    checked = keyboardSettings.doubleSpacePeriod,
                    onCheckedChange = onDoubleSpaceChange,
                    tag = "setting_double_space"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SliderRow(
                    label = "Long-Press Key Delay: ${keyboardSettings.longPressDelayMs} ms",
                    value = keyboardSettings.longPressDelayMs.toFloat(),
                    range = 150f..500f,
                    onValueChange = { onLongPressDelayChange(it.toInt()) }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Swipe Delete on Backspace",
                    subtitle = "Slide left from Backspace to delete whole words quickly",
                    checked = keyboardSettings.swipeDeleteEnabled,
                    onCheckedChange = onSwipeDeleteChange,
                    tag = "setting_swipe_delete"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Spacebar Cursor Control",
                    subtitle = "Slide across Spacebar to move cursor (turn off for Spacebar language swipe)",
                    checked = keyboardSettings.spacebarCursorControl,
                    onCheckedChange = onSpacebarCursorChange,
                    tag = "setting_space_cursor"
                )
            }

            // 3. Layout & Size
            SettingsSectionCard(title = "Layout & Size") {
                Text(
                    text = "Keyboard Height",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    KeyboardHeightPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = keyboardSettings.heightPreset == preset,
                            onClick = { onHeightPresetChange(preset) },
                            label = { Text(preset.label) }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = "One-Handed Mode",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OneHandedMode.entries.forEach { mode ->
                        FilterChip(
                            selected = keyboardSettings.oneHandedMode == mode,
                            onClick = { onOneHandedModeChange(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }

            // 4. Multi-Language Layouts Manager (All 12 Global Languages)
            SettingsSectionCard(title = "Active Languages (${keyboardSettings.enabledLanguages.size}/${KeyboardLanguageId.entries.size})") {
                Text(
                    text = "Switch enabled languages anytime via the Globe (🌐) key on the keyboard.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                KeyboardLanguageId.entries.forEachIndexed { idx, lang ->
                    val enabled = lang in keyboardSettings.enabledLanguages
                    val isActive = lang == keyboardSettings.activeLanguage
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = lang.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = buildString {
                                    append(lang.nativeName)
                                    if (lang.isPhonetic) append(" · Phonetic")
                                    if (isActive) append(" · Active")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        if (enabled && !isActive) {
                            OutlinedButton(
                                onClick = { onSetActiveLanguage(lang) },
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.padding(end = 8.dp)
                            ) {
                                Text("Use")
                            }
                        }
                        Switch(
                            checked = enabled,
                            onCheckedChange = { onToggleLanguage(lang, it) },
                            modifier = Modifier.testTag("lang_toggle_${lang.name.lowercase()}")
                        )
                    }
                    if (idx < KeyboardLanguageId.entries.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }

            // 5. Offline AI Voice Formatting & Models
            SettingsSectionCard(title = "Offline Voice Formatting & Models") {
                ToggleRow(
                    title = "Auto-Punctuation Cleanup",
                    subtitle = "Formats Bengali dari (।), commas, question marks, and English capitalization",
                    checked = voiceSettings.autoPunctuation,
                    onCheckedChange = onToggleAutoPunctuation,
                    tag = "settings_auto_punct"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ToggleRow(
                    title = "Auto-Copy Voice Results",
                    subtitle = "Save and copy every offline Whisper transcription to Clipboard",
                    checked = voiceSettings.autoCopyToClipboard,
                    onCheckedChange = onToggleAutoCopy,
                    tag = "settings_auto_copy"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                OutlinedButton(
                    onClick = onOpenModelSetup,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Manage Offline Whisper ONNX Models")
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range
        )
    }
}
