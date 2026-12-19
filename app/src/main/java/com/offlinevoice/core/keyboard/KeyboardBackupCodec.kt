package com.offlinevoice.core.keyboard

/**
 * Platform-independent JSON backup payload and pure-Kotlin codec for exporting/restoring
 * BornoVoice keyboard preferences, custom dictionary/learned words, recent emojis, and clipboard history.
 * Zero Android dependencies so it works identically on JVM unit tests and future desktop builds.
 */
data class BornoVoiceBackupPayload(
    val version: Int = 1,
    val exportedAtMs: Long,
    val settings: KeyboardSettings,
    val customDictionary: Map<String, Int>,
    val clipboardHistory: List<ClipboardItem>,
    val recentEmojis: List<String>,
    val skinTone: EmojiSkinTone
)

object KeyboardBackupCodec {

    fun encode(payload: BornoVoiceBackupPayload): String {
        val sb = StringBuilder(2048)
        val s = payload.settings
        val kd = s.keyDesign

        sb.appendLine("{")
        sb.appendLine("  \"app\": \"BornoVoice\",")
        sb.appendLine("  \"version\": ${payload.version},")
        sb.appendLine("  \"exportedAtMs\": ${payload.exportedAtMs},")

        // Keyboard Settings
        sb.appendLine("  \"settings\": {")
        sb.appendLine("    \"showNumberRow\": ${s.showNumberRow},")
        sb.appendLine("    \"showCommaKey\": ${s.showCommaKey},")
        sb.appendLine("    \"showPeriodKey\": ${s.showPeriodKey},")
        sb.appendLine("    \"longPressForSymbols\": ${s.longPressForSymbols},")
        sb.appendLine("    \"showSuggestionStrip\": ${s.showSuggestionStrip},")
        sb.appendLine("    \"keypressSoundEnabled\": ${s.keypressSoundEnabled},")
        sb.appendLine("    \"keypressSoundVolume\": ${s.keypressSoundVolume},")
        sb.appendLine("    \"hapticEnabled\": ${s.hapticEnabled},")
        sb.appendLine("    \"hapticIntensity\": ${s.hapticIntensity},")
        sb.appendLine("    \"keyPopupEnabled\": ${s.keyPopupEnabled},")
        sb.appendLine("    \"allCapsLock\": ${s.allCapsLock},")
        sb.appendLine("    \"autoCapitalization\": ${s.autoCapitalization},")
        sb.appendLine("    \"doubleSpacePeriod\": ${s.doubleSpacePeriod},")
        sb.appendLine("    \"longPressDelayMs\": ${s.longPressDelayMs},")
        sb.appendLine("    \"swipeDeleteEnabled\": ${s.swipeDeleteEnabled},")
        sb.appendLine("    \"spacebarCursorControl\": ${s.spacebarCursorControl},")
        sb.appendLine("    \"heightPreset\": ${quote(s.heightPreset.name)},")
        sb.appendLine("    \"keyboardHeightDp\": ${s.keyboardHeightDp},")
        sb.appendLine("    \"customRowHeightDp\": ${s.customRowHeightDp},")
        sb.appendLine("    \"keyboardWidthFraction\": ${s.effectiveWidthFraction},")
        sb.appendLine("    \"customWidthFraction\": ${s.effectiveWidthFraction},")
        sb.appendLine("    \"oneHandedMode\": ${quote(s.oneHandedMode.name)},")
        sb.appendLine("    \"isFloatingMode\": ${s.hasCustomPlacement},")
        sb.appendLine("    \"floatingWidthFraction\": ${s.effectiveWidthFraction},")
        sb.appendLine("    \"floatingOffsetXDp\": ${s.floatingOffsetXDp},")
        sb.appendLine("    \"floatingBottomLiftDp\": ${s.floatingBottomLiftDp},")
        sb.appendLine("    \"enabledLanguages\": [${s.enabledLanguages.joinToString(", ") { quote(it.name) }}],")
        sb.appendLine("    \"activeLanguage\": ${quote(s.activeLanguage.name)},")
        sb.appendLine("    \"selectedThemeId\": ${quote(s.selectedThemeId)},")
        sb.appendLine("    \"keyDesign\": {")
        sb.appendLine("      \"showKeyBorders\": ${kd.showKeyBorders},")
        sb.appendLine("      \"cornerStyle\": ${quote(kd.cornerStyle.name)},")
        sb.appendLine("      \"cornerRadiusDp\": ${kd.cornerRadiusDp},")
        sb.appendLine("      \"showKeyShadow\": ${kd.showKeyShadow},")
        sb.appendLine("      \"backgroundBlurRadius\": ${kd.backgroundBlurRadius},")
        sb.appendLine("      \"backgroundDimOpacity\": ${kd.backgroundDimOpacity}")
        sb.appendLine("    }")
        sb.appendLine("  },")

        // Skin tone & Recent Emojis
        sb.appendLine("  \"skinTone\": ${quote(payload.skinTone.name)},")
        sb.appendLine("  \"recentEmojis\": [${payload.recentEmojis.joinToString(", ") { quote(it) }}],")

        // Custom Dictionary
        sb.appendLine("  \"customDictionary\": {")
        val dictEntries = payload.customDictionary.entries.toList()
        dictEntries.forEachIndexed { idx, (word, count) ->
            val comma = if (idx < dictEntries.lastIndex) "," else ""
            sb.appendLine("    ${quote(word)}: $count$comma")
        }
        sb.appendLine("  },")

        // Clipboard History
        sb.appendLine("  \"clipboardHistory\": [")
        payload.clipboardHistory.forEachIndexed { idx, clip ->
            val comma = if (idx < payload.clipboardHistory.lastIndex) "," else ""
            sb.append("    {")
            sb.append("\"id\": ${quote(clip.id)}, ")
            sb.append("\"text\": ${quote(clip.text)}, ")
            sb.append("\"timestampMs\": ${clip.timestampMs}, ")
            sb.append("\"isPinned\": ${clip.isPinned}")
            sb.appendLine("}$comma")
        }
        sb.appendLine("  ]")
        sb.append("}")
        return sb.toString()
    }

    fun decode(jsonText: String): BornoVoiceBackupPayload {
        val root = MiniJsonParser(jsonText).parseValue() as? Map<*, *>
            ?: throw IllegalArgumentException("Invalid backup JSON: root must be a JSON object.")

        val version = (root["version"] as? Number)?.toInt() ?: 1
        val exportedAtMs = (root["exportedAtMs"] as? Number)?.toLong() ?: 0L

        val settingsMap = root["settings"] as? Map<*, *> ?: emptyMap<String, Any?>()
        val keyDesignMap = settingsMap["keyDesign"] as? Map<*, *> ?: emptyMap<String, Any?>()

        val enabledLangs = (settingsMap["enabledLanguages"] as? List<*>)
            ?.mapNotNull { item ->
                val name = item as? String ?: return@mapNotNull null
                KeyboardLanguageId.entries.firstOrNull { it.name == name }
            }
            ?.distinct()
            ?.ifEmpty { KeyboardLanguageId.defaultEnabled }
            ?: KeyboardLanguageId.defaultEnabled

        val activeLang = KeyboardLanguageId.fromNameOrDefault(settingsMap["activeLanguage"] as? String)
            .let { if (it in enabledLangs) it else enabledLangs.first() }

        val cornerStyle = KeyCornerStyle.fromNameOrDefault(keyDesignMap["cornerStyle"] as? String)
        val cornerRadiusDp = keyDesignMap.floatOr("cornerRadiusDp", cornerStyle.radiusDp).coerceIn(0f, 20f)

        val settings = KeyboardSettings(
            showNumberRow = settingsMap.boolOr("showNumberRow", true),
            showCommaKey = settingsMap.boolOr("showCommaKey", true),
            showPeriodKey = settingsMap.boolOr("showPeriodKey", true),
            longPressForSymbols = settingsMap.boolOr("longPressForSymbols", true),
            showSuggestionStrip = settingsMap.boolOr("showSuggestionStrip", true),
            keypressSoundEnabled = settingsMap.boolOr("keypressSoundEnabled", false),
            keypressSoundVolume = settingsMap.floatOr("keypressSoundVolume", 0.5f).coerceIn(0f, 1f),
            hapticEnabled = settingsMap.boolOr("hapticEnabled", true),
            hapticIntensity = settingsMap.floatOr("hapticIntensity", 0.6f).coerceIn(0f, 1f),
            keyPopupEnabled = settingsMap.boolOr("keyPopupEnabled", true),
            allCapsLock = settingsMap.boolOr("allCapsLock", false),
            autoCapitalization = settingsMap.boolOr("autoCapitalization", false),
            doubleSpacePeriod = settingsMap.boolOr("doubleSpacePeriod", true),
            longPressDelayMs = settingsMap.intOr("longPressDelayMs", 280).coerceIn(150, 500),
            swipeDeleteEnabled = settingsMap.boolOr("swipeDeleteEnabled", true),
            spacebarCursorControl = settingsMap.boolOr("spacebarCursorControl", true),
            heightPreset = KeyboardHeightPreset.fromNameOrDefault(settingsMap["heightPreset"] as? String),
            keyboardHeightDp = settingsMap.intOr("keyboardHeightDp", KeyboardSettings.DEFAULT_KEYBOARD_HEIGHT_DP).let {
                if (it >= KeyboardSettings.MIN_KEYBOARD_HEIGHT_DP) it.coerceAtMost(900) else 0
            },
            customRowHeightDp = settingsMap.intOr("customRowHeightDp", KeyboardSettings.DEFAULT_ROW_HEIGHT_DP).let {
                if (it == 0) 0 else it.coerceIn(KeyboardSettings.MIN_ROW_HEIGHT_DP, KeyboardSettings.MAX_ROW_HEIGHT_DP)
            },
            customWidthFraction = run {
                val explicitKb = (settingsMap["keyboardWidthFraction"] as? Number)?.toFloat()
                val explicitCustom = (settingsMap["customWidthFraction"] as? Number)?.toFloat()
                val legacyFloat = settingsMap.boolOr("isFloatingMode", true)
                val legacyW = settingsMap.floatOr("floatingWidthFraction", KeyboardSettings.DEFAULT_WIDTH_FRACTION)
                (explicitKb ?: explicitCustom ?: if (legacyFloat) legacyW else KeyboardSettings.DEFAULT_WIDTH_FRACTION)
                    .coerceIn(KeyboardSettings.MIN_WIDTH_FRACTION, 1.0f)
            },
            oneHandedMode = OneHandedMode.fromNameOrDefault(settingsMap["oneHandedMode"] as? String),
            isFloatingMode = settingsMap.boolOr("isFloatingMode", true),
            floatingWidthFraction = settingsMap.floatOr("floatingWidthFraction", KeyboardSettings.DEFAULT_WIDTH_FRACTION)
                .coerceIn(KeyboardSettings.MIN_WIDTH_FRACTION, 1.0f),
            floatingOffsetXDp = settingsMap.intOr("floatingOffsetXDp", KeyboardSettings.DEFAULT_OFFSET_X_DP)
                .coerceIn(-240, 240),
            floatingBottomLiftDp = settingsMap.intOr("floatingBottomLiftDp", KeyboardSettings.DEFAULT_BOTTOM_LIFT_DP)
                .coerceIn(0, KeyboardSettings.MAX_BOTTOM_LIFT_DP),
            enabledLanguages = enabledLangs,
            activeLanguage = activeLang,
            selectedThemeId = (settingsMap["selectedThemeId"] as? String)
                ?.takeIf { id -> KeyboardThemeCatalog.allThemes.any { it.id == id } }
                ?: "solid_amoled_black",
            keyDesign = KeyDesignConfig(
                showKeyBorders = keyDesignMap.boolOr("showKeyBorders", true),
                cornerStyle = cornerStyle,
                cornerRadiusDp = cornerRadiusDp,
                showKeyShadow = keyDesignMap.boolOr("showKeyShadow", true),
                customBackgroundPath = null,
                backgroundBlurRadius = keyDesignMap.floatOr("backgroundBlurRadius", 0f).coerceIn(0f, 25f),
                backgroundDimOpacity = keyDesignMap.floatOr("backgroundDimOpacity", 0.45f).coerceIn(0f, 0.9f)
            )
        )

        val skinTone = EmojiSkinTone.fromNameOrDefault(root["skinTone"] as? String)
        val recentEmojis = (root["recentEmojis"] as? List<*>)
            ?.mapNotNull { (it as? String)?.takeIf { s -> s.isNotEmpty() } }
            ?: emptyList()

        val customDict = LinkedHashMap<String, Int>()
        val dictMap = root["customDictionary"] as? Map<*, *>
        dictMap?.forEach { (k, v) ->
            val word = (k as? String)?.trim().orEmpty()
            val freq = (v as? Number)?.toInt()?.coerceAtLeast(1) ?: 1
            if (word.isNotEmpty()) {
                customDict[word] = freq
            }
        }

        val clips = (root["clipboardHistory"] as? List<*>)
            ?.mapNotNull { entry ->
                val map = entry as? Map<*, *> ?: return@mapNotNull null
                val text = (map["text"] as? String)?.trim().orEmpty()
                if (text.isEmpty()) return@mapNotNull null
                val id = (map["id"] as? String)?.takeIf { it.isNotBlank() } ?: "clip_${text.hashCode()}"
                val ts = (map["timestampMs"] as? Number)?.toLong() ?: 0L
                val pinned = map.boolOr("isPinned", false)
                ClipboardItem(id = id, text = text, timestampMs = ts, isPinned = pinned)
            }
            ?: emptyList()

        return BornoVoiceBackupPayload(
            version = version,
            exportedAtMs = exportedAtMs,
            settings = settings,
            customDictionary = customDict,
            clipboardHistory = clips,
            recentEmojis = recentEmojis,
            skinTone = skinTone
        )
    }

    private fun Map<*, *>.boolOr(key: String, default: Boolean): Boolean =
        (this[key] as? Boolean) ?: default

    private fun Map<*, *>.intOr(key: String, default: Int): Int =
        (this[key] as? Number)?.toInt() ?: default

    private fun Map<*, *>.floatOr(key: String, default: Float): Float =
        (this[key] as? Number)?.toFloat() ?: default

    private fun quote(value: String): String {
        val out = StringBuilder(value.length + 2)
        out.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        out.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        out.append(ch)
                    }
                }
            }
        }
        out.append('"')
        return out.toString()
    }

    /**
     * Minimal RFC-8259 compliant recursive-descent JSON parser (pure Kotlin).
     */
    private class MiniJsonParser(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at position $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at position $pos")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape at $pos")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Invalid unicode escape at $pos")
                                val hex = src.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string literal")
        }

        private fun parseBoolean(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4
                true
            } else if (src.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                throw IllegalArgumentException("Invalid boolean at $pos")
            }
        }

        private fun parseNull(): Any? {
            if (src.startsWith("null", pos)) {
                pos += 4
                return null
            }
            throw IllegalArgumentException("Invalid null at $pos")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek() == '-') pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            var isDecimal = false
            if (peek() == '.') {
                isDecimal = true
                pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (peek() == 'e' || peek() == 'E') {
                isDecimal = true
                pos++
                if (peek() == '+' || peek() == '-') pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            val token = src.substring(start, pos)
            return if (isDecimal) token.toDouble() else token.toLong()
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun peek(): Char? = if (pos < src.length) src[pos] else null

        private fun expect(expected: Char) {
            if (pos >= src.length || src[pos] != expected) {
                throw IllegalArgumentException("Expected '$expected' at position $pos")
            }
            pos++
        }
    }
}
