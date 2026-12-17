package com.offlinevoice.core.keyboard

/**
 * Pure-Kotlin multi-language keyboard layout provider supporting all 12 languages,
 * permanent top Number Row, QWERTY secondary symbol hints, calculator-style 3x3 numeric
 * & symbol pad (?123), full symbols sheet (!?#), Shift/Caps layers, and long-press alternates.
 */
object KeyboardLayoutProvider {

    /**
     * Standard QWERTY secondary symbol hint mapping displayed subtly in the top-right corner
     * of each letter key and surfaced first in its long-press popup.
     */
    private val qwertySymbolHints: Map<String, String> = mapOf(
        "q" to "%",
        "w" to "\\",
        "e" to "|",
        "r" to "=",
        "t" to "[",
        "y" to "]",
        "u" to "<",
        "i" to ">",
        "o" to "{",
        "p" to "}",
        "a" to "@",
        "s" to "#",
        "d" to "$",
        "f" to "_",
        "g" to "&",
        "h" to "-",
        "j" to "+",
        "k" to "(",
        "l" to ")",
        "z" to "*",
        "x" to "\"",
        "c" to "'",
        "v" to ":",
        "b" to ";",
        "n" to "!",
        "m" to "?"
    )

    fun buildRows(
        language: KeyboardLanguageId,
        layer: KeyboardLayer,
        showNumberRow: Boolean,
        showCommaKey: Boolean = true,
        showPeriodKey: Boolean = true,
        showSymbolHints: Boolean = true
    ): List<List<KeySpec>> {
        // Calculator-style 3x3 numeric & math symbol pad (?123) is a complete 4-row grid
        if (layer == KeyboardLayer.SYMBOLS_1) {
            return buildCalculatorNumericRows(language)
        }
        if (layer == KeyboardLayer.NUMBER_PAD) {
            return buildNumberPadRows(language)
        }

        val rows = mutableListOf<List<KeySpec>>()

        if (showNumberRow && layer != KeyboardLayer.SYMBOLS_2) {
            rows.add(buildNumberRow(language))
        }

        val bodyRows = when (layer) {
            KeyboardLayer.SYMBOLS_2 -> buildSymbols2Rows()
            KeyboardLayer.NORMAL -> buildLanguageRows(language, shifted = false, showSymbolHints = showSymbolHints)
            KeyboardLayer.SHIFT, KeyboardLayer.CAPS_LOCK ->
                buildLanguageRows(language, shifted = true, showSymbolHints = showSymbolHints)
            KeyboardLayer.NUMBER_PAD, KeyboardLayer.SYMBOLS_1 -> emptyList()
        }
        rows.addAll(bodyRows)
        rows.add(
            buildBottomRow(
                language = language,
                layer = layer,
                showCommaKey = showCommaKey,
                showPeriodKey = showPeriodKey
            )
        )
        return rows
    }

    private fun buildNumberRow(language: KeyboardLanguageId): List<KeySpec> {
        val digits = when (language) {
            KeyboardLanguageId.BN_PROBHAT -> listOf("১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯", "০")
            KeyboardLanguageId.HI_INSCRIPT -> listOf("१", "२", "३", "४", "५", "६", "७", "८", "९", "०")
            KeyboardLanguageId.ARABIC, KeyboardLanguageId.URDU ->
                listOf("١", "٢", "٣", "٤", "٥", "٦", "٧", "٨", "٩", "٠")
            else -> listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        }
        val ascii = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        val fractions = listOf(
            listOf("¹", "½", "⅓", "¼"),
            listOf("²", "⅔"),
            listOf("³", "¾"),
            listOf("⁴"),
            listOf("⁵"),
            listOf("⁶"),
            listOf("⁷"),
            listOf("⁸"),
            listOf("⁹"),
            listOf("⁰", "∅")
        )
        return digits.mapIndexed { idx, d ->
            val alts = buildList {
                if (d != ascii[idx]) add(ascii[idx])
                addAll(fractions[idx])
            }
            KeySpec(label = d, subLabel = null, action = KeyAction.Text(d, alts), weight = 1f)
        }
    }

    private fun buildLanguageRows(
        language: KeyboardLanguageId,
        shifted: Boolean,
        showSymbolHints: Boolean
    ): List<List<KeySpec>> {
        return when (language) {
            KeyboardLanguageId.EN_QWERTY,
            KeyboardLanguageId.BN_AVRO,
            KeyboardLanguageId.HI_PHONETIC,
            KeyboardLanguageId.JAPANESE -> buildLatinQwertyRows(shifted, showSymbolHints)

            KeyboardLanguageId.SPANISH -> buildSpanishRows(shifted, showSymbolHints)
            KeyboardLanguageId.FRENCH -> buildFrenchAzertyRows(shifted, showSymbolHints)
            KeyboardLanguageId.GERMAN -> buildGermanQwertzRows(shifted, showSymbolHints)
            KeyboardLanguageId.RUSSIAN -> buildRussianRows(shifted)
            KeyboardLanguageId.BN_PROBHAT -> buildBanglaProbhatRows(shifted, showSymbolHints)
            KeyboardLanguageId.HI_INSCRIPT -> buildHindiInscriptRows(shifted)
            KeyboardLanguageId.ARABIC -> buildArabicRows(shifted)
            KeyboardLanguageId.URDU -> buildUrduRows(shifted)
        }
    }

    private fun buildLatinQwertyRows(shifted: Boolean, showSymbolHints: Boolean): List<List<KeySpec>> {
        val r1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
        val r2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
        val r3 = listOf("z", "x", "c", "v", "b", "n", "m")
        return listOf(
            r1.map { qwertyLetterKey(it, shifted, showSymbolHints) },
            r2.map { qwertyLetterKey(it, shifted, showSymbolHints) },
            buildThirdRowWithShiftAndBackspace(
                r3.map { qwertyLetterKey(it, shifted, showSymbolHints) },
                shifted
            )
        )
    }

    private fun buildSpanishRows(shifted: Boolean, showSymbolHints: Boolean): List<List<KeySpec>> {
        val r1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
        val r2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ñ")
        val r3 = listOf("z", "x", "c", "v", "b", "n", "m")
        return listOf(
            r1.map { qwertyLetterKey(it, shifted, showSymbolHints) },
            r2.map { qwertyLetterKey(it, shifted, showSymbolHints) },
            buildThirdRowWithShiftAndBackspace(
                r3.map { qwertyLetterKey(it, shifted, showSymbolHints) },
                shifted
            )
        )
    }

    private fun buildFrenchAzertyRows(shifted: Boolean, showSymbolHints: Boolean): List<List<KeySpec>> {
        val r1 = listOf("a", "z", "e", "r", "t", "y", "u", "i", "o", "p")
        val r2 = listOf("q", "s", "d", "f", "g", "h", "j", "k", "l", "m")
        val r3 = listOf("w", "x", "c", "v", "b", "n", "'")
        return listOf(
            r1.map { qwertyLetterKey(it, shifted, showSymbolHints) },
            r2.map { qwertyLetterKey(it, shifted, showSymbolHints) },
            buildThirdRowWithShiftAndBackspace(
                r3.map { qwertyLetterKey(it, shifted, showSymbolHints) },
                shifted
            )
        )
    }

    private fun buildGermanQwertzRows(shifted: Boolean, showSymbolHints: Boolean): List<List<KeySpec>> {
        val r1 = listOf("q", "w", "e", "r", "t", "z", "u", "i", "o", "p", "ü")
        val r2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ö", "ä")
        val r3 = listOf("y", "x", "c", "v", "b", "n", "m", "ß")
        return listOf(
            r1.map { qwertyLetterKey(it, shifted, showSymbolHints) },
            r2.map { qwertyLetterKey(it, shifted, showSymbolHints) },
            buildThirdRowWithShiftAndBackspace(
                r3.map { qwertyLetterKey(it, shifted, showSymbolHints) },
                shifted
            )
        )
    }

    private fun buildRussianRows(shifted: Boolean): List<List<KeySpec>> {
        val r1 = listOf("й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х")
        val r2 = listOf("ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж", "э")
        val r3 = listOf("я", "ч", "с", "м", "и", "т", "ь", "б", "ю")
        return listOf(
            r1.map { charKey(it, shifted) },
            r2.map { charKey(it, shifted) },
            buildThirdRowWithShiftAndBackspace(r3.map { charKey(it, shifted) }, shifted)
        )
    }

    /**
     * Bangla Probhat / National Layout:
     * - Normal layer: everyday Bengali consonants, vowel signs (কার), and hasanta (্) for conjuncts.
     * - Shift layer: independent vowels (স্বরবর্ণ), aspirated consonants, and common যুক্তাক্ষর (ক্ষ, জ্ঞ, ঞ্চ, ন্ত, স্ত).
     */
    private fun buildBanglaProbhatRows(shifted: Boolean, showSymbolHints: Boolean): List<List<KeySpec>> {
        return if (!shifted) {
            val r1 = listOf(
                Pair("দ", listOf("ধ", "দ্ব")),
                Pair("ূ", listOf("ঊ")),
                Pair("ী", listOf("ঈ")),
                Pair("র", listOf("ড়", "ঢ়", "্র")),
                Pair("ট", listOf("ঠ")),
                Pair("এ", listOf("ঐ", "ৈ")),
                Pair("ু", listOf("উ")),
                Pair("ি", listOf("ই")),
                Pair("ও", listOf("ঔ", "ৌ")),
                Pair("প", listOf("ফ"))
            )
            val r2 = listOf(
                Pair("া", listOf("আ")),
                Pair("স", listOf("শ", "ষ")),
                Pair("ড", listOf("ঢ")),
                Pair("ত", listOf("থ", "ৎ")),
                Pair("গ", listOf("ঘ")),
                Pair("হ", listOf("ঃ")),
                Pair("জ", listOf("ঝ", "জ্ঞ")),
                Pair("ক", listOf("খ", "ক্ষ")),
                Pair("ল", listOf("্ল")),
                Pair("ে", listOf("ৈ"))
            )
            val r3 = listOf(
                Pair("য়", listOf("য", "্য")),
                Pair("শ", listOf("ষ")),
                Pair("চ", listOf("ছ")),
                Pair("আ", listOf("অ")),
                Pair("ব", listOf("ভ")),
                Pair("ন", listOf("ণ", "ঞ")),
                Pair("ম", listOf("ং")),
                Pair("্", listOf("ঁ", "ঃ"))
            )
            listOf(
                r1.map { directKey(it.first, it.second, showHint = showSymbolHints) },
                r2.map { directKey(it.first, it.second, showHint = showSymbolHints) },
                buildThirdRowWithShiftAndBackspace(
                    r3.map { directKey(it.first, it.second, showHint = showSymbolHints) },
                    false
                )
            )
        } else {
            // Shift layer: স্বরবর্ণ, aspirated consonants, and যুক্তাক্ষর (conjuncts)
            val r1 = listOf("ধ", "ঊ", "ঈ", "ড়", "ঠ", "ঐ", "উ", "ই", "ঔ", "ফ")
            val r2 = listOf("অ", "ষ", "ঢ", "থ", "ঘ", "ঃ", "ঝ", "খ", "ং", "ৈ")
            val r3 = listOf("য", "ক্ষ", "ছ", "জ্ঞ", "ভ", "ণ", "ঙ", "ঁ")
            listOf(
                r1.map { directKey(it) },
                r2.map { directKey(it) },
                buildThirdRowWithShiftAndBackspace(r3.map { directKey(it) }, true)
            )
        }
    }

    private fun buildHindiInscriptRows(shifted: Boolean): List<List<KeySpec>> {
        return if (!shifted) {
            val r1 = listOf("ौ", "ै", "ा", "ी", "ू", "ब", "ह", "ग", "द", "ज", "ड")
            val r2 = listOf("ो", "े", "्", "ि", "ु", "प", "र", "क", "त", "च", "ट")
            val r3 = listOf("ं", "म", "न", "व", "ल", "स", "य", "श")
            listOf(
                r1.map { directKey(it) },
                r2.map { directKey(it) },
                buildThirdRowWithShiftAndBackspace(r3.map { directKey(it) }, false)
            )
        } else {
            val r1 = listOf("औ", "ऐ", "आ", "ई", "ऊ", "भ", "ङ", "घ", "ध", "झ", "ढ")
            val r2 = listOf("ओ", "ए", "अ", "इ", "उ", "फ", "ऱ", "ख", "थ", "छ", "ठ")
            val r3 = listOf("ँ", "ण", "ञ", "क्ष", "त्र", "ज्ञ", "श्र", "ष")
            listOf(
                r1.map { directKey(it) },
                r2.map { directKey(it) },
                buildThirdRowWithShiftAndBackspace(r3.map { directKey(it) }, true)
            )
        }
    }

    private fun buildArabicRows(shifted: Boolean): List<List<KeySpec>> {
        return if (!shifted) {
            val r1 = listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج")
            val r2 = listOf("ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط")
            val r3 = listOf("ئ", "ء", "ؤ", "ر", "لا", "ى", "ة", "و", "ز")
            listOf(
                r1.map { directKey(it) },
                r2.map { directKey(it) },
                buildThirdRowWithShiftAndBackspace(r3.map { directKey(it) }, false)
            )
        } else {
            val r1 = listOf("َ", "ً", "ُ", "ٌ", "لإ", "إ", "‘", "÷", "×", "؛", "د")
            val r2 = listOf("ِ", "ٍ", "]", "[", "لأ", "أ", "ـ", "،", "/", ":", "ظ")
            val r3 = listOf("~", "ْ", "}", "{", "لآ", "آ", "’", ",", "ذ")
            listOf(
                r1.map { directKey(it) },
                r2.map { directKey(it) },
                buildThirdRowWithShiftAndBackspace(r3.map { directKey(it) }, true)
            )
        }
    }

    private fun buildUrduRows(shifted: Boolean): List<List<KeySpec>> {
        return if (!shifted) {
            val r1 = listOf("ق", "و", "ع", "ر", "ت", "ے", "ء", "ی", "ہ", "پ")
            val r2 = listOf("ا", "س", "د", "ف", "گ", "ح", "ج", "ک", "ل")
            val r3 = listOf("ز", "ش", "چ", "ط", "ب", "ن", "م")
            listOf(
                r1.map { directKey(it) },
                r2.map { directKey(it) },
                buildThirdRowWithShiftAndBackspace(r3.map { directKey(it) }, false)
            )
        } else {
            val r1 = listOf("ض", "ص", "غ", "ڑ", "ٹ", "ث", "ئ", "ئ", "ھ", "ژ")
            val r2 = listOf("آ", "ش", "ڈ", "ذ", "غ", "خ", "ض", "خ", "ں")
            val r3 = listOf("ذ", "ژ", "ث", "ظ", "ب", "ں", "؟")
            listOf(
                r1.map { directKey(it) },
                r2.map { directKey(it) },
                buildThirdRowWithShiftAndBackspace(r3.map { directKey(it) }, true)
            )
        }
    }

    /**
     * Calculator-style 3x3 numeric pad (1–9 and 0 at the bottom) with math/common symbols
     * (+, -, *, /, %, =, !?#, Backspace, Enter) and ABC toggle to return to letters.
     */
    private fun buildCalculatorNumericRows(language: KeyboardLanguageId): List<List<KeySpec>> {
        val abcLabel = if (language == KeyboardLanguageId.BN_PROBHAT) "কখগ" else "ABC"
        val period = language.periodChar
        return listOf(
            // Row 1: + | 1 | 2 | 3 | %
            listOf(
                KeySpec(label = "+", action = KeyAction.Text("+", listOf("±", "∞")), weight = 1.0f, isFunctional = true),
                KeySpec(label = "1", action = KeyAction.Text("1", listOf("¹", "½", "⅓", "¼")), weight = 1.25f),
                KeySpec(label = "2", action = KeyAction.Text("2", listOf("²", "⅔")), weight = 1.25f),
                KeySpec(label = "3", action = KeyAction.Text("3", listOf("³", "¾")), weight = 1.25f),
                KeySpec(label = "%", action = KeyAction.Text("%", listOf("‰", "°")), weight = 1.1f, isFunctional = true)
            ),
            // Row 2: - | 4 | 5 | 6 | /
            listOf(
                KeySpec(label = "-", action = KeyAction.Text("-", listOf("–", "—", "_")), weight = 1.0f, isFunctional = true),
                KeySpec(label = "4", action = KeyAction.Text("4", listOf("⁴")), weight = 1.25f),
                KeySpec(label = "5", action = KeyAction.Text("5", listOf("⁵")), weight = 1.25f),
                KeySpec(label = "6", action = KeyAction.Text("6", listOf("⁶")), weight = 1.25f),
                KeySpec(label = "/", action = KeyAction.Text("/", listOf("÷", "\\")), weight = 1.1f, isFunctional = true)
            ),
            // Row 3: * | 7 | 8 | 9 | Backspace
            listOf(
                KeySpec(label = "*", action = KeyAction.Text("*", listOf("×", "•", "★")), weight = 1.0f, isFunctional = true),
                KeySpec(label = "7", action = KeyAction.Text("7", listOf("⁷")), weight = 1.25f),
                KeySpec(label = "8", action = KeyAction.Text("8", listOf("⁸")), weight = 1.25f),
                KeySpec(label = "9", action = KeyAction.Text("9", listOf("⁹")), weight = 1.25f),
                KeySpec(label = "⌫", action = KeyAction.Backspace, weight = 1.1f, isFunctional = true)
            ),
            // Row 4: ABC | !?# | 0 | = | Enter
            listOf(
                KeySpec(label = abcLabel, action = KeyAction.ToggleSymbols, weight = 1.0f, isFunctional = true),
                KeySpec(label = "!?#", action = KeyAction.ToggleSymbolsAlt, weight = 1.25f, isFunctional = true),
                KeySpec(label = "0", action = KeyAction.Text("0", listOf("+", "⁰", period, ",")), weight = 1.25f),
                KeySpec(label = "=", action = KeyAction.Text("=", listOf("≠", "≈", "≤", "≥", period, ",")), weight = 1.25f, isFunctional = true),
                KeySpec(label = "↵", action = KeyAction.Enter, weight = 1.1f, isFunctional = true, isPrimaryAction = true)
            )
        )
    }

    /**
     * Dedicated 0-9 Number Pad layout automatically activated for numeric, phone, PIN, and OTP inputs.
     * Aligns 1-9 and 0 vertically with quick punctuation/phone symbols, ABC toggle, Backspace, and Smart Enter.
     */
    private fun buildNumberPadRows(language: KeyboardLanguageId): List<List<KeySpec>> {
        val abcLabel = if (language == KeyboardLanguageId.BN_PROBHAT) "কখগ" else "ABC"
        return listOf(
            // Row 1: 1 | 2 | 3 | -
            listOf(
                KeySpec(label = "1", action = KeyAction.Text("1", listOf("¹", "½", "⅓", "¼")), weight = 1.25f),
                KeySpec(label = "2", action = KeyAction.Text("2", listOf("²", "⅔")), weight = 1.25f),
                KeySpec(label = "3", action = KeyAction.Text("3", listOf("³", "¾")), weight = 1.25f),
                KeySpec(label = "-", subLabel = "+", action = KeyAction.Text("-", listOf("+", "_", "/", "–")), weight = 1.05f, isFunctional = true)
            ),
            // Row 2: 4 | 5 | 6 | Space
            listOf(
                KeySpec(label = "4", action = KeyAction.Text("4", listOf("⁴")), weight = 1.25f),
                KeySpec(label = "5", action = KeyAction.Text("5", listOf("⁵")), weight = 1.25f),
                KeySpec(label = "6", action = KeyAction.Text("6", listOf("⁶")), weight = 1.25f),
                KeySpec(label = "␣", action = KeyAction.Space, weight = 1.05f, isFunctional = true)
            ),
            // Row 3: 7 | 8 | 9 | Backspace
            listOf(
                KeySpec(label = "7", action = KeyAction.Text("7", listOf("⁷")), weight = 1.25f),
                KeySpec(label = "8", action = KeyAction.Text("8", listOf("⁸")), weight = 1.25f),
                KeySpec(label = "9", action = KeyAction.Text("9", listOf("⁹")), weight = 1.25f),
                KeySpec(label = "⌫", action = KeyAction.Backspace, weight = 1.05f, isFunctional = true)
            ),
            // Row 4: ABC | *# | 0 | . | Enter
            listOf(
                KeySpec(label = abcLabel, action = KeyAction.ToggleSymbols, weight = 0.68f, isFunctional = true),
                KeySpec(label = "*#", action = KeyAction.ToggleSymbolsAlt, weight = 0.57f, isFunctional = true),
                KeySpec(label = "0", subLabel = "+", action = KeyAction.Text("0", listOf("+", "*", "#", "⁰")), weight = 1.25f),
                KeySpec(label = ".", subLabel = ",", action = KeyAction.Text(".", listOf(",", "*", "#", "(", ")", "/")), weight = 1.25f, isFunctional = true),
                KeySpec(label = "↵", action = KeyAction.Enter, weight = 1.05f, isFunctional = true, isPrimaryAction = true)
            )
        )
    }

    /**
     * Extended symbols sheet (!?#) with punctuation, currencies, brackets, and math glyphs.
     */
    private fun buildSymbols2Rows(): List<List<KeySpec>> {
        val r1 = listOf("@", "#", "৳", "₹", "$", "_", "&", "-", "+", "(")
        val r2 = listOf("*", "\"", "'", ":", ";", "!", "?", ")", "/", "\\")
        val r3 = listOf("~", "`", "|", "•", "√", "π", "÷", "×")
        val currencyAlts = listOf("৳", "₹", "$", "€", "£", "¥")
        return listOf(
            r1.map { directKey(it, if (it == "$") currencyAlts else emptyList(), showHint = false) },
            r2.map { directKey(it, emptyList(), showHint = false) },
            listOf(
                KeySpec(label = "123", action = KeyAction.ToggleSymbolsAlt, weight = 1.45f, isFunctional = true)
            ) + r3.map { directKey(it, emptyList(), showHint = false) } + listOf(
                KeySpec(label = "⌫", action = KeyAction.Backspace, weight = 1.45f, isFunctional = true)
            )
        )
    }

    private fun buildThirdRowWithShiftAndBackspace(
        keys: List<KeySpec>,
        shifted: Boolean
    ): List<KeySpec> {
        return buildList {
            add(
                KeySpec(
                    label = if (shifted) "⬆" else "⇧",
                    action = KeyAction.Shift,
                    weight = 1.45f,
                    isFunctional = true
                )
            )
            addAll(keys)
            add(
                KeySpec(
                    label = "⌫",
                    action = KeyAction.Backspace,
                    weight = 1.45f,
                    isFunctional = true
                )
            )
        }
    }

    private fun buildBottomRow(
        language: KeyboardLanguageId,
        layer: KeyboardLayer,
        showCommaKey: Boolean,
        showPeriodKey: Boolean
    ): List<KeySpec> {
        val symLabel = if (layer == KeyboardLayer.SYMBOLS_1 || layer == KeyboardLayer.SYMBOLS_2) {
            if (language == KeyboardLanguageId.BN_PROBHAT) "কখগ" else "ABC"
        } else {
            "?123"
        }
        val period = language.periodChar
        val comma = if (language == KeyboardLanguageId.ARABIC || language == KeyboardLanguageId.URDU) "،" else ","

        // Distribute freed weight cleanly to Spacebar if Comma or Period key is hidden in Preferences
        var spaceWeight = 3.55f
        if (!showCommaKey) spaceWeight += 0.9f
        if (!showPeriodKey) spaceWeight += 0.95f

        return buildList {
            add(KeySpec(label = symLabel, action = KeyAction.ToggleSymbols, weight = 1.4f, isFunctional = true))
            add(KeySpec(label = "🌐", action = KeyAction.Globe, weight = 1.0f, isFunctional = true))
            if (showCommaKey) {
                add(
                    KeySpec(
                        label = comma,
                        action = KeyAction.Text(comma, listOf(";", ":", "!", "?", "'", "\"")),
                        weight = 0.9f,
                        isFunctional = true
                    )
                )
            }
            add(KeySpec(label = language.nativeName, action = KeyAction.Space, weight = spaceWeight))
            if (showPeriodKey) {
                add(
                    KeySpec(
                        label = period,
                        action = KeyAction.Text(period, listOf("?", "!", "…", "।", ",", "@", "#")),
                        weight = 0.95f,
                        isFunctional = true
                    )
                )
            }
            add(
                KeySpec(
                    label = "↵",
                    action = KeyAction.Enter,
                    weight = 1.5f,
                    isFunctional = true,
                    isPrimaryAction = true
                )
            )
        }
    }

    /**
     * Builds a QWERTY letter key with its subtle top-right symbol hint (e.g., q%, w\, e|, ..., m?)
     * and smooth long-press popup options combining the hinted symbol first + accents/alternates.
     */
    private fun qwertyLetterKey(
        ch: String,
        shifted: Boolean,
        showSymbolHints: Boolean
    ): KeySpec {
        val lower = ch.lowercase()
        val text = if (shifted) ch.uppercase() else ch
        val symbolHint = qwertySymbolHints[lower]
        val accents = latinAccents(lower).let { list ->
            if (shifted) list.map { it.uppercase() } else list
        }
        val currencyAlts = if (lower == "d") listOf("৳", "₹", "€", "£") else emptyList()
        val longPressOptions = buildList {
            if (symbolHint != null) add(symbolHint)
            addAll(currencyAlts)
            addAll(accents)
        }.distinct()

        return KeySpec(
            label = text,
            subLabel = if (showSymbolHints) symbolHint else null,
            action = KeyAction.Text(text, longPressOptions),
            weight = 1f
        )
    }

    private fun charKey(ch: String, shifted: Boolean, alts: List<String> = emptyList()): KeySpec {
        val text = if (shifted) ch.uppercase() else ch
        val mappedAlts = if (shifted) alts.map { it.uppercase() } else alts
        return KeySpec(
            label = text,
            subLabel = null,
            action = KeyAction.Text(text, mappedAlts),
            weight = 1f
        )
    }

    private fun directKey(
        ch: String,
        alts: List<String> = emptyList(),
        showHint: Boolean = true
    ): KeySpec {
        return KeySpec(
            label = ch,
            subLabel = if (showHint) alts.firstOrNull() else null,
            action = KeyAction.Text(ch, alts),
            weight = 1f
        )
    }

    private fun latinAccents(letter: String): List<String> = when (letter.lowercase()) {
        "a" -> listOf("á", "à", "â", "ä", "ã", "å")
        "e" -> listOf("é", "è", "ê", "ë")
        "i" -> listOf("í", "ì", "î", "ï")
        "o" -> listOf("ó", "ò", "ô", "ö", "õ")
        "u" -> listOf("ú", "ù", "û", "ü")
        "n" -> listOf("ñ", "ń")
        "c" -> listOf("ç", "ć")
        "s" -> listOf("ß", "ś", "š")
        else -> emptyList()
    }
}
