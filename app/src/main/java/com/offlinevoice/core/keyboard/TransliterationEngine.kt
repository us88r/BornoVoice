package com.offlinevoice.core.keyboard

import java.text.Normalizer

/**
 * Pure-Kotlin offline transliteration engine supporting Native Script -> Phonetic/Romanized Latin
 * conversion (e.g., Bengali -> Banglish, Hindi -> Hinglish, Arabic/Urdu -> Romanized,
 * Japanese -> Romaji, Korean -> Revised Romanization, Russian -> Translit, Tamil/Telugu/Gujarati -> Latin)
 * plus fast Unicode script-based language detection.
 */
object TransliterationEngine {

    fun formatOutputForScript(
        text: String,
        languageCode: String,
        style: OutputScriptStyle,
    ): String {
        if (text.isBlank() || style == OutputScriptStyle.NATIVE) return text
        return toPhoneticRomanized(text, languageCode)
    }

    fun detectScriptLanguageHint(text: String): String? {
        var bn = 0
        var hi = 0
        var ar = 0
        var ru = 0
        var ja = 0
        var ko = 0
        var ta = 0
        var te = 0
        var gu = 0
        var zh = 0

        for (ch in text) {
            val code = ch.code
            when (code) {
                in 0x0980..0x09FF -> bn++
                in 0x0900..0x097F -> hi++
                in 0x0600..0x06FF, in 0x0750..0x077F -> ar++
                in 0x0400..0x04FF -> ru++
                in 0x3040..0x30FF -> ja++
                in 0xAC00..0xD7AF, in 0x1100..0x11FF -> ko++
                in 0x0B80..0x0BFF -> ta++
                in 0x0C00..0x0C7F -> te++
                in 0x0A80..0x0AFF -> gu++
                in 0x4E00..0x9FFF -> zh++
            }
        }
        val counts = listOf(
            "bn" to bn,
            "hi" to hi,
            "ar" to ar,
            "ru" to ru,
            "ja" to ja,
            "ko" to ko,
            "ta" to ta,
            "te" to te,
            "gu" to gu,
            "zh" to zh,
        )
        val best = counts.maxByOrNull { it.second } ?: return null
        return if (best.second > 0) best.first else null
    }

    fun toPhoneticRomanized(text: String, languageCode: String = "auto"): String {
        if (text.isBlank()) return text
        val effectiveCode = when (val norm = TranslationLanguageCatalog.normalizeCode(languageCode)) {
            TranslationLanguageCatalog.AUTO_CODE -> detectScriptLanguageHint(text) ?: "en"
            else -> norm
        }

        // Convert any script present in the string even if mixed with English/numbers
        val scriptDetected = detectScriptLanguageHint(text)
        val target = when {
            scriptDetected == "bn" || effectiveCode == "bn" -> convertIndic(text, BENGALI_TABLE)
            scriptDetected == "hi" || effectiveCode == "hi" || effectiveCode == "mr" -> convertDevanagariNaturalHinglish(text)
            scriptDetected == "gu" || effectiveCode == "gu" -> convertIndic(text, GUJARATI_TABLE)
            scriptDetected == "ta" || effectiveCode == "ta" -> convertIndic(text, TAMIL_TABLE)
            scriptDetected == "te" || effectiveCode == "te" -> convertIndic(text, TELUGU_TABLE)
            scriptDetected == "ar" || effectiveCode == "ar" || effectiveCode == "ur" -> convertArabicUrdu(text)
            scriptDetected == "ru" || effectiveCode == "ru" -> convertCyrillic(text)
            scriptDetected == "ja" || effectiveCode == "ja" -> convertJapaneseKana(text)
            scriptDetected == "ko" || effectiveCode == "ko" -> convertKoreanHangul(text)
            else -> simplifyLatinDiacritics(text)
        }
        return target.replace(Regex(" {2,}"), " ").trim()
    }

    private fun simplifyLatinDiacritics(text: String): String {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
        val sb = StringBuilder(normalized.length)
        for (ch in normalized) {
            when (ch) {
                '¿', '¡' -> Unit
                'đ' -> sb.append('d')
                'Đ' -> sb.append('D')
                'ı' -> sb.append('i')
                'ß' -> sb.append("ss")
                else -> if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    private data class IndicTable(
        val consonants: Map<Char, String>,
        val independentVowels: Map<Char, String>,
        val matras: Map<Char, String>,
        val virama: Char,
        val inherentVowel: String,
        val extras: Map<Char, String>,
    )

    private fun convertDevanagariNaturalHinglish(rawText: String): String {
        val sb = StringBuilder(rawText.length * 2)
        var i = 0
        while (i < rawText.length) {
            if (rawText[i].isWhitespace()) {
                sb.append(rawText[i])
                i++
                continue
            }
            var end = i
            while (end < rawText.length && !rawText[end].isWhitespace()) end++
            val token = rawText.substring(i, end)
            val core = token.trim(',', '.', '!', '?', ';', ':', '।', '॥', '"', '\'', '(', ')')
            if (core.isEmpty()) {
                sb.append(token)
            } else {
                val startIdx = token.indexOf(core)
                val prefix = token.substring(0, startIdx)
                val suffix = token.substring(startIdx + core.length)
                val override = HINGLISH_WORD_OVERRIDES[core]
                val mapped = override ?: convertIndic(core, DEVANAGARI_TABLE)
                val cleanSuffix = suffix.replace('।', '.').replace('॥', '.')
                sb.append(prefix).append(mapped).append(cleanSuffix)
            }
            i = end
        }
        return sb.toString()
    }

    private fun convertIndic(rawText: String, table: IndicTable): String {
        val text = rawText
            // Bengali decomposed nukta characters -> precomposed equivalents
            .replace("ড\u09BC", "ড়")
            .replace("ঢ\u09BC", "ঢ়")
            .replace("য\u09BC", "য়")
            // Devanagari decomposed nukta characters -> precomposed equivalents
            .replace("क\u093C", "\u0958")
            .replace("ख\u093C", "\u0959")
            .replace("ग\u093C", "\u095A")
            .replace("ज\u093C", "\u095B")
            .replace("ड\u093C", "\u095C")
            .replace("ढ\u093C", "\u095D")
            .replace("फ\u093C", "\u095E")
        val sb = StringBuilder(text.length * 2)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            val consonant = table.consonants[ch]
            if (consonant != null) {
                val next = text.getOrNull(i + 1)
                when {
                    next == table.virama -> {
                        sb.append(consonant)
                        i += 2
                    }
                    next != null && table.matras.containsKey(next) -> {
                        sb.append(consonant)
                        sb.append(table.matras[next])
                        i += 2
                    }
                    else -> {
                        // Drop schwa at word-final position when preceded by another letter in the same word
                        val nextIsWordChar = next != null && (
                            table.consonants.containsKey(next) ||
                                table.independentVowels.containsKey(next) ||
                                table.extras.containsKey(next)
                            )
                        val prev = text.getOrNull(i - 1)
                        val prevIsIndic = prev != null && (
                            table.consonants.containsKey(prev) ||
                                table.independentVowels.containsKey(prev) ||
                                table.matras.containsKey(prev) ||
                                prev == table.virama
                            )
                        sb.append(consonant)
                        if (nextIsWordChar || !prevIsIndic) {
                            sb.append(table.inherentVowel)
                        }
                        i++
                    }
                }
            } else if (table.independentVowels.containsKey(ch)) {
                sb.append(table.independentVowels[ch])
                i++
            } else if (table.matras.containsKey(ch)) {
                sb.append(table.matras[ch])
                i++
            } else if (table.extras.containsKey(ch)) {
                sb.append(table.extras[ch])
                i++
            } else if (ch == table.virama) {
                i++
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    private fun convertArabicUrdu(text: String): String {
        val normalized = text
            .replace("الله", "Allah")
            .replace("ال", "al-")
        val sb = StringBuilder(normalized.length * 2)
        for (ch in normalized) {
            val mapped = ARABIC_URDU_MAP[ch]
            if (mapped != null) {
                sb.append(mapped)
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun convertCyrillic(text: String): String {
        val sb = StringBuilder(text.length * 2)
        for (ch in text) {
            val lower = ch.lowercaseChar()
            val mapped = CYRILLIC_MAP[lower]
            if (mapped != null) {
                if (ch.isUpperCase() && mapped.isNotEmpty()) {
                    sb.append(mapped.replaceFirstChar { it.uppercaseChar() })
                } else {
                    sb.append(mapped)
                }
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun convertJapaneseKana(text: String): String {
        // Normalize Katakana to Hiragana first so one Romaji table handles both cleanly
        val hira = buildString(text.length) {
            for (ch in text) {
                if (ch.code in 0x30A1..0x30F6) {
                    append((ch.code - 0x60).toChar())
                } else {
                    append(ch)
                }
            }
        }
        val sb = StringBuilder(hira.length * 2)
        var i = 0
        while (i < hira.length) {
            val ch = hira[i]
            if (ch == 'っ') {
                val nextStr = hira.substring(i + 1, minOf(i + 3, hira.length))
                val nextRomaji = KANA_DIGRAPHS[nextStr] ?: KANA_SINGLE[hira.getOrNull(i + 1)]
                if (!nextRomaji.isNullOrEmpty()) {
                    sb.append(nextRomaji.first())
                }
                i++
                continue
            }
            if (ch == 'ー') {
                if (sb.isNotEmpty()) {
                    val last = sb.last()
                    if (last in "aeiou") sb.append(last)
                }
                i++
                continue
            }
            if (i + 1 < hira.length) {
                val pair = hira.substring(i, i + 2)
                val digraph = KANA_DIGRAPHS[pair]
                if (digraph != null) {
                    sb.append(digraph)
                    i += 2
                    continue
                }
            }
            val single = KANA_SINGLE[ch]
            if (single != null) {
                sb.append(single)
            } else {
                sb.append(ch)
            }
            i++
        }
        return sb.toString()
    }

    private fun convertKoreanHangul(text: String): String {
        val sb = StringBuilder(text.length * 3)
        for (ch in text) {
            val code = ch.code
            if (code in 0xAC00..0xD7A3) {
                val syllable = code - 0xAC00
                val initial = syllable / (21 * 28)
                val medial = (syllable % (21 * 28)) / 28
                val finalJamo = syllable % 28
                sb.append(HANGUL_INITIALS[initial])
                sb.append(HANGUL_MEDIALS[medial])
                sb.append(HANGUL_FINALS[finalJamo])
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private val BENGALI_TABLE = IndicTable(
        consonants = mapOf(
            'ক' to "k", 'খ' to "kh", 'গ' to "g", 'ঘ' to "gh", 'ঙ' to "ng",
            'চ' to "ch", 'ছ' to "chh", 'জ' to "j", 'ঝ' to "jh", 'ঞ' to "n",
            'ট' to "t", 'ঠ' to "th", 'ড' to "d", 'ঢ' to "dh", 'ণ' to "n",
            'ত' to "t", 'থ' to "th", 'দ' to "d", 'ধ' to "dh", 'ন' to "n",
            'প' to "p", 'ফ' to "f", 'ব' to "b", 'ভ' to "bh", 'ম' to "m",
            'য' to "j", 'র' to "r", 'ল' to "l", 'শ' to "sh", 'ষ' to "sh",
            'স' to "s", 'হ' to "h", 'ড়' to "r", 'ঢ়' to "rh", 'য়' to "y",
            'ৎ' to "t",
        ),
        independentVowels = mapOf(
            'অ' to "o", 'আ' to "a", 'ই' to "i", 'ঈ' to "ee",
            'উ' to "u", 'ঊ' to "oo", 'ঋ' to "ri",
            'এ' to "e", 'ঐ' to "oi", 'ও' to "o", 'ঔ' to "ou",
        ),
        matras = mapOf(
            'া' to "a", 'ি' to "i", 'ী' to "ee", 'ু' to "u", 'ূ' to "oo",
            'ৃ' to "ri", 'ে' to "e", 'ৈ' to "oi", 'ো' to "o", 'ৌ' to "ou",
        ),
        virama = '্',
        inherentVowel = "o",
        extras = mapOf(
            'ং' to "ng", 'ঃ' to "h", 'ঁ' to "n", '়' to "",
            '।'.toChar() to ".", '৳' to "Tk",
            '০' to "0", '১' to "1", '২' to "2", '৩' to "3", '৪' to "4",
            '৫' to "5", '৬' to "6", '৭' to "7", '৮' to "8", '৯' to "9",
        ),
    )

    private val DEVANAGARI_TABLE = IndicTable(
        consonants = mapOf(
            'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
            'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "n",
            'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
            'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
            'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
            'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "sh",
            'ष' to "sh", 'स' to "s", 'ह' to "h", 'ळ' to "l",
            '\u0958' to "q", '\u0959' to "kh", '\u095A' to "gh", '\u095B' to "z", '\u095C' to "r", '\u095D' to "rh", '\u095E' to "f",
        ),
        independentVowels = mapOf(
            'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee",
            'उ' to "u", 'ऊ' to "oo", 'ऋ' to "ri",
            'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o",
        ),
        matras = mapOf(
            'ा' to "a", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo",
            'ृ' to "ri", 'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au", 'ॉ' to "o",
        ),
        virama = '्',
        inherentVowel = "a",
        extras = mapOf(
            'ं' to "n", 'ँ' to "n", 'ः' to "h", '़' to "",
            '।'.toChar() to ".", '॥' to ".",
            '०' to "0", '१' to "1", '२' to "2", '३' to "3", '४' to "4",
            '५' to "5", '६' to "6", '७' to "7", '८' to "8", '९' to "9",
        ),
    )

    // Natural conversational Hinglish spellings so Devanagari sentences don't get extra medial schwas
    // (e.g., करना -> "karna" instead of "karana", काम -> "kaam", चाहता हूँ -> "chahta hoon", नौकरी -> "naukri").
    private val HINGLISH_WORD_OVERRIDES: Map<String, String> = mapOf(
        "मैं" to "main",
        "में" to "mein",
        "हूँ" to "hoon",
        "हूं" to "hoon",
        "हैं" to "hain",
        "है" to "hai",
        "हो" to "ho",
        "एक" to "ek",
        "दो" to "do",
        "तीन" to "teen",
        "चार" to "char",
        "पाँच" to "paanch",
        "पांच" to "paanch",
        "काम" to "kaam",
        "नाम" to "naam",
        "बात" to "baat",
        "रात" to "raat",
        "साथ" to "saath",
        "पास" to "paas",
        "आप" to "aap",
        "आज" to "aaj",
        "कल" to "kal",
        "घर" to "ghar",
        "पानी" to "paani",
        "नौकरी" to "naukri",
        "करना" to "karna",
        "करता" to "karta",
        "करती" to "karti",
        "करते" to "karte",
        "करो" to "karo",
        "किया" to "kiya",
        "चाहता" to "chahta",
        "चाहती" to "chahti",
        "चाहते" to "chahte",
        "चाहूँगा" to "chahunga",
        "चाहूंगा" to "chahunga",
        "चाहूँगी" to "chahungi",
        "चाहूंगी" to "chahungi",
        "जाना" to "jana",
        "खाना" to "khana",
        "आना" to "aana",
        "देना" to "dena",
        "लेना" to "lena",
        "होना" to "hona",
        "रहना" to "rahna",
        "रखना" to "rakhna",
        "चलना" to "chalna",
        "देखना" to "dekhna",
        "सुनना" to "sunna",
        "बोलना" to "bolna",
        "पढ़ना" to "padhna",
        "लिखना" to "likhna",
        "सीखना" to "sikhna",
        "जानना" to "janna",
        "मिलना" to "milna",
        "कहना" to "kahna",
        "समझना" to "samajhna",
        "पूछना" to "puchna",
        "बताना" to "batana",
        "बनाना" to "banana",
        "खोलना" to "kholna",
        "सकता" to "sakta",
        "सकती" to "sakti",
        "सकते" to "sakte",
        "लगता" to "lagta",
        "लगती" to "lagti",
        "लगते" to "lagte",
        "हमारा" to "hamara",
        "तुम्हारा" to "tumhara",
        "मेरा" to "mera",
        "मेरी" to "meri",
        "मेरे" to "mere",
        "अपना" to "apna",
        "अपनी" to "apni",
        "अपने" to "apne",
        "कितना" to "kitna",
        "कितनी" to "kitni",
        "कितने" to "kitne",
        "अच्छा" to "accha",
        "अच्छी" to "acchi",
        "अच्छे" to "acche",
        "ठीक" to "theek",
        "बहुत" to "bahut",
        "धन्यवाद" to "dhanyawad",
        "शुक्रिया" to "shukriya",
        "नमस्ते" to "namaste",
        "नमस्कार" to "namaskar",
        "दोस्त" to "dost",
        "प्यार" to "pyar",
        "मदद" to "madad",
        "समझ" to "samajh",
        "समय" to "samay",
        "शहर" to "shehar",
        "दुनिया" to "duniya",
        "किताब" to "kitab",
        "पैसा" to "paisa",
        "रास्ता" to "rasta",
        "भाषा" to "bhasha",
        "सुबह" to "subah",
        "शाम" to "shaam",
        "हाँ" to "haan",
        "नहीं" to "nahi",
        "कहाँ" to "kahan",
        "यहाँ" to "yahan",
        "वहाँ" to "wahan",
        "क्यों" to "kyun",
        "क्योंकि" to "kyunki",
        "कैसे" to "kaise",
        "कैसा" to "kaisa",
        "अभी" to "abhi",
        "फिर" to "phir",
        "कुछ" to "kuch",
        "कोई" to "koi",
        "सब" to "sab",
        "लेकिन" to "lekin",
        "अगर" to "agar",
        "और" to "aur",
        "भी" to "bhi",
        "मुझे" to "mujhe",
        "तुम्हें" to "tumhe",
        "आपको" to "aapko",
        "कृपया" to "kripya",
        "माफ़" to "maaf",
        "ज़रूरी" to "zaroori",
        "आसान" to "aasaan",
        "मुश्किल" to "mushkil",
        "बड़ा" to "bada",
        "छोटा" to "chhota",
        "नया" to "naya",
        "पुराना" to "purana",
        "खुश" to "khush",
        "खुशी" to "khushi",
        "चाय" to "chai",
        "दुकान" to "dukaan",
        "बाज़ार" to "bazar",
        "स्कूल" to "school",
        "ऑफ़िस" to "office",
    )

    private val GUJARATI_TABLE = IndicTable(
        consonants = mapOf(
            'ક' to "k", 'ખ' to "kh", 'ગ' to "g", 'ઘ' to "gh", 'ઙ' to "ng",
            'ચ' to "ch", 'છ' to "chh", 'જ' to "j", 'ઝ' to "jh", 'ઞ' to "n",
            'ટ' to "t", 'ઠ' to "th", 'ડ' to "d", 'ઢ' to "dh", 'ણ' to "n",
            'ત' to "t", 'થ' to "th", 'દ' to "d", 'ધ' to "dh", 'ન' to "n",
            'પ' to "p", 'ફ' to "f", 'બ' to "b", 'ભ' to "bh", 'મ' to "m",
            'ય' to "y", 'ર' to "r", 'લ' to "l", 'વ' to "v", 'શ' to "sh",
            'ષ' to "sh", 'સ' to "s", 'હ' to "h", 'ળ' to "l",
        ),
        independentVowels = mapOf(
            'અ' to "a", 'આ' to "aa", 'ઇ' to "i", 'ઈ' to "ee",
            'ઉ' to "u", 'ઊ' to "oo", 'ઋ' to "ri",
            'એ' to "e", 'ઐ' to "ai", 'ઓ' to "o", 'ઔ' to "au",
        ),
        matras = mapOf(
            'ા' to "a", 'િ' to "i", 'ી' to "ee", 'ુ' to "u", 'ૂ' to "oo",
            'ૃ' to "ri", 'ે' to "e", 'ૈ' to "ai", 'ો' to "o", 'ૌ' to "au",
        ),
        virama = '્',
        inherentVowel = "a",
        extras = mapOf(
            'ં' to "n", 'ઃ' to "h", 'ઁ' to "n",
            '૦' to "0", '૧' to "1", '૨' to "2", '૩' to "3", '૪' to "4",
            '૫' to "5", '૬' to "6", '૭' to "7", '૮' to "8", '૯' to "9",
        ),
    )

    private val TAMIL_TABLE = IndicTable(
        consonants = mapOf(
            'க' to "k", 'ங' to "ng", 'ச' to "ch", 'ஞ' to "ny", 'ட' to "t",
            'ண' to "n", 'த' to "th", 'ந' to "n", 'ப' to "p", 'ம' to "m",
            'ய' to "y", 'ர' to "r", 'ல' to "l", 'வ' to "v", 'ழ' to "zh",
            'ள' to "l", 'ற' to "r", 'ன' to "n", 'ஜ' to "j", 'ஷ' to "sh",
            'ஸ' to "s", 'ஹ' to "h",
        ),
        independentVowels = mapOf(
            'அ' to "a", 'ஆ' to "aa", 'இ' to "i", 'ஈ' to "ee",
            'உ' to "u", 'ஊ' to "oo", 'எ' to "e", 'ஏ' to "ae",
            'ஐ' to "ai", 'ஒ' to "o", 'ஓ' to "oo", 'ஔ' to "au",
        ),
        matras = mapOf(
            'ா' to "aa", 'ி' to "i", 'ீ' to "ee", 'ு' to "u", 'ூ' to "oo",
            'ெ' to "e", 'ே' to "ae", 'ை' to "ai", 'ொ' to "o", 'ோ' to "oo", 'ௌ' to "au",
        ),
        virama = '்',
        inherentVowel = "a",
        extras = mapOf('ஃ' to "h"),
    )

    private val TELUGU_TABLE = IndicTable(
        consonants = mapOf(
            'క' to "k", 'ఖ' to "kh", 'గ' to "g", 'ఘ' to "gh", 'ఙ' to "ng",
            'చ' to "ch", 'ఛ' to "chh", 'జ' to "j", 'ఝ' to "jh", 'ఞ' to "n",
            'ట' to "t", 'ఠ' to "th", 'డ' to "d", 'ఢ' to "dh", 'ణ' to "n",
            'త' to "t", 'థ' to "th", 'ద' to "d", 'ధ' to "dh", 'న' to "n",
            'ప' to "p", 'ఫ' to "ph", 'బ' to "b", 'భ' to "bh", 'మ' to "m",
            'య' to "y", 'ర' to "r", 'ల' to "l", 'వ' to "v", 'శ' to "sh",
            'ష' to "sh", 'స' to "s", 'హ' to "h", 'ళ' to "l",
        ),
        independentVowels = mapOf(
            'అ' to "a", 'ఆ' to "aa", 'ఇ' to "i", 'ఈ' to "ee",
            'ఉ' to "u", 'ఊ' to "oo", 'ఋ' to "ru",
            'ఎ' to "e", 'ఏ' to "ae", 'ఐ' to "ai", 'ఒ' to "o", 'ఓ' to "oo", 'ఔ' to "au",
        ),
        matras = mapOf(
            'ా' to "aa", 'ి' to "i", 'ీ' to "ee", 'ు' to "u", 'ూ' to "oo",
            'ృ' to "ru", 'ె' to "e", 'ే' to "ae", 'ై' to "ai", 'ొ' to "o", 'ో' to "oo", 'ౌ' to "au",
        ),
        virama = '్',
        inherentVowel = "a",
        extras = mapOf('ం' to "m", 'ః' to "h"),
    )

    private val ARABIC_URDU_MAP = mapOf(
        'ا' to "a", 'أ' to "a", 'إ' to "i", 'آ' to "aa", 'ب' to "b", 'پ' to "p",
        'ت' to "t", 'ٹ' to "t", 'ث' to "th", 'ج' to "j", 'چ' to "ch", 'ح' to "h",
        'خ' to "kh", 'د' to "d", 'ڈ' to "d", 'ذ' to "z", 'ر' to "r", 'ڑ' to "r",
        'ز' to "z", 'ژ' to "zh", 'س' to "s", 'ش' to "sh", 'ص' to "s", 'ض' to "d",
        'ط' to "t", 'ظ' to "z", 'ع' to "a", 'غ' to "gh", 'ف' to "f", 'ق' to "q",
        'ك' to "k", 'ک' to "k", 'گ' to "g", 'ل' to "l", 'م' to "m", 'ن' to "n",
        'ں' to "n", 'ه' to "h", 'ہ' to "h", 'ھ' to "h", 'ة' to "a", 'و' to "o",
        'ي' to "i", 'ی' to "i", 'ے' to "e", 'ى' to "a", 'ئ' to "i", 'ؤ' to "u",
        'ء' to "'", 'َ' to "a", 'ِ' to "i", 'ُ' to "u", 'ً' to "an", 'ٍ' to "in",
        'ٌ' to "un", 'ْ' to "", 'ّ' to "", '؟' to "?", '،' to ",",
        '٠' to "0", '١' to "1", '٢' to "2", '٣' to "3", '٤' to "4",
        '٥' to "5", '٦' to "6", '٧' to "7", '٨' to "8", '٩' to "9",
    )

    private val CYRILLIC_MAP = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e",
        'ё' to "yo", 'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k",
        'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r",
        'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "kh", 'ц' to "ts",
        'ч' to "ch", 'ш' to "sh", 'щ' to "shch", 'ъ' to "", 'ы' to "y", 'ь' to "",
        'э' to "e", 'ю' to "yu", 'я' to "ya",
    )

    private val KANA_DIGRAPHS = mapOf(
        "きゃ" to "kya", "きゅ" to "kyu", "きょ" to "kyo",
        "しゃ" to "sha", "しゅ" to "shu", "しょ" to "sho",
        "ちゃ" to "cha", "ちゅ" to "chu", "ちょ" to "cho",
        "にゃ" to "nya", "にゅ" to "nyu", "にょ" to "nyo",
        "ひゃ" to "hya", "ひゅ" to "hyu", "ひょ" to "hyo",
        "みゃ" to "mya", "みゅ" to "myu", "みょ" to "myo",
        "りゃ" to "rya", "りゅ" to "ryu", "りょ" to "ryo",
        "ぎゃ" to "gya", "ぎゅ" to "gyu", "ぎょ" to "gyo",
        "じゃ" to "ja", "じゅ" to "ju", "じょ" to "jo",
        "びゃ" to "bya", "びゅ" to "byu", "びょ" to "byo",
        "ぴゃ" to "pya", "ぴゅ" to "pyu", "ぴょ" to "pyo",
    )

    private val KANA_SINGLE = mapOf(
        'あ' to "a", 'い' to "i", 'う' to "u", 'え' to "e", 'お' to "o",
        'か' to "ka", 'き' to "ki", 'く' to "ku", 'け' to "ke", 'こ' to "ko",
        'さ' to "sa", 'し' to "shi", 'す' to "su", 'せ' to "se", 'そ' to "so",
        'た' to "ta", 'ち' to "chi", 'つ' to "tsu", 'て' to "te", 'と' to "to",
        'な' to "na", 'に' to "ni", 'ぬ' to "nu", 'ね' to "ne", 'の' to "no",
        'は' to "ha", 'ひ' to "hi", 'ふ' to "fu", 'へ' to "he", 'ほ' to "ho",
        'ま' to "ma", 'み' to "mi", 'む' to "mu", 'め' to "me", 'も' to "mo",
        'や' to "ya", 'ゆ' to "yu", 'よ' to "yo",
        'ら' to "ra", 'り' to "ri", 'る' to "ru", 'れ' to "re", 'ろ' to "ro",
        'わ' to "wa", 'を' to "wo", 'ん' to "n",
        'が' to "ga", 'ぎ' to "gi", 'ぐ' to "gu", 'げ' to "ge", 'ご' to "go",
        'ざ' to "za", 'じ' to "ji", 'ず' to "zu", 'ぜ' to "ze", 'ぞ' to "zo",
        'だ' to "da", 'ぢ' to "ji", 'づ' to "zu", 'で' to "de", 'ど' to "do",
        'ば' to "ba", 'び' to "bi", 'ぶ' to "bu", 'べ' to "be", 'ぼ' to "bo",
        'ぱ' to "pa", 'ぴ' to "pi", 'ぷ' to "pu", 'ぺ' to "pe", 'ぽ' to "po",
        '。' to ".", '、' to ",",
    )

    private val HANGUL_INITIALS = arrayOf(
        "g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h",
    )

    private val HANGUL_MEDIALS = arrayOf(
        "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i",
    )

    private val HANGUL_FINALS = arrayOf(
        "", "k", "k", "k", "n", "n", "n", "t", "l", "k", "m", "p", "l", "l", "p", "l", "m", "p", "p", "t", "t", "ng", "t", "t", "k", "t", "p", "t",
    )
}
