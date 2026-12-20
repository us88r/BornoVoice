package com.offlinevoice.core.keyboard

/**
 * Pure-Kotlin offline translation glossary & phonetic source normalizer.
 *
 * Ensures common Bangla/Banglish, Hindi/Hinglish, English, Arabic, and Urdu words & phrases
 * (such as `একটি` / `ekti` -> Hindi `एक` / Hinglish `ek`) translate accurately even when
 * typed phonetically in Latin script or when ML Kit returns an unchanged/offline fallback.
 */
object OfflineTranslationGlossary {

    private data class Concept(
        val bn: String,
        val bnRoman: String,
        val bnAliases: Set<String> = emptySet(),
        val hi: String,
        val hiRoman: String,
        val hiAliases: Set<String> = emptySet(),
        val en: String,
        val enAliases: Set<String> = emptySet(),
        val ar: String? = null,
        val arRoman: String? = null,
        val ur: String? = null,
        val urRoman: String? = null,
        val ja: String? = null,
        val jaRoman: String? = null,
    )

    private val concepts: List<Concept> = listOf(
        Concept(
            bn = "একটি",
            bnRoman = "ekti",
            bnAliases = setOf("একটা", "এক", "ekta", "ek", "akti", "akta", "ekto"),
            hi = "एक",
            hiRoman = "ek",
            hiAliases = setOf("एक", "ek"),
            en = "one",
            enAliases = setOf("a", "an", "one", "single"),
            ar = "واحد",
            arRoman = "wahid",
            ur = "ایک",
            urRoman = "ek",
            ja = "一つ",
            jaRoman = "hitotsu",
        ),
        Concept(
            bn = "দুটি",
            bnRoman = "duti",
            bnAliases = setOf("দুই", "দুইটা", "duita", "dui"),
            hi = "दो",
            hiRoman = "do",
            en = "two",
            ar = "اثنان",
            arRoman = "ithnan",
            ur = "دو",
            urRoman = "do",
        ),
        Concept(
            bn = "আমি",
            bnRoman = "ami",
            hi = "मैं",
            hiRoman = "main",
            hiAliases = setOf("main", "mai"),
            en = "I",
            enAliases = setOf("i", "me"),
            ar = "أنا",
            arRoman = "ana",
            ur = "میں",
            urRoman = "main",
            ja = "私",
            jaRoman = "watashi",
        ),
        Concept(
            bn = "আমার",
            bnRoman = "amar",
            hi = "मेरा",
            hiRoman = "mera",
            en = "my",
            enAliases = setOf("my", "mine"),
            ar = "لي",
            arRoman = "li",
            ur = "میرا",
            urRoman = "mera",
        ),
        Concept(
            bn = "তুমি",
            bnRoman = "tumi",
            bnAliases = setOf("আপনি", "apni"),
            hi = "तुम",
            hiRoman = "tum",
            hiAliases = setOf("आप", "aap"),
            en = "you",
            ar = "أنت",
            arRoman = "anta",
            ur = "تم",
            urRoman = "tum",
            ja = "あなた",
            jaRoman = "anata",
        ),
        Concept(
            bn = "তোমার",
            bnRoman = "tomar",
            bnAliases = setOf("আপনার", "apnar"),
            hi = "तुम्हारा",
            hiRoman = "tumhara",
            en = "your",
            ar = "لك",
            arRoman = "laka",
            ur = "تمہارا",
            urRoman = "tumhara",
        ),
        Concept(
            bn = "ভালো",
            bnRoman = "bhalo",
            bnAliases = setOf("ভাল", "valo"),
            hi = "अच्छा",
            hiRoman = "accha",
            hiAliases = setOf("acha", "accha", "badiya"),
            en = "good",
            enAliases = setOf("good", "fine", "nice", "well"),
            ar = "جيد",
            arRoman = "jayyid",
            ur = "اچھا",
            urRoman = "accha",
        ),
        Concept(
            bn = "ধন্যবাদ",
            bnRoman = "dhonnobad",
            bnAliases = setOf("donnobad"),
            hi = "धन्यवाद",
            hiRoman = "dhanyawad",
            hiAliases = setOf("shukriya", "शुक्रिया", "dhanyavaad"),
            en = "thank you",
            enAliases = setOf("thanks", "thank you"),
            ar = "شكرا",
            arRoman = "shukran",
            ur = "شکریہ",
            urRoman = "shukriya",
            ja = "ありがとう",
            jaRoman = "arigatou",
        ),
        Concept(
            bn = "হ্যালো",
            bnRoman = "hello",
            bnAliases = setOf("হেলো", "নমস্কার", "nomoshkar"),
            hi = "नमस्ते",
            hiRoman = "namaste",
            hiAliases = setOf("नमस्कार", "namaskar"),
            en = "hello",
            enAliases = setOf("hi", "hello", "hey"),
            ar = "مرحبا",
            arRoman = "marhaba",
            ur = "ہیلو",
            urRoman = "hello",
            ja = "こんにちは",
            jaRoman = "konnichiwa",
        ),
        Concept(
            bn = "হ্যাঁ",
            bnRoman = "hya",
            bnAliases = setOf("ha", "haa"),
            hi = "हाँ",
            hiRoman = "haan",
            hiAliases = setOf("han", "ji"),
            en = "yes",
            enAliases = setOf("yes", "yeah"),
            ar = "نعم",
            arRoman = "naam",
            ur = "ہاں",
            urRoman = "haan",
            ja = "はい",
            jaRoman = "hai",
        ),
        Concept(
            bn = "না",
            bnRoman = "na",
            hi = "नहीं",
            hiRoman = "nahi",
            hiAliases = setOf("nahin"),
            en = "no",
            enAliases = setOf("no", "not"),
            ar = "لا",
            arRoman = "la",
            ur = "نہیں",
            urRoman = "nahi",
            ja = "いいえ",
            jaRoman = "iie",
        ),
        Concept(
            bn = "পানি",
            bnRoman = "pani",
            bnAliases = setOf("জল", "jol", "paani"),
            hi = "पानी",
            hiRoman = "paani",
            hiAliases = setOf("pani"),
            en = "water",
            ar = "ماء",
            arRoman = "maa",
            ur = "پانی",
            urRoman = "paani",
        ),
        Concept(
            bn = "খাবার",
            bnRoman = "khabar",
            hi = "खाना",
            hiRoman = "khana",
            en = "food",
            ar = "طعام",
            arRoman = "taam",
            ur = "کھانا",
            urRoman = "khana",
        ),
        Concept(
            bn = "বন্ধু",
            bnRoman = "bondhu",
            hi = "दोस्त",
            hiRoman = "dost",
            en = "friend",
            ar = "صديق",
            arRoman = "sadiq",
            ur = "دوست",
            urRoman = "dost",
        ),
        Concept(
            bn = "ভালোবাসা",
            bnRoman = "bhalobasha",
            bnAliases = setOf("valobasha", "bhalobashi"),
            hi = "प्यार",
            hiRoman = "pyar",
            hiAliases = setOf("pyaar", "प्रेम"),
            en = "love",
            ar = "حب",
            arRoman = "hubb",
            ur = "محبت",
            urRoman = "mohabbat",
        ),
        Concept(
            bn = "বাড়ী",
            bnRoman = "bari",
            bnAliases = setOf("বাড়ি", "বাড়ি", "বাসা", "ঘর", "basa", "ghor"),
            hi = "घर",
            hiRoman = "ghar",
            en = "home",
            enAliases = setOf("home", "house"),
            ar = "بيت",
            arRoman = "bayt",
            ur = "گھر",
            urRoman = "ghar",
        ),
        Concept(
            bn = "কাজ",
            bnRoman = "kaj",
            hi = "काम",
            hiRoman = "kaam",
            en = "work",
            ar = "عمل",
            arRoman = "amal",
            ur = "کام",
            urRoman = "kaam",
        ),
        Concept(
            bn = "নাম",
            bnRoman = "nam",
            bnAliases = setOf("naam"),
            hi = "नाम",
            hiRoman = "naam",
            en = "name",
            ar = "اسم",
            arRoman = "ism",
            ur = "نام",
            urRoman = "naam",
        ),
        Concept(
            bn = "আজ",
            bnRoman = "aj",
            bnAliases = setOf("আজকে", "ajke"),
            hi = "आज",
            hiRoman = "aaj",
            en = "today",
            ar = "اليوم",
            arRoman = "al-yawm",
            ur = "آج",
            urRoman = "aaj",
        ),
        Concept(
            bn = "এখন",
            bnRoman = "ekhon",
            hi = "अभी",
            hiRoman = "abhi",
            en = "now",
            ar = "الآن",
            arRoman = "al-aan",
            ur = "ابھی",
            urRoman = "abhi",
        ),
        Concept(
            bn = "এখানে",
            bnRoman = "ekhane",
            hi = "यहाँ",
            hiRoman = "yahan",
            en = "here",
            ar = "هنا",
            arRoman = "huna",
            ur = "یہاں",
            urRoman = "yahan",
        ),
        Concept(
            bn = "কোথায়",
            bnRoman = "kothay",
            bnAliases = setOf("কোথায়", "kothai"),
            hi = "कहाँ",
            hiRoman = "kahan",
            en = "where",
            ar = "أين",
            arRoman = "ayna",
            ur = "کہاں",
            urRoman = "kahan",
        ),
        Concept(
            bn = "কেমন",
            bnRoman = "kemon",
            bnAliases = setOf("kamon"),
            hi = "कैसे",
            hiRoman = "kaise",
            hiAliases = setOf("कैसा", "kaisa"),
            en = "how",
            ar = "كيف",
            arRoman = "kayfa",
            ur = "کیسے",
            urRoman = "kaise",
        ),
        Concept(
            bn = "কেন",
            bnRoman = "keno",
            hi = "क्यों",
            hiRoman = "kyun",
            en = "why",
            ar = "لماذا",
            arRoman = "limadha",
            ur = "کیوں",
            urRoman = "kyun",
        ),
        Concept(
            bn = "সুন্দর",
            bnRoman = "sundor",
            bnAliases = setOf("shundor"),
            hi = "सुंदर",
            hiRoman = "sundar",
            en = "beautiful",
            ar = "جميل",
            arRoman = "jameel",
            ur = "خوبصورت",
            urRoman = "khubsurat",
        ),
        Concept(
            bn = "কেমন আছো",
            bnRoman = "kemon acho",
            bnAliases = setOf("kemon aso", "কেমন আছেন"),
            hi = "कैसे हो",
            hiRoman = "kaise ho",
            en = "how are you",
            ar = "كيف حالك",
            arRoman = "kayfa halak",
            ur = "آپ کیسے ہیں",
            urRoman = "aap kaise hain",
        ),
        Concept(
            bn = "আমি ভালো আছি",
            bnRoman = "ami bhalo achi",
            bnAliases = setOf("ami valo asi", "ami bhalo asi"),
            hi = "मैं ठीक हूँ",
            hiRoman = "main theek hoon",
            en = "I am fine",
            ar = "أنا بخير",
            arRoman = "ana bikhayr",
            ur = "میں ٹھیک ہوں",
            urRoman = "main theek hoon",
        ),
        Concept(
            bn = "দুঃখিত",
            bnRoman = "dukkhito",
            bnAliases = setOf("সরি"),
            hi = "माफ़ कीजिए",
            hiRoman = "maaf kijiye",
            en = "sorry",
            ar = "آسف",
            arRoman = "aasif",
            ur = "معاف کیجیے",
            urRoman = "maaf kijiye",
        ),
        Concept(
            bn = "বই",
            bnRoman = "boi",
            hi = "किताब",
            hiRoman = "kitab",
            en = "book",
            ar = "كتاب",
            arRoman = "kitab",
            ur = "کتاب",
            urRoman = "kitab",
        ),
        Concept(
            bn = "টাকা",
            bnRoman = "taka",
            hi = "पैसा",
            hiRoman = "paisa",
            en = "money",
            ar = "مال",
            arRoman = "maal",
            ur = "پیسہ",
            urRoman = "paisa",
        ),
        Concept(
            bn = "সময়",
            bnRoman = "somoy",
            bnAliases = setOf("সময়", "shomoy"),
            hi = "समय",
            hiRoman = "samay",
            en = "time",
            ar = "وقت",
            arRoman = "waqt",
            ur = "وقت",
            urRoman = "waqt",
        ),
        Concept(
            bn = "দিন",
            bnRoman = "din",
            hi = "दिन",
            hiRoman = "din",
            en = "day",
            ar = "يوم",
            arRoman = "yawm",
            ur = "دن",
            urRoman = "din",
        ),
        Concept(
            bn = "রাত",
            bnRoman = "rat",
            hi = "रात",
            hiRoman = "raat",
            en = "night",
            ar = "ليل",
            arRoman = "layl",
            ur = "رات",
            urRoman = "raat",
        ),
    )

    // Unambiguous Banglish words that should normalize to Bengali script when source is "bn" or "auto"
    private val unambiguousBanglish: Set<String> = setOf(
        "ekti", "ekta", "akti", "akta", "ami", "amar", "amake", "amader", "tumi", "tomar",
        "tomake", "apni", "apnar", "bhalo", "valo", "bhalobasha", "bhalobashi", "achi", "ache",
        "kemon", "kamon", "dhonnobad", "donnobad", "kothay", "kothai", "ekhon", "ekhane",
        "bondhu", "khabar", "shundor", "sundor", "shobai", "sobai", "ektu", "kintu", "jodi",
        "tahole", "jonno", "sathe", "theke", "bhat", "nomoshkar", "duti", "duita", "bangla",
        "bangladesh", "taka"
    )

    // Unambiguous Hinglish words that should normalize to Devanagari when source is "hi"
    private val unambiguousHinglish: Set<String> = setOf(
        "namaste", "namaskar", "dhanyawad", "dhanyavaad", "shukriya", "accha", "acha",
        "bahut", "bohot", "kaise", "kaisa", "kahan", "kyunki", "lekin", "theek", "thik",
        "nahi", "nahin", "haan", "pyar", "pyaar", "dost", "ghar", "paani", "khana", "abhi",
        "yahan", "wahan", "tumhara", "mera"
    )

    private val exactLookup: Map<String, Concept> by lazy {
        val map = LinkedHashMap<String, Concept>()
        for (c in concepts) {
            fun put(key: String?) {
                if (key.isNullOrBlank()) return
                map.putIfAbsent(normalizeKey(key), c)
            }
            put(c.bn)
            put(c.bnRoman)
            c.bnAliases.forEach { put(it) }
            put(c.hi)
            put(c.hiRoman)
            c.hiAliases.forEach { put(it) }
            put(c.en)
            c.enAliases.forEach { put(it) }
            put(c.ar)
            put(c.arRoman)
            put(c.ur)
            put(c.urRoman)
            put(c.ja)
            put(c.jaRoman)
        }
        map
    }

    /**
     * Normalizes Latin-script Banglish / Hinglish input into native Bengali / Devanagari script
     * before calling ML Kit so single words like `ekti` aren't misread as English.
     */
    fun normalizePhoneticSourceIfNeeded(
        text: String,
        sourceCode: String,
    ): Pair<String, String?> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return trimmed to null
        val scriptHint = TransliterationEngine.detectScriptLanguageHint(trimmed)
        if (scriptHint != null) return trimmed to null

        val normSource = TranslationLanguageCatalog.normalizeCode(sourceCode)
        val tokens = trimmed.split(Regex("\\s+"))
        val lowerTokens = tokens.map { normalizeKey(it) }

        if (normSource == "bn" || normSource == TranslationLanguageCatalog.AUTO_CODE) {
            val matchCount = lowerTokens.count { it in unambiguousBanglish }
            val shouldConvertBn = (normSource == "bn" && trimmed.any { it.isLetter() }) ||
                (normSource == TranslationLanguageCatalog.AUTO_CODE && matchCount > 0 && matchCount * 2 >= lowerTokens.size)
            if (shouldConvertBn) {
                val converted = tokens.joinToString(" ") { tok ->
                    val stripped = tok.trim(',', '.', '!', '?', ';', ':', '।')
                    if (stripped.isEmpty()) tok
                    else {
                        val suffix = tok.substring(tok.indexOf(stripped) + stripped.length)
                        val prefix = tok.substring(0, tok.indexOf(stripped))
                        prefix + PhoneticEngine.primaryConversion(stripped, KeyboardLanguageId.BN_AVRO) + suffix
                    }
                }
                return converted to "bn"
            }
        }

        if (normSource == "hi" || normSource == TranslationLanguageCatalog.AUTO_CODE) {
            val matchCount = lowerTokens.count { it in unambiguousHinglish }
            val shouldConvertHi = (normSource == "hi" && trimmed.any { it.isLetter() }) ||
                (normSource == TranslationLanguageCatalog.AUTO_CODE && matchCount > 0 && matchCount * 2 >= lowerTokens.size)
            if (shouldConvertHi) {
                val converted = tokens.joinToString(" ") { tok ->
                    val stripped = tok.trim(',', '.', '!', '?', ';', ':', '।')
                    if (stripped.isEmpty()) tok
                    else {
                        val suffix = tok.substring(tok.indexOf(stripped) + stripped.length)
                        val prefix = tok.substring(0, tok.indexOf(stripped))
                        prefix + PhoneticEngine.primaryConversion(stripped, KeyboardLanguageId.HI_PHONETIC) + suffix
                    }
                }
                return converted to "hi"
            }
        }

        return trimmed to null
    }

    /**
     * Looks up a high-accuracy glossary translation for common words/phrases across
     * Bangla/Banglish, Hindi/Hinglish, English, Arabic, Urdu, and Japanese.
     */
    fun lookup(
        text: String,
        targetCode: String,
        scriptStyle: OutputScriptStyle = OutputScriptStyle.NATIVE,
    ): String? {
        val key = normalizeKey(text)
        if (key.isEmpty()) return null
        val concept = exactLookup[key] ?: return null
        val tgt = TranslationLanguageCatalog.normalizeCode(targetCode)
        val wantRoman = scriptStyle == OutputScriptStyle.ROMANIZED
        return when (tgt) {
            "bn" -> if (wantRoman) concept.bnRoman else concept.bn
            "hi" -> if (wantRoman) concept.hiRoman else concept.hi
            "en" -> concept.en
            "ar" -> if (wantRoman) concept.arRoman ?: concept.ar else concept.ar
            "ur" -> if (wantRoman) concept.urRoman ?: concept.ur else concept.ur
            "ja" -> if (wantRoman) concept.jaRoman ?: concept.ja else concept.ja
            else -> null
        }
    }

    private fun normalizeKey(text: String): String =
        text.trim()
            .trim(',', '.', '!', '?', ';', ':', '।', '۔', '،', '。', '、')
            .lowercase()
            .replace(Regex("\\s+"), " ")
}
