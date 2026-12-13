package com.offlinevoice.core.keyboard

/**
 * Supported global keyboard languages and input methods.
 * Pure Kotlin (no Android imports) for desktop reuse.
 */
enum class KeyboardLanguageId(
    val displayName: String,
    val nativeName: String,
    val shortCode: String,
    val isPhonetic: Boolean = false,
    val isRtl: Boolean = false,
    val periodChar: String = "."
) {
    EN_QWERTY("English (QWERTY)", "English", "EN"),
    BN_PROBHAT("Bangla (Probhat / National)", "বাংলা প্রভাত", "বাংলা", periodChar = "।"),
    BN_AVRO("Bangla (Avro Phonetic)", "বাংলা Avro", "Avro", isPhonetic = true, periodChar = "।"),
    HI_INSCRIPT("Hindi (InScript)", "हिन्दी InScript", "हिन्दी", periodChar = "।"),
    HI_PHONETIC("Hindi (Phonetic)", "हिन्दी Phonetic", "HI-Ph", isPhonetic = true, periodChar = "।"),
    ARABIC("Arabic", "العربية", "عربي", isRtl = true),
    URDU("Urdu", "اردو", "اردو", isRtl = true),
    SPANISH("Spanish", "Español", "ES"),
    FRENCH("French (AZERTY)", "Français", "FR"),
    GERMAN("German (QWERTZ)", "Deutsch", "DE"),
    RUSSIAN("Russian", "Русский", "RU"),
    JAPANESE("Japanese (Romaji → かな)", "日本語", "日本語", isPhonetic = true, periodChar = "。");

    companion object {
        val defaultEnabled: List<KeyboardLanguageId> = listOf(
            EN_QWERTY,
            BN_AVRO,
            BN_PROBHAT,
            HI_PHONETIC,
            ARABIC
        )

        fun fromNameOrDefault(name: String?): KeyboardLanguageId {
            return entries.firstOrNull { it.name == name } ?: EN_QWERTY
        }
    }
}

enum class KeyboardLayer {
    NORMAL,
    SHIFT,
    CAPS_LOCK,
    SYMBOLS_1,
    SYMBOLS_2
}

sealed interface KeyAction {
    data class Text(val output: String, val longPressOptions: List<String> = emptyList()) : KeyAction
    data object Shift : KeyAction
    data object Backspace : KeyAction
    data object ToggleSymbols : KeyAction
    data object ToggleSymbolsAlt : KeyAction
    data object Globe : KeyAction
    data object Emoji : KeyAction
    data object Space : KeyAction
    data object Enter : KeyAction
}

data class KeySpec(
    val label: String,
    val subLabel: String? = null,
    val action: KeyAction,
    val weight: Float = 1f,
    val isFunctional: Boolean = false,
    val isPrimaryAction: Boolean = false
)

enum class KeyboardHeightPreset(val label: String, val rowHeightDp: Int) {
    COMPACT("Compact", 42),
    NORMAL("Normal", 48),
    TALL("Tall", 54),
    EXTRA_TALL("Extra Tall", 60);

    companion object {
        fun fromNameOrDefault(name: String?): KeyboardHeightPreset =
            entries.firstOrNull { it.name == name } ?: NORMAL
    }
}

enum class OneHandedMode(val label: String) {
    OFF("Full Width"),
    LEFT("Left Hand"),
    RIGHT("Right Hand");

    companion object {
        fun fromNameOrDefault(name: String?): OneHandedMode =
            entries.firstOrNull { it.name == name } ?: OFF
    }
}

enum class KeyCornerStyle(val label: String, val radiusDp: Float) {
    SQUARE("Square", 3f),
    ROUNDED("Rounded", 8f),
    PILL("Pill", 18f);

    companion object {
        fun fromNameOrDefault(name: String?): KeyCornerStyle =
            entries.firstOrNull { it.name == name } ?: ROUNDED
    }
}

data class KeyDesignConfig(
    val showKeyBorders: Boolean = true,
    val cornerStyle: KeyCornerStyle = KeyCornerStyle.ROUNDED,
    val cornerRadiusDp: Float = KeyCornerStyle.ROUNDED.radiusDp,
    val showKeyShadow: Boolean = true,
    val customBackgroundPath: String? = null,
    val backgroundBlurRadius: Float = 0f, // 0..25f
    val backgroundDimOpacity: Float = 0.45f // 0.0..0.90f dark overlay for legibility
)

data class KeyboardSettings(
    // Preferences
    val showNumberRow: Boolean = true,
    val showCommaKey: Boolean = true,
    val showPeriodKey: Boolean = true,
    val longPressForSymbols: Boolean = true,
    val showSuggestionStrip: Boolean = true,
    val keypressSoundEnabled: Boolean = false,
    val keypressSoundVolume: Float = 0.5f,
    val hapticEnabled: Boolean = true,
    val hapticIntensity: Float = 0.6f,
    val keyPopupEnabled: Boolean = true,
    // Typing & Smart Features
    val allCapsLock: Boolean = false,
    val autoCapitalization: Boolean = true,
    val doubleSpacePeriod: Boolean = true,
    val longPressDelayMs: Int = 280, // 150..500ms
    val swipeDeleteEnabled: Boolean = true,
    val spacebarCursorControl: Boolean = true,
    // Layout, Resize & Reposition
    val heightPreset: KeyboardHeightPreset = KeyboardHeightPreset.NORMAL,
    val customRowHeightDp: Int = 0, // 0 = follow heightPreset; otherwise 34..72 dp
    val customWidthFraction: Float = 1.0f, // 0.68f..1.0f (1.0f = full screen width)
    val oneHandedMode: OneHandedMode = OneHandedMode.OFF,
    val isFloatingMode: Boolean = false,
    val floatingWidthFraction: Float = 1.0f, // legacy mirror kept for backward compatibility
    val floatingOffsetXDp: Int = 0, // horizontal offset from screen center in dp
    val floatingBottomLiftDp: Int = 0, // vertical lift above nav bar in dp (0..280)
    // Languages & Design
    val enabledLanguages: List<KeyboardLanguageId> = KeyboardLanguageId.defaultEnabled,
    val activeLanguage: KeyboardLanguageId = KeyboardLanguageId.EN_QWERTY,
    val selectedThemeId: String = "solid_amoled_black",
    val keyDesign: KeyDesignConfig = KeyDesignConfig()
) {
    val effectiveRowHeightDp: Int
        get() = if (customRowHeightDp in 34..72) customRowHeightDp else heightPreset.rowHeightDp

    val effectiveWidthFraction: Float
        get() = customWidthFraction.coerceIn(0.68f, 1.0f)

    val hasCustomPlacement: Boolean
        get() = effectiveWidthFraction < 0.995f || floatingBottomLiftDp > 0 || floatingOffsetXDp != 0 || isFloatingMode

    val hasCustomResizeOrMove: Boolean
        get() = hasCustomPlacement || customRowHeightDp in 34..72
}

data class ClipboardItem(
    val id: String,
    val text: String,
    val timestampMs: Long,
    val isPinned: Boolean = false
)
