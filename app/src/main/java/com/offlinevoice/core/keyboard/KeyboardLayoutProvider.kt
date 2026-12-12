package com.offlinevoice.core.keyboard

/**
 * Pure-Kotlin multi-language keyboard layout provider supporting all 12 languages,
 * Shift layers (including Bangla Probhat/National conjuncts & vowels), Number rows,
 * Symbols layers, and long-press alternate characters.
 */
object KeyboardLayoutProvider {

    fun buildRows(
        language: KeyboardLanguageId,
        layer: KeyboardLayer,
        showNumberRow: Boolean
    ): List<List<KeySpec>> {
        val rows = mutableListOf<List<KeySpec>>()

        if (showNumberRow && layer != KeyboardLayer.SYMBOLS_1 && layer != KeyboardLayer.SYMBOLS_2) {
            rows.add(buildNumberRow(language))
        }

        val alphaRows = when (layer) {
            KeyboardLayer.SYMBOLS_1 -> buildSymbols1Rows(language)
            KeyboardLayer.SYMBOLS_2 -> buildSymbols2Rows()
            KeyboardLayer.NORMAL -> buildLanguageRows(language, shifted = false)
            KeyboardLayer.SHIFT, KeyboardLayer.CAPS_LOCK -> buildLanguageRows(language, shifted = true)
        }
        rows.addAll(alphaRows)
        rows.add(buildBottomRow(language, layer))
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
        return digits.mapIndexed { idx, d ->
            val alts = if (d != ascii[idx]) listOf(ascii[idx]) else emptyList()
            KeySpec(label = d, action = KeyAction.Text(d, alts), weight = 1f)
        }
    }

    private fun buildLanguageRows(
        language: KeyboardLanguageId,
        shifted: Boolean
    ): List<List<KeySpec>> {
        return when (language) {
            KeyboardLanguageId.EN_QWERTY,
            KeyboardLanguageId.BN_AVRO,
            KeyboardLanguageId.HI_PHONETIC,
            KeyboardLanguageId.JAPANESE -> buildLatinQwertyRows(shifted, extraAccents = false)

            KeyboardLanguageId.SPANISH -> buildSpanishRows(shifted)
            KeyboardLanguageId.FRENCH -> buildFrenchAzertyRows(shifted)
            KeyboardLanguageId.GERMAN -> buildGermanQwertzRows(shifted)
            KeyboardLanguageId.RUSSIAN -> buildRussianRows(shifted)
            KeyboardLanguageId.BN_PROBHAT -> buildBanglaProbhatRows(shifted)
            KeyboardLanguageId.HI_INSCRIPT -> buildHindiInscriptRows(shifted)
            KeyboardLanguageId.ARABIC -> buildArabicRows(shifted)
            KeyboardLanguageId.URDU -> buildUrduRows(shifted)
        }
    }

    private fun buildLatinQwertyRows(shifted: Boolean, extraAccents: Boolean): List<List<KeySpec>> {
        val r1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
        val r2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
        val r3 = listOf("z", "x", "c", "v", "b", "n", "m")
        return listOf(
            r1.map { charKey(it, shifted, latinAccents(it)) },
            r2.map { charKey(it, shifted, latinAccents(it)) },
            buildThirdRowWithShiftAndBackspace(r3.map { charKey(it, shifted, latinAccents(it)) }, shifted)
        )
    }

    private fun buildSpanishRows(shifted: Boolean): List<List<KeySpec>> {
        val r1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
        val r2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ñ")
        val r3 = listOf("z", "x", "c", "v", "b", "n", "m")
        return listOf(
            r1.map { charKey(it, shifted, latinAccents(it)) },
            r2.map { charKey(it, shifted, latinAccents(it)) },
            buildThirdRowWithShiftAndBackspace(r3.map { charKey(it, shifted, latinAccents(it)) }, shifted)
        )
    }

    private fun buildFrenchAzertyRows(shifted: Boolean): List<List<KeySpec>> {
        val r1 = listOf("a", "z", "e", "r", "t", "y", "u", "i", "o", "p")
        val r2 = listOf("q", "s", "d", "f", "g", "h", "j", "k", "l", "m")
        val r3 = listOf("w", "x", "c", "v", "b", "n", "'")
        return listOf(
            r1.map { charKey(it, shifted, latinAccents(it)) },
            r2.map { charKey(it, shifted, latinAccents(it)) },
            buildThirdRowWithShiftAndBackspace(r3.map { charKey(it, shifted, latinAccents(it)) }, shifted)
        )
    }

    private fun buildGermanQwertzRows(shifted: Boolean): List<List<KeySpec>> {
        val r1 = listOf("q", "w", "e", "r", "t", "z", "u", "i", "o", "p", "ü")
        val r2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ö", "ä")
        val r3 = listOf("y", "x", "c", "v", "b", "n", "m", "ß")
        return listOf(
            r1.map { charKey(it, shifted, latinAccents(it)) },
            r2.map { charKey(it, shifted, latinAccents(it)) },
            buildThirdRowWithShiftAndBackspace(r3.map { charKey(it, shifted, latinAccents(it)) }, shifted)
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
    private fun buildBanglaProbhatRows(shifted: Boolean): List<List<KeySpec>> {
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
                r1.map { directKey(it.first, it.second) },
                r2.map { directKey(it.first, it.second) },
                buildThirdRowWithShiftAndBackspace(r3.map { directKey(it.first, it.second) }, false)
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

    private fun buildSymbols1Rows(language: KeyboardLanguageId): List<List<KeySpec>> {
        val r1 = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        val r2 = listOf("@", "#", "৳", "₹", "$", "_", "&", "-", "+", "(")
        val r3 = listOf("*", "\"", "'", ":", ";", "!", "?", ")")
        val currencyAlts = listOf("৳", "₹", "$", "€", "£", "¥")
        return listOf(
            r1.map { directKey(it) },
            r2.map { directKey(it, if (it == "$") currencyAlts else emptyList()) },
            listOf(
                KeySpec(label = "=\\<", action = KeyAction.ToggleSymbolsAlt, weight = 1.45f, isFunctional = true)
            ) + r3.map { directKey(it) } + listOf(
                KeySpec(label = "⌫", action = KeyAction.Backspace, weight = 1.45f, isFunctional = true)
            )
        )
    }

    private fun buildSymbols2Rows(): List<List<KeySpec>> {
        val r1 = listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆")
        val r2 = listOf("£", "€", "¥", "¢", "^", "°", "=", "{", "}", "\\")
        val r3 = listOf("%", "©", "®", "™", "✓", "[", "]", "।")
        return listOf(
            r1.map { directKey(it) },
            r2.map { directKey(it) },
            listOf(
                KeySpec(label = "?123", action = KeyAction.ToggleSymbols, weight = 1.45f, isFunctional = true)
            ) + r3.map { directKey(it) } + listOf(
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

    private fun buildBottomRow(language: KeyboardLanguageId, layer: KeyboardLayer): List<KeySpec> {
        val symLabel = if (layer == KeyboardLayer.SYMBOLS_1 || layer == KeyboardLayer.SYMBOLS_2) {
            if (language == KeyboardLanguageId.BN_PROBHAT) "কখগ" else "ABC"
        } else {
            "?123"
        }
        val period = language.periodChar
        val comma = if (language == KeyboardLanguageId.ARABIC || language == KeyboardLanguageId.URDU) "،" else ","

        return listOf(
            KeySpec(label = symLabel, action = KeyAction.ToggleSymbols, weight = 1.4f, isFunctional = true),
            KeySpec(label = "😊", action = KeyAction.Emoji, weight = 1.0f, isFunctional = true),
            KeySpec(label = "🌐", action = KeyAction.Globe, weight = 1.0f, isFunctional = true),
            KeySpec(label = comma, action = KeyAction.Text(comma, listOf(";", ":", "!")), weight = 0.85f, isFunctional = true),
            KeySpec(label = language.nativeName, action = KeyAction.Space, weight = 3.55f),
            KeySpec(label = period, action = KeyAction.Text(period, listOf("?", "!", "…", "।", ".")), weight = 0.9f, isFunctional = true),
            KeySpec(label = "↵", action = KeyAction.Enter, weight = 1.5f, isFunctional = true, isPrimaryAction = true)
        )
    }

    private fun charKey(ch: String, shifted: Boolean, alts: List<String> = emptyList()): KeySpec {
        val text = if (shifted) ch.uppercase() else ch
        val mappedAlts = if (shifted) alts.map { it.uppercase() } else alts
        return KeySpec(
            label = text,
            subLabel = mappedAlts.firstOrNull(),
            action = KeyAction.Text(text, mappedAlts),
            weight = 1f
        )
    }

    private fun directKey(ch: String, alts: List<String> = emptyList()): KeySpec {
        return KeySpec(
            label = ch,
            subLabel = alts.firstOrNull(),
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
