package com.offlinevoice.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.offlinevoice.android.ui.SettingsSection
import com.offlinevoice.android.ui.components.KeypressSoundPickerDialog
import com.offlinevoice.android.util.SystemIntegrationStatus
import com.offlinevoice.core.keyboard.KeyboardHeightPreset
import com.offlinevoice.core.keyboard.KeyboardLanguageId
import com.offlinevoice.core.keyboard.KeyboardSettings
import com.offlinevoice.core.keyboard.KeyboardThemeCatalog
import com.offlinevoice.core.keyboard.KeypressSoundCatalog
import com.offlinevoice.core.keyboard.OneHandedMode

/**
 * Categorized Gboard-style Keyboard Settings menu:
 * - Languages (dedicated sub-screen)
 * - Preferences (dedicated sub-screen for typing, key display, feedback, gestures & layout)
 * - Theme (opens 105-theme gallery & key style editor)
 * - Clipboard (unlimited pins & BornoVoice/Clipboard/ JSON backup)
 * - Suggestions & Dictionary (learned words & BornoVoice/Suggestion/ JSON backup)
 */
@Composable
fun KeyboardSettingsMenuScreen(
    keyboardSettings: KeyboardSettings,
    clipboardCount: Int,
    customDictionaryCount: Int,
    systemStatus: SystemIntegrationStatus,
    onOpenSection: (SettingsSection) -> Unit
) {
    val activeTheme = KeyboardThemeCatalog.findById(keyboardSettings.selectedThemeId)
    val grantedPermissionsCount = listOf(
        systemStatus.isAccessibilityServiceEnabled,
        systemStatus.isScreenReadingGranted,
        systemStatus.hasAllSmsOtpPermissions,
        systemStatus.hasStorageAccessPermission,
        systemStatus.isNotificationListenerEnabled,
        systemStatus.isImeEnabled,
        systemStatus.isImeDefault,
        systemStatus.hasMicPermission,
        systemStatus.isIgnoringBatteryOptimizations
    ).count { it }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Keyboard Settings",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "BornoVoice Offline Keyboard",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsMenuRow(
                        icon = Icons.Filled.Language,
                        title = "Languages",
                        subtitle = "${keyboardSettings.activeLanguage.displayName} · ${keyboardSettings.enabledLanguages.size} enabled",
                        tag = "kb_menu_languages",
                        onClick = { onOpenSection(SettingsSection.LANGUAGES) }
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    SettingsMenuRow(
                        icon = Icons.Filled.Tune,
                        title = "Preferences",
                        subtitle = "Number row, comma/period keys, long-press symbols, sound & vibration",
                        tag = "kb_menu_preferences",
                        onClick = { onOpenSection(SettingsSection.PREFERENCES) }
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    SettingsMenuRow(
                        icon = Icons.Filled.Palette,
                        title = "Theme",
                        subtitle = "${activeTheme.name} · ${KeyboardThemeCatalog.allThemes.size} offline themes",
                        tag = "kb_menu_theme",
                        onClick = { onOpenSection(SettingsSection.THEMES) }
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    SettingsMenuRow(
                        icon = Icons.Filled.ContentPaste,
                        title = "Clipboard",
                        subtitle = "$clipboardCount saved clip(s) · Unlimited pins & JSON backup",
                        tag = "kb_menu_clipboard",
                        onClick = { onOpenSection(SettingsSection.CLIPBOARD) }
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    SettingsMenuRow(
                        icon = Icons.Filled.Spellcheck,
                        title = "Suggestions & Dictionary",
                        subtitle = "$customDictionaryCount learned word(s) · Edit, delete & JSON backup",
                        tag = "kb_menu_suggestions",
                        onClick = { onOpenSection(SettingsSection.SUGGESTIONS) }
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    SettingsMenuRow(
                        icon = Icons.Filled.Security,
                        title = "Permission Manager",
                        subtitle = "$grantedPermissionsCount/9 Granted · Accessibility, OCR, SMS, Storage & IME",
                        tag = "kb_menu_permissions",
                        onClick = { onOpenSection(SettingsSection.PERMISSIONS) }
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SettingsMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(22.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Open $title",
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Dedicated Languages sub-screen inside KB Settings.
 */
@Composable
fun KeyboardLanguagesScreen(
    keyboardSettings: KeyboardSettings,
    onToggleLanguage: (KeyboardLanguageId, Boolean) -> Unit,
    onSetActiveLanguage: (KeyboardLanguageId) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SubScreenHeader(
                title = "Languages",
                subtitle = "${keyboardSettings.enabledLanguages.size} of ${KeyboardLanguageId.entries.size} layouts enabled · Switch anytime with 🌐",
                onBack = onBack
            )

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
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * Dedicated Preferences sub-screen inside KB Settings grouping typing, key display,
 * feedback, gestures, layout height/one-handed mode, and key appearance controls.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyboardPreferencesScreen(
    keyboardSettings: KeyboardSettings,
    onShowSuggestionStripChange: (Boolean) -> Unit,
    onShowNumberRowChange: (Boolean) -> Unit,
    onShowCommaKeyChange: (Boolean) -> Unit,
    onShowPeriodKeyChange: (Boolean) -> Unit,
    onLongPressForSymbolsChange: (Boolean) -> Unit,
    onAllCapsLockChange: (Boolean) -> Unit,
    onAutoCapChange: (Boolean) -> Unit,
    onDoubleSpaceChange: (Boolean) -> Unit,
    onLongPressDelayChange: (Int) -> Unit,
    onSoundEnabledChange: (Boolean) -> Unit,
    onSoundVolumeChange: (Float) -> Unit,
    onSelectSoundStyle: (String) -> Unit,
    onPreviewSoundStyle: (String) -> Unit,
    onImportCustomSound: () -> Unit,
    onClearCustomSound: () -> Unit,
    onResetSoundStyle: () -> Unit,
    onHapticEnabledChange: (Boolean) -> Unit,
    onHapticIntensityChange: (Float) -> Unit,
    onKeyPopupChange: (Boolean) -> Unit,
    onSpacebarCursorChange: (Boolean) -> Unit,
    onSwipeDeleteChange: (Boolean) -> Unit,
    onHeightPresetChange: (KeyboardHeightPreset) -> Unit,
    onOneHandedModeChange: (OneHandedMode) -> Unit,
    onResetPositionAndSize: () -> Unit,
    onShowKeyBordersChange: (Boolean) -> Unit,
    onKeyCornerRadiusChange: (Float) -> Unit,
    onShowKeyShadowChange: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var showSoundPickerDialog by remember { mutableStateOf(false) }

    if (showSoundPickerDialog) {
        KeypressSoundPickerDialog(
            selectedStyleId = keyboardSettings.keypressSoundStyleId,
            customSoundPath = keyboardSettings.customKeypressSoundPath,
            customSoundName = keyboardSettings.customKeypressSoundName,
            onSelectStyle = onSelectSoundStyle,
            onPreviewStyle = onPreviewSoundStyle,
            onImportCustomSound = onImportCustomSound,
            onClearCustomSound = onClearCustomSound,
            onResetSoundStyle = onResetSoundStyle,
            onDismiss = { showSoundPickerDialog = false }
        )
    }

    val activeSoundDisplay = remember(
        keyboardSettings.keypressSoundStyleId,
        keyboardSettings.customKeypressSoundPath,
        keyboardSettings.customKeypressSoundName
    ) {
        if (keyboardSettings.keypressSoundStyleId == KeypressSoundCatalog.CUSTOM_STYLE_ID &&
            !keyboardSettings.customKeypressSoundPath.isNullOrBlank()
        ) {
            "Custom: ${keyboardSettings.customKeypressSoundName ?: "Imported Audio"}"
        } else {
            val profile = KeypressSoundCatalog.findById(keyboardSettings.keypressSoundStyleId)
            "#${profile.index} ${profile.name} · ${profile.category.label}"
        }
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
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SubScreenHeader(
                title = "Preferences",
                subtitle = "Keys, capitalization, sound, vibration, and gestures",
                onBack = onBack
            )

            // Typing & Key Display
            SettingsSectionCard(title = "Typing & Key Display") {
                ToggleRow(
                    title = "Suggestion strip",
                    subtitle = "Show suggestions and access features",
                    checked = keyboardSettings.showSuggestionStrip,
                    onCheckedChange = onShowSuggestionStripChange,
                    tag = "setting_suggestion_strip"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Number Row",
                    subtitle = "Always show 1–0 (or localized digits) above the top letter row",
                    checked = keyboardSettings.showNumberRow,
                    onCheckedChange = onShowNumberRowChange,
                    tag = "setting_number_row"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Comma Key (,)",
                    subtitle = "Show a dedicated comma key to the left of the spacebar",
                    checked = keyboardSettings.showCommaKey,
                    onCheckedChange = onShowCommaKeyChange,
                    tag = "setting_comma_key"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Full Stop Key (. / ।)",
                    subtitle = "Show a dedicated period / dari key to the right of the spacebar",
                    checked = keyboardSettings.showPeriodKey,
                    onCheckedChange = onShowPeriodKeyChange,
                    tag = "setting_period_key"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Touch & Hold Keys for Symbols",
                    subtitle = "Show subtle symbol hints on letter keys and hold any key to pick symbols or accents",
                    checked = keyboardSettings.longPressForSymbols,
                    onCheckedChange = onLongPressForSymbolsChange,
                    tag = "setting_long_press_symbols"
                )
                if (keyboardSettings.longPressForSymbols) {
                    SliderRow(
                        label = "Long-Press Key Delay: ${keyboardSettings.longPressDelayMs} ms",
                        value = keyboardSettings.longPressDelayMs.toFloat(),
                        range = 150f..500f,
                        onValueChange = { onLongPressDelayChange(it.toInt()) }
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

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
            }

            // Key Feedback & Sound
            SettingsSectionCard(title = "Key Feedback & Sound") {
                ToggleRow(
                    title = "Keypress Sound",
                    subtitle = "Play crisp audio click on keypress",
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

                // Keypress Sound Style Selector (100 built-in styles + Custom audio + Instant Preview)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { showSoundPickerDialog = true }
                        .padding(vertical = 6.dp)
                        .testTag("setting_sound_style_selector"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Keypress Sound Style",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = activeSoundDisplay,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = { onPreviewSoundStyle(keyboardSettings.keypressSoundStyleId) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("btn_preview_active_sound")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Preview active keypress sound",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Browse 100 keypress sound styles",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ToggleRow(
                    title = "Keypress Vibration (Haptic)",
                    subtitle = "Tactile vibration feedback when typing",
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

            // Gestures & Layout
            SettingsSectionCard(title = "Gestures & Layout") {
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
                    subtitle = "Slide left from Backspace to quickly delete whole words",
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
                            selected = !keyboardSettings.isFloatingMode && keyboardSettings.oneHandedMode == mode,
                            onClick = { onOneHandedModeChange(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }

                OutlinedButton(
                    onClick = onResetPositionAndSize,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("setting_reset_size_position")
                ) {
                    Icon(
                        imageVector = Icons.Filled.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Reset Keyboard Height & Position")
                }
            }

            // Key Style
            SettingsSectionCard(title = "Key Style") {
                ToggleRow(
                    title = "Show Key Borders",
                    subtitle = "Outline individual keys or use a clean borderless style",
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
                    subtitle = "Subtle shadow under each key for tactile depth",
                    checked = keyboardSettings.keyDesign.showKeyShadow,
                    onCheckedChange = onShowKeyShadowChange,
                    tag = "setting_show_key_shadow"
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
internal fun SubScreenHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("settings_subscreen_back_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back to Keyboard Settings",
                tint = MaterialTheme.colorScheme.onBackground
            )
        }
        Spacer(Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
