package com.offlinevoice.core.keyboard

/**
 * Pure-Kotlin phonetic transliteration engine powering:
 * - Avro-style Bangla Phonetic (`ami bhalo achi` -> `আমি ভালো আছি`)
 * - Hindi Phonetic (`namaste` -> `नमस्ते`)
 * - Japanese Romaji-to-Hiragana (`konnichiwa` -> `こんにちは`)
 *
 * Returns ranked suggestion candidates so the keyboard toolbar displays live conversions.
 */
object PhoneticEngine {

    fun suggest(composingText: String, language: KeyboardLanguageId): List<String> {
        val raw = composingText.trim()
        if (raw.isEmpty()) return emptyList()

        return when (language) {
            KeyboardLanguageId.BN_AVRO -> suggestBanglaAvro(raw)
            KeyboardLanguageId.HI_PHONETIC -> suggestHindiPhonetic(raw)
            KeyboardLanguageId.JAPANESE -> suggestJapaneseHiragana(raw)
            else -> emptyList()
        }
    }

    fun primaryConversion(composingText: String, language: KeyboardLanguageId): String {
        val suggestions = suggest(composingText, language)
        return suggestions.firstOrNull() ?: composingText
    }

    // -------------------------------------------------------------------------
    // Avro-style Bangla Phonetic Engine
    // -------------------------------------------------------------------------

    private val banglaDictionary: Map<String, List<String>> = mapOf(
        "ami" to listOf("আমি", "অমি"),
        "amar" to listOf("আমার"),
        "amake" to listOf("আমাকে"),
        "amra" to listOf("আমরা"),
        "tumi" to listOf("তুমি"),
        "tomar" to listOf("তোমার"),
        "tomake" to listOf("তোমাকে"),
        "apni" to listOf("আপনি"),
        "apnar" to listOf("আপনার"),
        "bhalo" to listOf("ভালো", "ভাল"),
        "valo" to listOf("ভালো", "ভাল"),
        "bhalobasha" to listOf("ভালোবাসা"),
        "valobasha" to listOf("ভালোবাসা"),
        "bhalobashi" to listOf("ভালোবাসি"),
        "valobashi" to listOf("ভালোবাসি"),
        "achi" to listOf("আছি"),
        "asi" to listOf("আছি", "আসি"),
        "acho" to listOf("আছো", "আছ"),
        "aso" to listOf("আছো", "এসো"),
        "ache" to listOf("আছে"),
        "ase" to listOf("আছে", "আসে"),
        "achen" to listOf("আছেন"),
        "kemon" to listOf("কেমন"),
        "bangla" to listOf("বাংলা"),
        "bangladesh" to listOf("বাংলাদেশ"),
        "dhaka" to listOf("ঢাকা"),
        "dhonnobad" to listOf("ধন্যবাদ"),
        "donnobad" to listOf("ধন্যবাদ"),
        "shuvo" to listOf("শুভ"),
        "suvo" to listOf("শুভ"),
        "sokal" to listOf("সকাল"),
        "shokal" to listOf("সকাল"),
        "rat" to listOf("রাত"),
        "bondhu" to listOf("বন্ধু"),
        "kothay" to listOf("কোথায়", "কোথায়"),
        "kothai" to listOf("কোথায়", "কোথায়"),
        "keno" to listOf("কেন"),
        "ki" to listOf("কী", "কি"),
        "kikorcho" to listOf("কী করছো"),
        "korcho" to listOf("করছো", "করছ"),
        "korchi" to listOf("করছি"),
        "korbo" to listOf("করবো", "করব"),
        "korte" to listOf("করতে"),
        "kore" to listOf("করে"),
        "hobe" to listOf("হবে"),
        "hoyeche" to listOf("হয়েছে", "হয়েছে"),
        "hoise" to listOf("হয়েছে", "হইছে"),
        "chai" to listOf("চাই"),
        "jabo" to listOf("যাবো", "যাব"),
        "jachi" to listOf("যাচ্ছি"),
        "aschi" to listOf("আসছি"),
        "ekhon" to listOf("এখন"),
        "ajke" to listOf("আজকে"),
        "aj" to listOf("আজ"),
        "kal" to listOf("কাল"),
        "kalke" to listOf("কালকে"),
        "onek" to listOf("অনেক"),
        "khub" to listOf("খুব"),
        "sundor" to listOf("সুন্দর"),
        "shundor" to listOf("সুন্দর"),
        "thik" to listOf("ঠিক"),
        "salam" to listOf("সালাম"),
        "assalamu" to listOf("আসসালামু"),
        "alaikum" to listOf("আলাইকুম"),
        "nomoshkar" to listOf("নমস্কার"),
        "ha" to listOf("হ্যাঁ", "হা"),
        "hya" to listOf("হ্যাঁ"),
        "na" to listOf("না"),
        "ektu" to listOf("একটু"),
        "pore" to listOf("পরে"),
        "age" to listOf("আগে"),
        "bari" to listOf("বাড়ি", "বাড়ি"),
        "basa" to listOf("বাসা"),
        "kaj" to listOf("কাজ"),
        "somoy" to listOf("সময়", "সময়"),
        "shomoy" to listOf("সময়", "সময়"),
        "taka" to listOf("টাকা"),
        "bhai" to listOf("ভাই"),
        "vai" to listOf("ভাই"),
        "apu" to listOf("আপু"),
        "ma" to listOf("মা"),
        "baba" to listOf("বাবা")
    )

    private val banglaVowels = listOf(
        "rri" to Pair("ঋ", "ৃ"),
        "ou" to Pair("ঔ", "ৌ"),
        "oi" to Pair("ঐ", "ৈ"),
        "aa" to Pair("আ", "া"),
        "ee" to Pair("ঈ", "ী"),
        "ii" to Pair("ঈ", "ী"),
        "oo" to Pair("ঊ", "ূ"),
        "uu" to Pair("ঊ", "ূ"),
        "O" to Pair("ও", "ো"),
        "o" to Pair("অ", "ো"),
        "a" to Pair("আ", "া"),
        "i" to Pair("ই", "ি"),
        "I" to Pair("ঈ", "ী"),
        "u" to Pair("উ", "ু"),
        "U" to Pair("ঊ", "ূ"),
        "e" to Pair("এ", "ে")
    )

    private val banglaConsonants = listOf(
        "chh" to "ছ",
        "ksh" to "ক্ষ",
        "tth" to "ঠ",
        "ddh" to "ঢ",
        "ng" to "ং",
        "Ng" to "ঙ",
        "ny" to "ঞ",
        "kh" to "খ",
        "gh" to "ঘ",
        "ch" to "চ",
        "jh" to "ঝ",
        "th" to "থ",
        "Th" to "ঠ",
        "dh" to "ধ",
        "Dh" to "ঢ",
        "ph" to "ফ",
        "bh" to "ভ",
        "sh" to "শ",
        "Sh" to "ষ",
        "rh" to "ঢ়",
        "Rh" to "ঢ়",
        "T" to "ট",
        "D" to "ড",
        "N" to "ণ",
        "S" to "ষ",
        "R" to "ড়",
        "k" to "ক",
        "g" to "গ",
        "c" to "চ",
        "j" to "জ",
        "t" to "ত",
        "d" to "দ",
        "n" to "ন",
        "p" to "প",
        "f" to "ফ",
        "b" to "ব",
        "v" to "ভ",
        "m" to "ম",
        "z" to "য",
        "y" to "য়",
        "r" to "র",
        "l" to "ল",
        "s" to "স",
        "h" to "হ",
        "w" to "ও",
        "q" to "ক",
        "x" to "ক্স"
    )

    private fun suggestBanglaAvro(raw: String): List<String> {
        val lower = raw.lowercase()
        val results = LinkedHashSet<String>()

        banglaDictionary[lower]?.let { results.addAll(it) }
        results.add(transliterateBanglaAvro(raw))

        // Add prefix matches from dictionary for faster typing
        if (lower.length >= 2) {
            banglaDictionary.entries
                .asSequence()
                .filter { it.key.startsWith(lower) && it.key != lower }
                .take(2)
                .forEach { results.add(it.value.first()) }
        }

        results.add(raw) // Always allow raw English/Banglish passthrough
        return results.take(5)
    }

    fun transliterateBanglaAvro(input: String): String {
        val sb = StringBuilder()
        var i = 0
        var prevWasConsonant = false

        while (i < input.length) {
            val ch = input[i]
            when (ch) {
                '.' -> {
                    sb.append('।')
                    prevWasConsonant = false
                    i++
                    continue
                }
                '^' -> {
                    sb.append('ঁ')
                    prevWasConsonant = false
                    i++
                    continue
                }
                ':' -> {
                    sb.append('ঃ')
                    prevWasConsonant = false
                    i++
                    continue
                }
            }
            if (ch in '0'..'9') {
                sb.append(('০'.code + (ch - '0')).toChar())
                prevWasConsonant = false
                i++
                continue
            }

            // Try consonant match first
            val consMatch = banglaConsonants.firstOrNull { (key, _) ->
                input.startsWith(key, startIndex = i)
            }
            if (consMatch != null) {
                if (prevWasConsonant && consMatch.first != "ng") {
                    // Join consecutive consonants into conjunct when appropriate (e.g., "nd", "kt", "st", "pr")
                    val nextIndex = i + consMatch.first.length
                    val hasFollowingVowel = nextIndex < input.length &&
                        banglaVowels.any { (vk, _) -> input.startsWith(vk, startIndex = nextIndex) }
                    if (hasFollowingVowel || consMatch.first in setOf("r", "l", "y", "t", "d", "k", "p", "b", "m", "n")) {
                        sb.append('্')
                    }
                }
                sb.append(consMatch.second)
                prevWasConsonant = consMatch.first != "ng"
                i += consMatch.first.length
                continue
            }

            // Try vowel match
            val vowelMatch = banglaVowels.firstOrNull { (key, _) ->
                input.startsWith(key, startIndex = i)
            }
            if (vowelMatch != null) {
                if (prevWasConsonant) {
                    // Inherent 'o' after consonant is silent in Bengali unless explicitly at end or 'O'
                    if (vowelMatch.first == "o" && i + 1 < input.length) {
                        // inherent vowel, no kar needed mid-word
                    } else if (vowelMatch.first == "o") {
                        sb.append('ো')
                    } else {
                        sb.append(vowelMatch.second.second)
                    }
                } else {
                    sb.append(vowelMatch.second.first)
                }
                prevWasConsonant = false
                i += vowelMatch.first.length
                continue
            }

            sb.append(ch)
            prevWasConsonant = false
            i++
        }
        return sb.toString()
    }

    // -------------------------------------------------------------------------
    // Hindi Phonetic Engine (Devanagari)
    // -------------------------------------------------------------------------

    private val hindiDictionary: Map<String, List<String>> = mapOf(
        "namaste" to listOf("नमस्ते"),
        "namaskar" to listOf("नमस्कार"),
        "kaise" to listOf("कैसे"),
        "kaisa" to listOf("कैसा"),
        "ho" to listOf("हो"),
        "hai" to listOf("है"),
        "hain" to listOf("हैं"),
        "hoon" to listOf("हूँ"),
        "hun" to listOf("हूँ"),
        "main" to listOf("मैं"),
        "mein" to listOf("में", "मैं"),
        "aap" to listOf("आप"),
        "tum" to listOf("तुम"),
        "theek" to listOf("ठीक"),
        "thik" to listOf("ठीक"),
        "accha" to listOf("अच्छा"),
        "acha" to listOf("अच्छा"),
        "dhanyawad" to listOf("धन्यवाद"),
        "shukriya" to listOf("शुक्रिया"),
        "bharat" to listOf("भारत"),
        "hindi" to listOf("हिन्दी", "हिंदी"),
        "kya" to listOf("क्या"),
        "kyun" to listOf("क्यों"),
        "kahan" to listOf("कहाँ"),
        "kab" to listOf("कब"),
        "haan" to listOf("हाँ"),
        "nahi" to listOf("नहीं"),
        "bahut" to listOf("बहुत"),
        "dost" to listOf("दोस्त"),
        "pyaar" to listOf("प्यार"),
        "ghar" to listOf("घर"),
        "kaam" to listOf("काम")
    )

    private val hindiVowels = listOf(
        "aa" to Pair("आ", "ा"),
        "ee" to Pair("ई", "ी"),
        "ii" to Pair("ई", "ी"),
        "oo" to Pair("ऊ", "ू"),
        "uu" to Pair("ऊ", "ू"),
        "ai" to Pair("ऐ", "ै"),
        "au" to Pair("औ", "ौ"),
        "a" to Pair("अ", ""),
        "A" to Pair("आ", "ा"),
        "i" to Pair("इ", "ि"),
        "I" to Pair("ई", "ी"),
        "u" to Pair("उ", "ु"),
        "U" to Pair("ऊ", "ू"),
        "e" to Pair("ए", "े"),
        "o" to Pair("ओ", "ो")
    )

    private val hindiConsonants = listOf(
        "ksh" to "क्ष",
        "chh" to "छ",
        "kh" to "ख",
        "gh" to "घ",
        "ch" to "च",
        "jh" to "झ",
        "th" to "थ",
        "Th" to "ठ",
        "dh" to "ध",
        "Dh" to "ढ",
        "ph" to "फ",
        "bh" to "भ",
        "sh" to "श",
        "Sh" to "ष",
        "T" to "ट",
        "D" to "ड",
        "N" to "ण",
        "k" to "क",
        "g" to "ग",
        "c" to "च",
        "j" to "ज",
        "t" to "त",
        "d" to "द",
        "n" to "न",
        "p" to "प",
        "f" to "फ",
        "b" to "ब",
        "v" to "व",
        "w" to "व",
        "m" to "म",
        "y" to "य",
        "r" to "र",
        "l" to "ल",
        "s" to "स",
        "h" to "ह"
    )

    private fun suggestHindiPhonetic(raw: String): List<String> {
        val lower = raw.lowercase()
        val results = LinkedHashSet<String>()
        hindiDictionary[lower]?.let { results.addAll(it) }
        results.add(transliterateHindi(raw))
        results.add(raw)
        return results.take(5)
    }

    private fun transliterateHindi(input: String): String {
        val sb = StringBuilder()
        var i = 0
        var prevCons = false
        while (i < input.length) {
            val ch = input[i]
            if (ch == '.') {
                sb.append('।')
                prevCons = false
                i++
                continue
            }
            val cons = hindiConsonants.firstOrNull { (k, _) -> input.startsWith(k, i) }
            if (cons != null) {
                sb.append(cons.second)
                prevCons = true
                i += cons.first.length
                continue
            }
            val vow = hindiVowels.firstOrNull { (k, _) -> input.startsWith(k, i) }
            if (vow != null) {
                if (prevCons) {
                    sb.append(vow.second.second)
                } else {
                    sb.append(vow.second.first)
                }
                prevCons = false
                i += vow.first.length
                continue
            }
            sb.append(ch)
            prevCons = false
            i++
        }
        return sb.toString()
    }

    // -------------------------------------------------------------------------
    // Japanese Romaji -> Hiragana Engine
    // -------------------------------------------------------------------------

    private val hiraganaTable: List<Pair<String, String>> = listOf(
        "kya" to "きゃ", "kyu" to "きゅ", "kyo" to "きょ",
        "sha" to "しゃ", "shu" to "しゅ", "sho" to "しょ",
        "cha" to "ちゃ", "chu" to "ちゅ", "cho" to "ちょ",
        "nya" to "にゃ", "nyu" to "にゅ", "nyo" to "にょ",
        "hya" to "ひゃ", "hyu" to "ひゅ", "hyo" to "ひょ",
        "mya" to "みゃ", "myu" to "みゅ", "myo" to "みょ",
        "rya" to "りゃ", "ryu" to "りゅ", "ryo" to "りょ",
        "gya" to "ぎゃ", "gyu" to "ぎゅ", "gyo" to "ぎょ",
        "bya" to "びゃ", "byu" to "びゅ", "byo" to "びょ",
        "pya" to "ぴゃ", "pyu" to "ぴゅ", "pyo" to "ぴょ",
        "shi" to "し", "chi" to "ち", "tsu" to "つ", "fu" to "ふ",
        "ka" to "か", "ki" to "き", "ku" to "く", "ke" to "け", "ko" to "こ",
        "sa" to "さ", "su" to "す", "se" to "せ", "so" to "そ",
        "ta" to "た", "te" to "て", "to" to "と",
        "na" to "な", "ni" to "に", "nu" to "ぬ", "ne" to "ね", "no" to "の",
        "ha" to "は", "hi" to "ひ", "he" to "へ", "ho" to "ほ",
        "ma" to "ま", "mi" to "み", "mu" to "む", "me" to "め", "mo" to "も",
        "ya" to "や", "yu" to "ゆ", "yo" to "よ",
        "ra" to "ら", "ri" to "り", "ru" to "る", "re" to "れ", "ro" to "ろ",
        "wa" to "わ", "wo" to "を",
        "ga" to "が", "gi" to "ぎ", "gu" to "ぐ", "ge" to "げ", "go" to "ご",
        "za" to "ざ", "ji" to "じ", "zu" to "ず", "ze" to "ぜ", "zo" to "ぞ",
        "da" to "だ", "de" to "で", "do" to "ど",
        "ba" to "ば", "bi" to "び", "bu" to "ぶ", "be" to "べ", "bo" to "ぼ",
        "pa" to "ぱ", "pi" to "ぴ", "pu" to "ぷ", "pe" to "ぺ", "po" to "ぽ",
        "a" to "あ", "i" to "い", "u" to "う", "e" to "え", "o" to "お"
    )

    private val japaneseCommonWords: Map<String, String> = mapOf(
        "konnichiwa" to "こんにちは",
        "konbanwa" to "こんばんは",
        "arigatou" to "ありがとう",
        "ohayou" to "おはよう",
        "sayounara" to "さようなら"
    )

    private fun suggestJapaneseHiragana(raw: String): List<String> {
        val lower = raw.lowercase()
        val dictMatch = japaneseCommonWords[lower]
        val converted = transliterateRomajiToHiragana(lower)
        return listOfNotNull(dictMatch, converted, raw).distinct()
    }

    fun transliterateRomajiToHiragana(input: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < input.length) {
            if (input[i] == 'n') {
                val next = input.getOrNull(i + 1)
                val afterNext = input.getOrNull(i + 2)
                if (next == 'n') {
                    sb.append('ん')
                    // If followed by vowel/y (e.g., "konnichiwa"), keep second 'n' for "ni"
                    i += if (afterNext != null && afterNext in "aeiouy") 1 else 2
                    continue
                }
                if (next == null || (next !in "aeiouy")) {
                    sb.append('ん')
                    i++
                    continue
                }
            }
            if (i + 1 < input.length && input[i] == input[i + 1] && input[i] in "kstcpgdbzhfr") {
                sb.append('っ')
                i++
                continue
            }
            val match = hiraganaTable.firstOrNull { (k, _) -> input.startsWith(k, i) }
            if (match != null) {
                sb.append(match.second)
                i += match.first.length
            } else {
                sb.append(input[i])
                i++
            }
        }
        return sb.toString()
    }
}
