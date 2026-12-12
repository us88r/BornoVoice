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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import com.offlinevoice.core.keyboard.KeyboardHeightPreset
import com.offlinevoice.core.keyboard.KeyboardLanguageId
import com.offlinevoice.core.keyboard.KeyboardSettings
import com.offlinevoice.core.keyboard.KeyboardThemeCatalog
import com.offlinevoice.core.keyboard.OneHandedMode

/**
 * Dedicated Keyboard Settings screen containing ONLY keyboard preferences,
 * organized into 5 clear sections:
 * 1. Languages & Layouts
 * 2. Typing & Capitalization (including ALL CAPS Lock)
 * 3. Key Feedback & Sound
 * 4. Gestures & Layout
 * 5. Key Style & Appearance (with quick access to 100+ Themes Gallery)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyboardSettingsScreen(
    keyboardSettings: KeyboardSettings,
    onToggleLanguage: (KeyboardLanguageId, Boolean) -> Unit,
    onSetActiveLanguage: (KeyboardLanguageId) -> Unit,
    onAllCapsLockChange: (Boolean) -> Unit,
    onAutoCapChange: (Boolean) -> Unit,
    onDoubleSpaceChange: (Boolean) -> Unit,
    onShowNumberRowChange: (Boolean) -> Unit,
    onLongPressDelayChange: (Int) -> Unit,
    onSoundEnabledChange: (Boolean) -> Unit,
    onSoundVolumeChange: (Float) -> Unit,
    onHapticEnabledChange: (Boolean) -> Unit,
    onHapticIntensityChange: (Float) -> Unit,
    onKeyPopupChange: (Boolean) -> Unit,
    onSpacebarCursorChange: (Boolean) -> Unit,
    onSwipeDeleteChange: (Boolean) -> Unit,
    onHeightPresetChange: (KeyboardHeightPreset) -> Unit,
    onOneHandedModeChange: (OneHandedMode) -> Unit,
    onShowKeyBordersChange: (Boolean) -> Unit,
    onKeyCornerRadiusChange: (Float) -> Unit,
    onShowKeyShadowChange: (Boolean) -> Unit,
    onOpenThemesGallery: () -> Unit
) {
    val activeTheme = KeyboardThemeCatalog.findById(keyboardSettings.selectedThemeId)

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
            Column {
                Text(
                    text = "Keyboard Settings",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Customize languages, typing behavior, haptics, gestures, and key appearance.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 1. Languages & Layouts
            SettingsSectionCard(
                title = "1. Languages & Layouts (${keyboardSettings.enabledLanguages.size}/${KeyboardLanguageId.entries.size})"
            ) {
                Text(
                    text = "Switch enabled languages anytime via the Globe (🌐) key or Spacebar swipe.",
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

            // 2. Typing & Capitalization
            SettingsSectionCard(title = "2. Typing & Capitalization") {
                ToggleRow(
                    title = "ALL CAPS Lock (Default Uppercase)",
                    subtitle = "Continuously type English & cased letters in UPPERCASE (synced with keyboard CAPS toggle)",
                    checked = keyboardSettings.allCapsLock,
                    onCheckedChange = onAllCapsLockChange,
                    tag = "setting_all_caps_lock"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Auto-Capitalization",
                    subtitle = "Automatically capitalize the first word of every sentence",
                    checked = keyboardSettings.autoCapitalization,
                    onCheckedChange = onAutoCapChange,
                    tag = "setting_auto_cap"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Double-Space Full Stop (. / ।)",
                    subtitle = "Double-tap Spacebar to insert a full stop or Bengali dari",
                    checked = keyboardSettings.doubleSpacePeriod,
                    onCheckedChange = onDoubleSpaceChange,
                    tag = "setting_double_space"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Show Number Row",
                    subtitle = "Keep 1–0 (or localized digits) always visible above letters",
                    checked = keyboardSettings.showNumberRow,
                    onCheckedChange = onShowNumberRowChange,
                    tag = "setting_number_row"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SliderRow(
                    label = "Long-Press Key Delay: ${keyboardSettings.longPressDelayMs} ms",
                    value = keyboardSettings.longPressDelayMs.toFloat(),
                    range = 150f..500f,
                    onValueChange = { onLongPressDelayChange(it.toInt()) }
                )
            }

            // 3. Key Feedback & Sound
            SettingsSectionCard(title = "3. Key Feedback & Sound") {
                ToggleRow(
                    title = "Keypress Sound",
                    subtitle = "Play subtle audio click when tapping keys",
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
                    title = "Keypress Vibration (Haptic)",
                    subtitle = "Tactile vibration feedback on keypress",
                    checked = keyboardSettings.hapticEnabled,
                    onCheckedChange = onHapticEnabledChange,
                    tag = "setting_haptic_enabled"
                )
                if (keyboardSettings.hapticEnabled) {
                    SliderRow(
                        label = "Vibration Strength: ${(keyboardSettings.hapticIntensity * 100).toInt()}%",
                        value = keyboardSettings.hapticIntensity,
                        range = 0.1f..1f,
                        onValueChange = onHapticIntensityChange
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Key Popup Preview",
                    subtitle = "Show enlarged character popup bubble above tapped key",
                    checked = keyboardSettings.keyPopupEnabled,
                    onCheckedChange = onKeyPopupChange,
                    tag = "setting_key_popup"
                )
            }

            // 4. Gestures & Layout
            SettingsSectionCard(title = "4. Gestures & Layout") {
                ToggleRow(
                    title = "Spacebar Cursor Control",
                    subtitle = "Slide across Spacebar to move cursor (turn off for Spacebar language swipe)",
                    checked = keyboardSettings.spacebarCursorControl,
                    onCheckedChange = onSpacebarCursorChange,
                    tag = "setting_space_cursor"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Swipe Backspace to Delete Word",
                    subtitle = "Slide left from Backspace to quickly remove whole words",
                    checked = keyboardSettings.swipeDeleteEnabled,
                    onCheckedChange = onSwipeDeleteChange,
                    tag = "setting_swipe_delete"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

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

            // 5. Key Style & Appearance
            SettingsSectionCard(title = "5. Key Style & Appearance") {
                ToggleRow(
                    title = "Show Key Borders",
                    subtitle = "Outline individual keys or use a clean flat borderless layout",
                    checked = keyboardSettings.keyDesign.showKeyBorders,
                    onCheckedChange = onShowKeyBordersChange,
                    tag = "setting_show_key_borders"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SliderRow(
                    label = "Key Corner Radius: ${keyboardSettings.keyDesign.cornerRadiusDp.toInt()} dp",
                    value = keyboardSettings.keyDesign.cornerRadiusDp,
                    range = 0f..20f,
                    onValueChange = onKeyCornerRadiusChange
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Key Elevation / 3D Shadow",
                    subtitle = "Subtle drop shadow under each key for depth",
                    checked = keyboardSettings.keyDesign.showKeyShadow,
                    onCheckedChange = onShowKeyShadowChange,
                    tag = "setting_show_key_shadow"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Button(
                    onClick = onOpenThemesGallery,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_themes_gallery_from_settings")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Palette,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Open 100+ Themes Gallery · ${activeTheme.name}")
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
