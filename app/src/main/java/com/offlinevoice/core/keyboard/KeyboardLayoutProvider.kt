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

    /**
     * Exact consonants supporting the dynamic Gboard-style Bangla matra row
     * (Row 1 swaps from vowels to C+matra and Row 5 ঋ swaps to C+ৃ).
     */
    val banglaConsonantsSet: Set<String> = setOf(
        "ক", "খ", "গ", "ঘ", "ঙ",
        "চ", "ছ", "জ", "ঝ", "ঞ",
        "ট", "ঠ", "ড", "ঢ", "ণ",
        "ত", "থ", "দ", "ধ", "ন",
        "প", "ফ", "ব", "ভ", "ম",
        "য", "র", "ল", "শ", "ষ",
        "স", "হ", "ড়", "ঢ়", "য়",
        "ড়", "ঢ়", "য়"
    )

    private val banglaMatraRowSpecs: List<String> = listOf(
        "", "া", "ি", "ী", "ু", "ূ", "ে", "ৈ", "ো", "ৌ"
    )

    fun isBanglaConsonant(token: String): Boolean = token in banglaConsonantsSet

    fun buildRows(
        language: KeyboardLanguageId,
        layer: KeyboardLayer,
        showNumberRow: Boolean,
        showCommaKey: Boolean = true,
        showPeriodKey: Boolean = true,
        showSymbolHints: Boolean = true,
        activeBanglaConsonant: String? = null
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
            KeyboardLayer.NORMAL -> buildLanguageRows(
                language = language,
                shifted = false,
                showSymbolHints = showSymbolHints,
                activeBanglaConsonant = activeBanglaConsonant
            )
            KeyboardLayer.SHIFT, KeyboardLayer.CAPS_LOCK ->
                buildLanguageRows(
                    language = language,
                    shifted = true,
                    showSymbolHints = showSymbolHints,
                    activeBanglaConsonant = activeBanglaConsonant
                )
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
        showSymbolHints: Boolean,
        activeBanglaConsonant: String?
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
            KeyboardLanguageId.BN_PROBHAT -> buildBanglaGboardRows(activeBanglaConsonant)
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
     * Gboard-style structured alphabetical Bangla layout (5 main rows + bottom action row):
     * - Row 1 (Default): অ আ ই ঈ উ ঊ এ ঐ ও ঔ
     * - Row 1 (Dynamic when a consonant C is tapped): C Cা Cি Cী Cু Cূ Cে Cৈ Cো Cৌ
     * - Row 2: ক খ গ ঘ ঙ চ ছ জ ঝ ঞ
     * - Row 3: ট ঠ ড ঢ ণ ত থ দ ধ ন
     * - Row 4: প ফ ব ভ ম য র ল শ ষ
     * - Row 5: স হ ড় ঢ় য় ৎ ্য ঋ(or Cৃ) [Diacritic/Virama: ্ / ং / ঃ / ঁ / ্র / ্য] [Backspace]
     */
    private fun buildBanglaGboardRows(activeBanglaConsonant: String?): List<List<KeySpec>> {
        val activeCons = activeBanglaConsonant?.takeIf { isBanglaConsonant(it) }

        val row1: List<KeySpec> = if (activeCons != null) {
            banglaMatraRowSpecs.map { matra ->
                KeySpec(
                    label = "$activeCons$matra",
                    subLabel = null,
                    action = KeyAction.BanglaMatra(consonant = activeCons, matra = matra),
                    weight = 1f,
                    isPrimaryAction = false
                )
            }
        } else {
            listOf("অ", "আ", "ই", "ঈ", "উ", "ঊ", "এ", "ঐ", "ও", "ঔ").map { vowel ->
                KeySpec(label = vowel, action = KeyAction.Text(vowel), weight = 1f)
            }
        }

        val row2 = listOf("ক", "খ", "গ", "ঘ", "ঙ", "চ", "ছ", "জ", "ঝ", "ঞ").map { ch ->
            KeySpec(label = ch, action = KeyAction.Text(ch), weight = 1f)
        }

        val row3 = listOf("ট", "ঠ", "ড", "ঢ", "ণ", "ত", "থ", "দ", "ধ", "ন").map { ch ->
            KeySpec(label = ch, action = KeyAction.Text(ch), weight = 1f)
        }

        val row4 = listOf("প", "ফ", "ব", "ভ", "ম", "য", "র", "ল", "শ", "ষ").map { ch ->
            KeySpec(label = ch, action = KeyAction.Text(ch), weight = 1f)
        }

        val riKey: KeySpec = if (activeCons != null) {
            KeySpec(
                label = "${activeCons}ৃ",
                action = KeyAction.BanglaMatra(consonant = activeCons, matra = "ৃ"),
                weight = 1f
            )
        } else {
            KeySpec(label = "ঋ", action = KeyAction.Text("ঋ"), weight = 1f)
        }

        val diacriticKey = KeySpec(
            label = "্",
            subLabel = "ংঃ",
            action = KeyAction.Text(
                output = "্",
                longPressOptions = listOf("্", "ং", "ঃ", "ঁ", "্র", "্য")
            ),
            weight = 1f,
            isFunctional = true
        )

        val row5 = listOf(
            KeySpec(label = "স", action = KeyAction.Text("স"), weight = 1f),
            KeySpec(label = "হ", action = KeyAction.Text("হ"), weight = 1f),
            KeySpec(label = "ড়", action = KeyAction.Text("ড়", listOf("ড", "ঢ়")), weight = 1f),
            KeySpec(label = "ঢ়", action = KeyAction.Text("ঢ়", listOf("ঢ", "ড়")), weight = 1f),
            KeySpec(label = "য়", action = KeyAction.Text("য়", listOf("য", "্য")), weight = 1f),
            KeySpec(label = "ৎ", action = KeyAction.Text("ৎ", listOf("ত")), weight = 0.95f),
            KeySpec(label = "্য", action = KeyAction.Text("্য", listOf("্র", "্ল", "্ব")), weight = 0.95f),
            riKey,
            diacriticKey,
            KeySpec(label = "⌫", action = KeyAction.Backspace, weight = 1.15f, isFunctional = true)
        )

        return listOf(row1, row2, row3, row4, row5)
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
            val r1 = listOf("ض", "ص", "غ", "ڑ", "ٹ", "ث", "أ", "إ", "ھ", "آ")
            val r2 = listOf("ؤ", "ژ", "ڈ", "ذ", "ۂ", "خ", "ں", "ئ", "؟")
            val r3 = listOf("ظ", "ط", "ء", "ۃ", "ٰ", "ْ", "ّ")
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
        val isBanglaDirect = language == KeyboardLanguageId.BN_PROBHAT
        val symLabel = if (layer == KeyboardLayer.SYMBOLS_1 || layer == KeyboardLayer.SYMBOLS_2) {
            if (isBanglaDirect) "কখগ" else "ABC"
        } else {
            if (isBanglaDirect) "?১২৩" else "?123"
        }
        val period = language.periodChar
        val comma = if (language == KeyboardLanguageId.ARABIC || language == KeyboardLanguageId.URDU) "،" else ","
        val spaceLabel = when {
            isBanglaDirect -> "বাংলা"
            language == KeyboardLanguageId.BN_AVRO -> "বাংলা Avro"
            else -> language.nativeName
        }

        // Distribute freed Globe weight (1.0f) plus any hidden Comma/Period key weight cleanly to Spacebar
        var spaceWeight = 4.55f
        if (!showCommaKey) spaceWeight += 0.9f
        if (!showPeriodKey) spaceWeight += 0.95f

        return buildList {
            add(KeySpec(label = symLabel, action = KeyAction.ToggleSymbols, weight = 1.4f, isFunctional = true))
            if (isBanglaDirect && showCommaKey) {
                add(
                    KeySpec(
                        label = comma,
                        subLabel = "☺",
                        action = KeyAction.Text(comma, listOf(";", ":", "!", "?", "'", "\"")),
                        weight = 0.9f,
                        isFunctional = true
                    )
                )
            }
            if (!isBanglaDirect && showCommaKey) {
                add(
                    KeySpec(
                        label = comma,
                        action = KeyAction.Text(comma, listOf(";", ":", "!", "?", "'", "\"")),
                        weight = 0.9f,
                        isFunctional = true
                    )
                )
            }
            add(KeySpec(label = spaceLabel, action = KeyAction.Space, weight = spaceWeight))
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
