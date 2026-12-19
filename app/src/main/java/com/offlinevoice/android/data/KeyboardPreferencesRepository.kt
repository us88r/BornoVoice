package com.offlinevoice.android.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.offlinevoice.core.keyboard.EmojiSkinTone
import com.offlinevoice.core.keyboard.KeyCornerStyle
import com.offlinevoice.core.keyboard.KeyDesignConfig
import com.offlinevoice.core.keyboard.KeyboardHeightPreset
import com.offlinevoice.core.keyboard.KeyboardLanguageId
import com.offlinevoice.core.keyboard.KeyboardSettings
import com.offlinevoice.core.keyboard.KeypressSoundCatalog
import com.offlinevoice.core.keyboard.OneHandedMode
import com.offlinevoice.core.keyboard.OutputScriptStyle
import com.offlinevoice.core.keyboard.TranslationLanguageCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Shared reactive preferences store for all Keyboard Settings, 100+ Themes,
 * Key Design Customization, Enabled Languages, Recent Emojis, and Skin Tone.
 * Immediately syncs state between MainActivity and VoiceKeyboardIME.
 */
class KeyboardPreferencesRepository(context: Context) {

    companion object {
        private const val TAG = "KeyboardPrefsRepo"
        private const val PREFS_NAME = "borno_voice_keyboard_prefs"
        private const val MAX_RECENT_EMOJIS = 36

        private const val K_SHOW_NUMBER_ROW = "show_number_row"
        private const val K_SHOW_COMMA_KEY = "show_comma_key"
        private const val K_SHOW_PERIOD_KEY = "show_period_key"
        private const val K_LONG_PRESS_SYMBOLS = "long_press_for_symbols"
        private const val K_SHOW_SUGGESTION_STRIP = "show_suggestion_strip"
        private const val K_SOUND_ENABLED = "keypress_sound_enabled"
        private const val K_SOUND_VOLUME = "keypress_sound_volume"
        private const val K_SOUND_STYLE_ID = "keypress_sound_style_id"
        private const val K_CUSTOM_SOUND_PATH = "custom_keypress_sound_path"
        private const val K_CUSTOM_SOUND_NAME = "custom_keypress_sound_name"
        private const val K_HAPTIC_ENABLED = "haptic_enabled"
        private const val K_HAPTIC_INTENSITY = "haptic_intensity"
        private const val K_KEY_POPUP = "key_popup_enabled"
        private const val K_ALL_CAPS_LOCK = "all_caps_lock"
        private const val K_AUTO_CAP = "auto_capitalization"
        private const val K_DOUBLE_SPACE = "double_space_period"
        private const val K_LONG_PRESS_DELAY = "long_press_delay_ms"
        private const val K_SWIPE_DELETE = "swipe_delete_enabled"
        private const val K_SPACE_CURSOR = "spacebar_cursor_control"
        private const val K_HEIGHT_PRESET = "height_preset"
        private const val K_KEYBOARD_HEIGHT_DP = "keyboard_height_dp"
        private const val K_CUSTOM_ROW_HEIGHT = "custom_row_height_dp"
        private const val K_KEYBOARD_WIDTH_FRACTION = "keyboard_width_fraction"
        private const val K_CUSTOM_WIDTH_FRACTION = "custom_width_fraction"
        private const val K_ONE_HANDED = "one_handed_mode"
        private const val K_IS_FLOATING = "is_floating_mode"
        private const val K_FLOATING_WIDTH = "floating_width_fraction"
        private const val K_FLOATING_OFFSET_X = "floating_offset_x_dp"
        private const val K_FLOATING_BOTTOM_LIFT = "floating_bottom_lift_dp"
        private const val K_ENABLED_LANGS = "enabled_languages"
        private const val K_ACTIVE_LANG = "active_language"
        private const val K_THEME_ID = "selected_theme_id"
        private const val K_KEY_BORDERS = "key_borders"
        private const val K_CORNER_STYLE = "key_corner_style"
        private const val K_CORNER_RADIUS_DP = "key_corner_radius_dp"
        private const val K_KEY_SHADOW = "key_shadow"
        private const val K_BG_PATH = "custom_bg_path"
        private const val K_BG_BLUR = "custom_bg_blur"
        private const val K_BG_DIM = "custom_bg_dim"
        private const val K_RECENT_EMOJIS = "recent_emojis"
        private const val K_SKIN_TONE = "emoji_skin_tone"
        private const val K_VOICE_TARGET_LANG = "voice_target_lang_code"
        private const val K_VOICE_SCRIPT_STYLE = "voice_output_script_style"
        private const val K_TRANSLATE_SOURCE_LANG = "translate_source_lang_code"
        private const val K_TRANSLATE_TARGET_LANG = "translate_target_lang_code"
        private const val K_TRANSLATE_SCRIPT_STYLE = "translate_output_script_style"
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<KeyboardSettings> = _settings.asStateFlow()

    private val _recentEmojis = MutableStateFlow(readRecentEmojis())
    val recentEmojis: StateFlow<List<String>> = _recentEmojis.asStateFlow()

    private val _skinTone = MutableStateFlow(
        EmojiSkinTone.fromNameOrDefault(prefs.getString(K_SKIN_TONE, null))
    )
    val skinTone: StateFlow<EmojiSkinTone> = _skinTone.asStateFlow()

    fun updateSettings(transform: (KeyboardSettings) -> KeyboardSettings) {
        synchronized(this) {
            val next = transform(_settings.value)
            writeSettings(next)
            _settings.value = next
        }
    }

    fun selectTheme(themeId: String) {
        updateSettings { it.copy(selectedThemeId = themeId) }
    }

    fun updateKeyDesign(transform: (KeyDesignConfig) -> KeyDesignConfig) {
        updateSettings { it.copy(keyDesign = transform(it.keyDesign)) }
    }

    fun setAllCapsLock(enabled: Boolean) {
        updateSettings { it.copy(allCapsLock = enabled) }
    }

    fun resetPositionAndSize() {
        updateSettings {
            it.copy(
                heightPreset = KeyboardHeightPreset.NORMAL,
                keyboardHeightDp = KeyboardSettings.DEFAULT_KEYBOARD_HEIGHT_DP,
                customRowHeightDp = KeyboardSettings.DEFAULT_ROW_HEIGHT_DP,
                customWidthFraction = KeyboardSettings.DEFAULT_WIDTH_FRACTION,
                oneHandedMode = OneHandedMode.OFF,
                isFloatingMode = true,
                floatingWidthFraction = KeyboardSettings.DEFAULT_WIDTH_FRACTION,
                floatingOffsetXDp = KeyboardSettings.DEFAULT_OFFSET_X_DP,
                floatingBottomLiftDp = KeyboardSettings.DEFAULT_BOTTOM_LIFT_DP
            )
        }
    }

    fun replaceAllFromBackup(
        restoredSettings: KeyboardSettings,
        restoredRecentEmojis: List<String>,
        restoredSkinTone: EmojiSkinTone
    ) {
        synchronized(this) {
            val preservedBg = _settings.value.keyDesign.customBackgroundPath
            val merged = restoredSettings.copy(
                keyDesign = restoredSettings.keyDesign.copy(
                    customBackgroundPath = restoredSettings.keyDesign.customBackgroundPath ?: preservedBg
                )
            )
            writeSettings(merged)
            _settings.value = merged

            val trimmedEmojis = restoredRecentEmojis.distinct().take(MAX_RECENT_EMOJIS)
            _recentEmojis.value = trimmedEmojis
            _skinTone.value = restoredSkinTone
            prefs.edit()
                .putString(K_RECENT_EMOJIS, trimmedEmojis.joinToString("\u001F"))
                .putString(K_SKIN_TONE, restoredSkinTone.name)
                .apply()
        }
    }

    fun setActiveLanguage(language: KeyboardLanguageId) {
        updateSettings { prev ->
            val enabled = if (language in prev.enabledLanguages) {
                prev.enabledLanguages
            } else {
                prev.enabledLanguages + language
            }
            prev.copy(enabledLanguages = enabled, activeLanguage = language)
        }
    }

    fun cycleNextLanguage(forward: Boolean = true): KeyboardLanguageId {
        var chosen = KeyboardLanguageId.EN_QWERTY
        updateSettings { prev ->
            val list = prev.enabledLanguages.ifEmpty { listOf(KeyboardLanguageId.EN_QWERTY) }
            val idx = list.indexOf(prev.activeLanguage).coerceAtLeast(0)
            val nextIdx = if (forward) {
                (idx + 1) % list.size
            } else {
                (idx - 1 + list.size) % list.size
            }
            chosen = list[nextIdx]
            prev.copy(activeLanguage = chosen)
        }
        return chosen
    }

    fun toggleLanguageEnabled(language: KeyboardLanguageId, enabled: Boolean) {
        updateSettings { prev ->
            val nextList = if (enabled) {
                (prev.enabledLanguages + language).distinct()
            } else {
                val filtered = prev.enabledLanguages.filterNot { it == language }
                filtered.ifEmpty { listOf(KeyboardLanguageId.EN_QWERTY) }
            }
            val nextActive = if (prev.activeLanguage in nextList) {
                prev.activeLanguage
            } else {
                nextList.first()
            }
            prev.copy(enabledLanguages = nextList, activeLanguage = nextActive)
        }
    }

    fun recordRecentEmoji(glyph: String) {
        synchronized(this) {
            val next = (listOf(glyph) + _recentEmojis.value.filterNot { it == glyph })
                .take(MAX_RECENT_EMOJIS)
            _recentEmojis.value = next
            prefs.edit().putString(K_RECENT_EMOJIS, next.joinToString("\u001F")).apply()
        }
    }

    fun setEmojiSkinTone(tone: EmojiSkinTone) {
        _skinTone.value = tone
        prefs.edit().putString(K_SKIN_TONE, tone.name).apply()
    }

    /**
     * Copies a user-chosen gallery photo (from Android Photo Picker) into internal app storage
     * scaled efficiently for zero-lag IME rendering.
     */
    suspend fun saveCustomBackgroundImage(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val rawBitmap = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return@withContext null

            val maxDim = 1080
            val scale = minOf(
                1f,
                maxDim.toFloat() / maxOf(rawBitmap.width, rawBitmap.height).coerceAtLeast(1)
            )
            val finalBitmap = if (scale < 0.99f) {
                Bitmap.createScaledBitmap(
                    rawBitmap,
                    (rawBitmap.width * scale).toInt().coerceAtLeast(1),
                    (rawBitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                rawBitmap
            }

            val dest = File(appContext.filesDir, "keyboard_custom_bg.jpg")
            FileOutputStream(dest).use { out ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            if (finalBitmap !== rawBitmap) {
                finalBitmap.recycle()
            }
            rawBitmap.recycle()

            val path = dest.absolutePath
            updateKeyDesign { it.copy(customBackgroundPath = path) }
            path
        } catch (e: Exception) {
            Log.e(TAG, "Failed saving custom keyboard background: ${e.message}")
            null
        }
    }

    fun clearCustomBackgroundImage() {
        val currentPath = _settings.value.keyDesign.customBackgroundPath
        if (!currentPath.isNullOrEmpty()) {
            try {
                File(currentPath).delete()
            } catch (_: Exception) {
            }
        }
        updateKeyDesign { it.copy(customBackgroundPath = null) }
    }

    /**
     * Copies a user-selected audio file (from zero-permission SAF picker) into internal storage
     * for low-latency SoundPool playback and activates the custom sound style.
     */
    suspend fun saveCustomKeypressSound(uri: Uri): Pair<String, String>? = withContext(Dispatchers.IO) {
        try {
            val displayName = resolveDisplayName(uri) ?: "Custom Sound"
            val ext = displayName.substringAfterLast('.', "").lowercase()
                .takeIf { it in setOf("wav", "mp3", "ogg", "m4a", "aac", "flac") }
                ?: "audio"

            // Remove any previous custom keypress sound file
            _settings.value.customKeypressSoundPath?.let { old ->
                try {
                    File(old).delete()
                } catch (_: Exception) {
                }
            }

            val dest = File(appContext.filesDir, "custom_keypress_sound_${System.currentTimeMillis()}.$ext")
            val copiedBytes = appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null

            if (copiedBytes <= 0L) {
                dest.delete()
                return@withContext null
            }

            val path = dest.absolutePath
            updateSettings {
                it.copy(
                    keypressSoundEnabled = true,
                    keypressSoundStyleId = KeypressSoundCatalog.CUSTOM_STYLE_ID,
                    customKeypressSoundPath = path,
                    customKeypressSoundName = displayName
                )
            }
            path to displayName
        } catch (e: Exception) {
            Log.e(TAG, "Failed saving custom keypress sound: ${e.message}")
            null
        }
    }

    fun clearCustomKeypressSound() {
        val currentPath = _settings.value.customKeypressSoundPath
        if (!currentPath.isNullOrEmpty()) {
            try {
                File(currentPath).delete()
            } catch (_: Exception) {
            }
        }
        updateSettings {
            val nextStyle = if (it.keypressSoundStyleId == KeypressSoundCatalog.CUSTOM_STYLE_ID) {
                KeypressSoundCatalog.DEFAULT_STYLE_ID
            } else {
                it.keypressSoundStyleId
            }
            it.copy(
                keypressSoundStyleId = nextStyle,
                customKeypressSoundPath = null,
                customKeypressSoundName = null
            )
        }
    }

    /**
     * Restores the original default keypress sound style and removes any custom audio file.
     */
    fun resetKeypressSoundStyle() {
        val currentPath = _settings.value.customKeypressSoundPath
        if (!currentPath.isNullOrEmpty()) {
            try {
                File(currentPath).delete()
            } catch (_: Exception) {
            }
        }
        updateSettings {
            it.copy(
                keypressSoundStyleId = KeypressSoundCatalog.DEFAULT_STYLE_ID,
                customKeypressSoundPath = null,
                customKeypressSoundName = null
            )
        }
    }

    fun setVoiceTargetLanguage(code: String) {
        val normalized = TranslationLanguageCatalog.normalizeCode(code)
        updateSettings { it.copy(voiceTargetLanguageCode = normalized) }
    }

    fun setVoiceOutputScriptStyle(style: OutputScriptStyle) {
        updateSettings { it.copy(voiceOutputScriptStyle = style) }
    }

    fun setTranslateSourceLanguage(code: String) {
        val normalized = TranslationLanguageCatalog.normalizeCode(code)
        updateSettings { it.copy(translateSourceLangCode = normalized) }
    }

    fun setTranslateTargetLanguage(code: String) {
        val normalized = TranslationLanguageCatalog.normalizeCode(code)
            .takeIf { it != TranslationLanguageCatalog.AUTO_CODE } ?: "en"
        updateSettings { it.copy(translateTargetLangCode = normalized) }
    }

    fun setTranslateOutputScriptStyle(style: OutputScriptStyle) {
        updateSettings { it.copy(translateOutputScriptStyle = style) }
    }

    fun swapTranslateLanguages() {
        updateSettings { prev ->
            val currentSrc = prev.translateSourceLangCode
            val currentTgt = prev.translateTargetLangCode
            if (currentSrc == TranslationLanguageCatalog.AUTO_CODE) {
                val fallbackTgt = if (currentTgt == "en") "bn" else "en"
                prev.copy(
                    translateSourceLangCode = currentTgt,
                    translateTargetLangCode = fallbackTgt
                )
            } else {
                prev.copy(
                    translateSourceLangCode = currentTgt,
                    translateTargetLangCode = currentSrc
                )
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readRecentEmojis(): List<String> {
        val raw = prefs.getString(K_RECENT_EMOJIS, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split("\u001F").filter { it.isNotEmpty() }.take(MAX_RECENT_EMOJIS)
    }

    private fun readSettings(): KeyboardSettings {
        val enabledRaw = prefs.getString(K_ENABLED_LANGS, null)
        val enabledLangs = if (enabledRaw.isNullOrBlank()) {
            KeyboardLanguageId.defaultEnabled
        } else {
            enabledRaw.split(",")
                .mapNotNull { name -> KeyboardLanguageId.entries.firstOrNull { it.name == name } }
                .ifEmpty { KeyboardLanguageId.defaultEnabled }
        }
        val activeLang = KeyboardLanguageId.fromNameOrDefault(prefs.getString(K_ACTIVE_LANG, null))
            .let { if (it in enabledLangs) it else enabledLangs.first() }

        val savedBgPath = prefs.getString(K_BG_PATH, null)?.takeIf { File(it).exists() }

        val cornerStyle = KeyCornerStyle.fromNameOrDefault(prefs.getString(K_CORNER_STYLE, null))
        val cornerRadiusDp = prefs.getFloat(K_CORNER_RADIUS_DP, cornerStyle.radiusDp).coerceIn(0f, 20f)

        val rawKeyboardHeightDp = prefs.getInt(K_KEYBOARD_HEIGHT_DP, KeyboardSettings.DEFAULT_KEYBOARD_HEIGHT_DP)
        val safeKeyboardHeightDp = if (rawKeyboardHeightDp >= KeyboardSettings.MIN_KEYBOARD_HEIGHT_DP) {
            rawKeyboardHeightDp.coerceAtMost(900)
        } else {
            0
        }
        val rawCustomHeight = prefs.getInt(K_CUSTOM_ROW_HEIGHT, KeyboardSettings.DEFAULT_ROW_HEIGHT_DP)
        val safeCustomHeight = if (rawCustomHeight in KeyboardSettings.MIN_ROW_HEIGHT_DP..KeyboardSettings.MAX_ROW_HEIGHT_DP) {
            rawCustomHeight
        } else {
            0
        }
        val savedFloating = prefs.getBoolean(K_IS_FLOATING, true)
        val legacyFloatWidth = prefs.getFloat(K_FLOATING_WIDTH, KeyboardSettings.DEFAULT_WIDTH_FRACTION)
            .coerceIn(KeyboardSettings.MIN_WIDTH_FRACTION, 1.0f)
        val customWidth = when {
            prefs.contains(K_KEYBOARD_WIDTH_FRACTION) ->
                prefs.getFloat(K_KEYBOARD_WIDTH_FRACTION, KeyboardSettings.DEFAULT_WIDTH_FRACTION)
                    .coerceIn(KeyboardSettings.MIN_WIDTH_FRACTION, 1.0f)
            prefs.contains(K_CUSTOM_WIDTH_FRACTION) ->
                prefs.getFloat(K_CUSTOM_WIDTH_FRACTION, KeyboardSettings.DEFAULT_WIDTH_FRACTION)
                    .coerceIn(KeyboardSettings.MIN_WIDTH_FRACTION, 1.0f)
            savedFloating -> legacyFloatWidth
            else -> KeyboardSettings.DEFAULT_WIDTH_FRACTION
        }
        val offsetXDp = prefs.getInt(K_FLOATING_OFFSET_X, KeyboardSettings.DEFAULT_OFFSET_X_DP)
            .coerceIn(-240, 240)
        val bottomLiftDp = prefs.getInt(K_FLOATING_BOTTOM_LIFT, KeyboardSettings.DEFAULT_BOTTOM_LIFT_DP)
            .coerceIn(0, KeyboardSettings.MAX_BOTTOM_LIFT_DP)

        val savedCustomSoundPath = prefs.getString(K_CUSTOM_SOUND_PATH, null)?.takeIf { File(it).exists() }
        val savedCustomSoundName = if (savedCustomSoundPath != null) prefs.getString(K_CUSTOM_SOUND_NAME, null) else null
        val rawStyleId = prefs.getString(K_SOUND_STYLE_ID, KeypressSoundCatalog.DEFAULT_STYLE_ID)
            ?: KeypressSoundCatalog.DEFAULT_STYLE_ID
        val resolvedStyleId = if (rawStyleId == KeypressSoundCatalog.CUSTOM_STYLE_ID && savedCustomSoundPath != null) {
            KeypressSoundCatalog.CUSTOM_STYLE_ID
        } else {
            KeypressSoundCatalog.findById(rawStyleId).id
        }

        return KeyboardSettings(
            showNumberRow = prefs.getBoolean(K_SHOW_NUMBER_ROW, true),
            showCommaKey = prefs.getBoolean(K_SHOW_COMMA_KEY, true),
            showPeriodKey = prefs.getBoolean(K_SHOW_PERIOD_KEY, true),
            longPressForSymbols = prefs.getBoolean(K_LONG_PRESS_SYMBOLS, true),
            showSuggestionStrip = prefs.getBoolean(K_SHOW_SUGGESTION_STRIP, true),
            keypressSoundEnabled = prefs.getBoolean(K_SOUND_ENABLED, false),
            keypressSoundVolume = prefs.getFloat(K_SOUND_VOLUME, 0.5f).coerceIn(0f, 1f),
            keypressSoundStyleId = resolvedStyleId,
            customKeypressSoundPath = savedCustomSoundPath,
            customKeypressSoundName = savedCustomSoundName,
            hapticEnabled = prefs.getBoolean(K_HAPTIC_ENABLED, true),
            hapticIntensity = prefs.getFloat(K_HAPTIC_INTENSITY, 0.6f).coerceIn(0f, 1f),
            keyPopupEnabled = prefs.getBoolean(K_KEY_POPUP, true),
            allCapsLock = prefs.getBoolean(K_ALL_CAPS_LOCK, false),
            autoCapitalization = prefs.getBoolean(K_AUTO_CAP, false),
            doubleSpacePeriod = prefs.getBoolean(K_DOUBLE_SPACE, true),
            longPressDelayMs = prefs.getInt(K_LONG_PRESS_DELAY, 280).coerceIn(150, 500),
            swipeDeleteEnabled = prefs.getBoolean(K_SWIPE_DELETE, true),
            spacebarCursorControl = prefs.getBoolean(K_SPACE_CURSOR, true),
            heightPreset = KeyboardHeightPreset.fromNameOrDefault(prefs.getString(K_HEIGHT_PRESET, null)),
            keyboardHeightDp = safeKeyboardHeightDp,
            customRowHeightDp = safeCustomHeight,
            customWidthFraction = customWidth,
            oneHandedMode = OneHandedMode.fromNameOrDefault(prefs.getString(K_ONE_HANDED, null)),
            isFloatingMode = customWidth < 0.995f || bottomLiftDp > 0 || offsetXDp != 0 || savedFloating,
            floatingWidthFraction = customWidth,
            floatingOffsetXDp = offsetXDp,
            floatingBottomLiftDp = bottomLiftDp,
            enabledLanguages = enabledLangs,
            activeLanguage = activeLang,
            selectedThemeId = prefs.getString(K_THEME_ID, "solid_amoled_black") ?: "solid_amoled_black",
            keyDesign = KeyDesignConfig(
                showKeyBorders = prefs.getBoolean(K_KEY_BORDERS, true),
                cornerStyle = cornerStyle,
                cornerRadiusDp = cornerRadiusDp,
                showKeyShadow = prefs.getBoolean(K_KEY_SHADOW, true),
                customBackgroundPath = savedBgPath,
                backgroundBlurRadius = prefs.getFloat(K_BG_BLUR, 0f).coerceIn(0f, 25f),
                backgroundDimOpacity = prefs.getFloat(K_BG_DIM, 0.45f).coerceIn(0f, 0.9f)
            ),
            voiceTargetLanguageCode = TranslationLanguageCatalog.normalizeCode(
                prefs.getString(K_VOICE_TARGET_LANG, TranslationLanguageCatalog.AUTO_CODE)
            ),
            voiceOutputScriptStyle = OutputScriptStyle.fromId(
                prefs.getString(K_VOICE_SCRIPT_STYLE, OutputScriptStyle.NATIVE.id)
            ),
            translateSourceLangCode = TranslationLanguageCatalog.normalizeCode(
                prefs.getString(K_TRANSLATE_SOURCE_LANG, TranslationLanguageCatalog.AUTO_CODE)
            ),
            translateTargetLangCode = TranslationLanguageCatalog.normalizeCode(
                prefs.getString(K_TRANSLATE_TARGET_LANG, "en")
            ).takeIf { it != TranslationLanguageCatalog.AUTO_CODE } ?: "en",
            translateOutputScriptStyle = OutputScriptStyle.fromId(
                prefs.getString(K_TRANSLATE_SCRIPT_STYLE, OutputScriptStyle.NATIVE.id)
            )
        )
    }

    private fun writeSettings(s: KeyboardSettings) {
        val widthFrac = s.effectiveWidthFraction
        val safeLift = s.floatingBottomLiftDp.coerceIn(0, KeyboardSettings.MAX_BOTTOM_LIFT_DP)
        val elevatedOrShifted = widthFrac < 0.995f || safeLift > 0 || s.floatingOffsetXDp != 0 || s.isFloatingMode
        prefs.edit()
            .putBoolean(K_SHOW_NUMBER_ROW, s.showNumberRow)
            .putBoolean(K_SHOW_COMMA_KEY, s.showCommaKey)
            .putBoolean(K_SHOW_PERIOD_KEY, s.showPeriodKey)
            .putBoolean(K_LONG_PRESS_SYMBOLS, s.longPressForSymbols)
            .putBoolean(K_SHOW_SUGGESTION_STRIP, s.showSuggestionStrip)
            .putBoolean(K_SOUND_ENABLED, s.keypressSoundEnabled)
            .putFloat(K_SOUND_VOLUME, s.keypressSoundVolume)
            .putString(K_SOUND_STYLE_ID, s.keypressSoundStyleId)
            .putString(K_CUSTOM_SOUND_PATH, s.customKeypressSoundPath)
            .putString(K_CUSTOM_SOUND_NAME, s.customKeypressSoundName)
            .putBoolean(K_HAPTIC_ENABLED, s.hapticEnabled)
            .putFloat(K_HAPTIC_INTENSITY, s.hapticIntensity)
            .putBoolean(K_KEY_POPUP, s.keyPopupEnabled)
            .putBoolean(K_ALL_CAPS_LOCK, s.allCapsLock)
            .putBoolean(K_AUTO_CAP, s.autoCapitalization)
            .putBoolean(K_DOUBLE_SPACE, s.doubleSpacePeriod)
            .putInt(K_LONG_PRESS_DELAY, s.longPressDelayMs)
            .putBoolean(K_SWIPE_DELETE, s.swipeDeleteEnabled)
            .putBoolean(K_SPACE_CURSOR, s.spacebarCursorControl)
            .putString(K_HEIGHT_PRESET, s.heightPreset.name)
            .putInt(K_KEYBOARD_HEIGHT_DP, s.keyboardHeightDp)
            .putInt(K_CUSTOM_ROW_HEIGHT, s.customRowHeightDp)
            .putFloat(K_KEYBOARD_WIDTH_FRACTION, widthFrac)
            .putFloat(K_CUSTOM_WIDTH_FRACTION, widthFrac)
            .putString(K_ONE_HANDED, s.oneHandedMode.name)
            .putBoolean(K_IS_FLOATING, elevatedOrShifted)
            .putFloat(K_FLOATING_WIDTH, widthFrac)
            .putInt(K_FLOATING_OFFSET_X, s.floatingOffsetXDp)
            .putInt(K_FLOATING_BOTTOM_LIFT, safeLift)
            .putString(K_ENABLED_LANGS, s.enabledLanguages.joinToString(",") { it.name })
            .putString(K_ACTIVE_LANG, s.activeLanguage.name)
            .putString(K_THEME_ID, s.selectedThemeId)
            .putBoolean(K_KEY_BORDERS, s.keyDesign.showKeyBorders)
            .putString(K_CORNER_STYLE, s.keyDesign.cornerStyle.name)
            .putFloat(K_CORNER_RADIUS_DP, s.keyDesign.cornerRadiusDp)
            .putBoolean(K_KEY_SHADOW, s.keyDesign.showKeyShadow)
            .putString(K_BG_PATH, s.keyDesign.customBackgroundPath)
            .putFloat(K_BG_BLUR, s.keyDesign.backgroundBlurRadius)
            .putFloat(K_BG_DIM, s.keyDesign.backgroundDimOpacity)
            .putString(K_VOICE_TARGET_LANG, s.voiceTargetLanguageCode)
            .putString(K_VOICE_SCRIPT_STYLE, s.voiceOutputScriptStyle.id)
            .putString(K_TRANSLATE_SOURCE_LANG, s.translateSourceLangCode)
            .putString(K_TRANSLATE_TARGET_LANG, s.translateTargetLangCode)
            .putString(K_TRANSLATE_SCRIPT_STYLE, s.translateOutputScriptStyle.id)
            .apply()
    }
}
