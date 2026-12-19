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
    NUMBER_PAD,
    SYMBOLS_1,
    SYMBOLS_2
}

sealed interface KeyAction {
    data class Text(val output: String, val longPressOptions: List<String> = emptyList()) : KeyAction
    data class BanglaMatra(val consonant: String, val matra: String) : KeyAction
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
    val keypressSoundStyleId: String = KeypressSoundCatalog.DEFAULT_STYLE_ID,
    val customKeypressSoundPath: String? = null,
    val customKeypressSoundName: String? = null,
    val hapticEnabled: Boolean = true,
    val hapticIntensity: Float = 0.6f,
    val keyPopupEnabled: Boolean = true,
    // Typing & Smart Features
    val allCapsLock: Boolean = false,
    val autoCapitalization: Boolean = false,
    val doubleSpacePeriod: Boolean = true,
    val longPressDelayMs: Int = 280, // 150..500ms
    val swipeDeleteEnabled: Boolean = true,
    val spacebarCursorControl: Boolean = true,
    // Layout, Resize & Reposition
    val heightPreset: KeyboardHeightPreset = KeyboardHeightPreset.NORMAL,
    val keyboardHeightDp: Int = DEFAULT_KEYBOARD_HEIGHT_DP, // 0 = follow effectiveRowHeightDp; default 339dp (>= 180dp, <= 55% screen)
    val customRowHeightDp: Int = DEFAULT_ROW_HEIGHT_DP, // 0 = follow heightPreset; default 49dp
    val customWidthFraction: Float = DEFAULT_WIDTH_FRACTION, // 0.75f..1.0f (1.0f = full screen width)
    val oneHandedMode: OneHandedMode = OneHandedMode.OFF,
    val isFloatingMode: Boolean = true,
    val floatingWidthFraction: Float = DEFAULT_WIDTH_FRACTION, // legacy mirror kept for backward compatibility
    val floatingOffsetXDp: Int = DEFAULT_OFFSET_X_DP, // horizontal offset from screen center in dp
    val floatingBottomLiftDp: Int = DEFAULT_BOTTOM_LIFT_DP, // vertical lift above nav bar in dp (0..220)
    // Languages & Design
    val enabledLanguages: List<KeyboardLanguageId> = KeyboardLanguageId.defaultEnabled,
    val activeLanguage: KeyboardLanguageId = KeyboardLanguageId.EN_QWERTY,
    val selectedThemeId: String = "solid_amoled_black",
    val keyDesign: KeyDesignConfig = KeyDesignConfig(),
    // Voice Target Language, Script Style & Offline Translation
    val voiceTargetLanguageCode: String = TranslationLanguageCatalog.AUTO_CODE,
    val voiceOutputScriptStyle: OutputScriptStyle = OutputScriptStyle.NATIVE,
    val translateSourceLangCode: String = TranslationLanguageCatalog.AUTO_CODE,
    val translateTargetLangCode: String = "en",
    val translateOutputScriptStyle: OutputScriptStyle = OutputScriptStyle.NATIVE,
) {
    val effectiveRowHeightDp: Int
        get() = if (customRowHeightDp in MIN_ROW_HEIGHT_DP..MAX_ROW_HEIGHT_DP) {
            customRowHeightDp
        } else {
            heightPreset.rowHeightDp
        }

    val effectiveWidthFraction: Float
        get() = customWidthFraction.coerceIn(MIN_WIDTH_FRACTION, 1.0f)

    val keyboardWidthFraction: Float
        get() = effectiveWidthFraction

    val hasCustomPlacement: Boolean
        get() = effectiveWidthFraction < 0.995f || floatingBottomLiftDp > 0 || floatingOffsetXDp != 0 || isFloatingMode

    val hasCustomResizeOrMove: Boolean
        get() = keyboardHeightDp != DEFAULT_KEYBOARD_HEIGHT_DP ||
            effectiveWidthFraction < 0.995f ||
            floatingBottomLiftDp != DEFAULT_BOTTOM_LIFT_DP ||
            floatingOffsetXDp != DEFAULT_OFFSET_X_DP ||
            effectiveRowHeightDp != DEFAULT_ROW_HEIGHT_DP ||
            oneHandedMode != OneHandedMode.OFF

    companion object {
        const val MIN_KEYBOARD_HEIGHT_DP = 180
        const val DEFAULT_KEYBOARD_HEIGHT_DP = 339
        const val MAX_KEYBOARD_HEIGHT_SCREEN_FRACTION = 0.55f
        const val MIN_ROW_HEIGHT_DP = 26
        const val MAX_ROW_HEIGHT_DP = 96
        const val DEFAULT_ROW_HEIGHT_DP = 49
        const val MIN_WIDTH_FRACTION = 0.75f
        const val DEFAULT_WIDTH_FRACTION = 1.0f
        const val DEFAULT_OFFSET_X_DP = 0
        const val DEFAULT_BOTTOM_LIFT_DP = 31
        const val MAX_BOTTOM_LIFT_DP = 220
    }
}

data class ClipboardItem(
    val id: String,
    val text: String,
    val timestampMs: Long,
    val isPinned: Boolean = false
)
