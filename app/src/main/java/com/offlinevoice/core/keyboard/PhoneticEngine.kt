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
    // Gboard-style Accurate Bangla Phonetic Engine (Avro / Transliteration)
    // -------------------------------------------------------------------------

    private val banglaDictionary: Map<String, List<String>> = mapOf(
        "ami" to listOf("আমি", "অমি", "আমী", "আম"),
        "amar" to listOf("আমার", "অমর"),
        "amake" to listOf("আমাকে"),
        "amader" to listOf("আমাদের"),
        "amra" to listOf("আমরা"),
        "tumi" to listOf("তুমি"),
        "tomar" to listOf("তোমার"),
        "tomake" to listOf("তোমাকে"),
        "tomader" to listOf("তোমাদের"),
        "tomra" to listOf("তোমরা"),
        "apni" to listOf("আপনি"),
        "apnar" to listOf("আপনার"),
        "apnake" to listOf("আপনাকে"),
        "apnader" to listOf("আপনাদের"),
        "tini" to listOf("তিনি"),
        "tar" to listOf("তার", "তাঁর"),
        "tader" to listOf("তাদের"),
        "ora" to listOf("ওরা"),
        "oder" to listOf("ওদের"),
        "se" to listOf("সে"),
        "she" to listOf("সে"),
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
        "achis" to listOf("আছিস"),
        "ache" to listOf("আছে"),
        "ase" to listOf("আছে", "আসে"),
        "achen" to listOf("আছেন"),
        "kemon" to listOf("কেমন"),
        "kamon" to listOf("কেমন"),
        "bangla" to listOf("বাংলা"),
        "bangladesh" to listOf("বাংলাদেশ"),
        "bhasha" to listOf("ভাষা"),
        "vasa" to listOf("ভাষা"),
        "dhaka" to listOf("ঢাকা"),
        "kolkata" to listOf("কলকাতা"),
        "calcutta" to listOf("কলকাতা"),
        "kotulpur" to listOf("কোতুলপুর", "কতুলপুর"),
        "bankura" to listOf("বাঁকুড়া", "বাঁকুড়া"),
        "bishnupur" to listOf("বিষ্ণুপুর"),
        "arambagh" to listOf("আরামবাগ"),
        "purulia" to listOf("পুরুলিয়া", "পুরুলিয়া"),
        "bardhaman" to listOf("বর্ধমান"),
        "burdwan" to listOf("বর্ধমান"),
        "medinipur" to listOf("মেদিনীপুর"),
        "hooghly" to listOf("হুগলি"),
        "howrah" to listOf("হাওড়া", "হাওড়া"),
        "siliguri" to listOf("শিলিগুড়ি", "শিলিগুড়ি"),
        "asansol" to listOf("আসানসোল"),
        "durgapur" to listOf("দুর্গাপুর"),
        "chattogram" to listOf("চট্টগ্রাম"),
        "chittagong" to listOf("চট্টগ্রাম"),
        "sylhet" to listOf("সিলেট"),
        "rajshahi" to listOf("রাজশাহী"),
        "khulna" to listOf("খুলনা"),
        "barishal" to listOf("বরিশাল"),
        "mymensingh" to listOf("ময়মনসিংহ"),
        "rangpur" to listOf("রংপুর"),
        "comilla" to listOf("কুমিল্লা"),
        "cumilla" to listOf("কুমিল্লা"),
        "india" to listOf("ইন্ডিয়া", "ভারত"),
        "bharat" to listOf("ভারত"),
        // Popular names & surnames
        "rofikul" to listOf("রফিকুল", "রফিকূল", "রোফিকুল"),
        "rafikul" to listOf("রফিকুল", "রফিকূল"),
        "rafiqul" to listOf("রফিকুল", "রফিকূল"),
        "gayen" to listOf("গায়েন", "গায়েন", "গায়ন"),
        "gayan" to listOf("গায়েন", "গায়ন"),
        "rahul" to listOf("রাহুল"),
        "rohit" to listOf("রোহিত"),
        "amit" to listOf("অমিত"),
        "sumit" to listOf("সুমিত"),
        "suman" to listOf("সুমন"),
        "soumik" to listOf("সৌমিক"),
        "sourav" to listOf("সৌরভ"),
        "subham" to listOf("শুভম"),
        "sujoy" to listOf("সুজয়"),
        "sanjay" to listOf("সঞ্জয়"),
        "ananya" to listOf("অনন্যা"),
        "priya" to listOf("প্রিয়া"),
        "puja" to listOf("পূজা"),
        "karim" to listOf("করিম"),
        "rahim" to listOf("রহিম"),
        "shakib" to listOf("সাকিব", "শাকিব"),
        "salman" to listOf("সালমান"),
        "tanvir" to listOf("তানভীর"),
        "tasnim" to listOf("তাসনিম"),
        "nusrat" to listOf("নুসরাত"),
        "fatima" to listOf("ফাতিমা"),
        "ayesha" to listOf("আয়েশা"),
        "imran" to listOf("ইমরান"),
        "sohel" to listOf("সোহেল"),
        "akash" to listOf("আকাশ"),
        "bikash" to listOf("বিকাশ"),
        "dipak" to listOf("দীপক"),
        "ariful" to listOf("আরিফুল"),
        "ashraful" to listOf("আশরাফুল"),
        "kamrul" to listOf("কামরুল"),
        "nazmul" to listOf("নাজমুল"),
        "saiful" to listOf("সাইফুল"),
        "mizanur" to listOf("মিজানুর"),
        "faruk" to listOf("ফারুক"),
        "hasan" to listOf("হাসান"),
        "hossain" to listOf("হোসেন", "হোসাইন"),
        "mondal" to listOf("মণ্ডল", "মন্ডল"),
        "sarkar" to listOf("সরকার"),
        "biswas" to listOf("বিশ্বাস"),
        "das" to listOf("দাস"),
        "roy" to listOf("রায়"),
        "sen" to listOf("সেন"),
        "ghosh" to listOf("ঘোষ"),
        "bose" to listOf("বসু", "বোস"),
        "mitra" to listOf("মিত্র"),
        "dutta" to listOf("দত্ত"),
        "pal" to listOf("পাল"),
        "paul" to listOf("পাল"),
        "halder" to listOf("হালদার"),
        "naskar" to listOf("নস্কর"),
        "khan" to listOf("খান"),
        "ahmed" to listOf("আহমেদ", "আহমদ"),
        "islam" to listOf("ইসলাম"),
        "ali" to listOf("আলী", "আলি"),
        "sheikh" to listOf("শেখ"),
        "begum" to listOf("বেগম"),
        "khatun" to listOf("খাতুন"),
        "parvin" to listOf("পারভীন"),
        "sultana" to listOf("সুলতানা"),
        "chowdhury" to listOf("চৌধুরী"),
        // Everyday vocabulary
        "dhonnobad" to listOf("ধন্যবাদ"),
        "donnobad" to listOf("ধন্যবাদ"),
        "shuvo" to listOf("শুভ"),
        "suvo" to listOf("শুভ"),
        "sokal" to listOf("সকাল"),
        "shokal" to listOf("সকাল"),
        "bikal" to listOf("বিকাল"),
        "sondha" to listOf("সন্ধ্যা"),
        "rat" to listOf("রাত"),
        "din" to listOf("দিন"),
        "bondhu" to listOf("বন্ধু"),
        "kothay" to listOf("কোথায়", "কোথায়"),
        "kothai" to listOf("কোথায়", "কোথায়"),
        "kotha" to listOf("কথা"),
        "keno" to listOf("কেন"),
        "ki" to listOf("কী", "কি"),
        "kikorcho" to listOf("কী করছো"),
        "korcho" to listOf("করছো", "করছ"),
        "korchi" to listOf("করছি"),
        "korbo" to listOf("করবো", "করব"),
        "korben" to listOf("করবেন"),
        "koren" to listOf("করেন"),
        "korte" to listOf("করতে"),
        "kore" to listOf("করে"),
        "hobe" to listOf("হবে"),
        "hoye" to listOf("হয়ে", "হয়ে"),
        "holo" to listOf("হলো", "হল"),
        "chilo" to listOf("ছিল", "ছিলো"),
        "hoyeche" to listOf("হয়েছে", "হয়েছে"),
        "hoise" to listOf("হয়েছে", "হইছে"),
        "chai" to listOf("চাই"),
        "jabo" to listOf("যাবো", "যাব"),
        "jachi" to listOf("যাচ্ছি"),
        "aschi" to listOf("আসছি"),
        "ekhon" to listOf("এখন"),
        "ekhane" to listOf("এখানে"),
        "okhane" to listOf("ওখানে"),
        "sekhane" to listOf("সেখানে"),
        "jekhane" to listOf("যেখানে"),
        "tokhon" to listOf("তখন"),
        "jokhon" to listOf("যখন"),
        "kokhon" to listOf("কখন"),
        "ajke" to listOf("আজকে"),
        "aj" to listOf("আজ"),
        "kal" to listOf("কাল"),
        "kalke" to listOf("কালকে"),
        "onek" to listOf("অনেক"),
        "khub" to listOf("খুব"),
        "khobor" to listOf("খবর"),
        "khabor" to listOf("খবর"),
        "sundor" to listOf("সুন্দর"),
        "shundor" to listOf("সুন্দর"),
        "darun" to listOf("দারুণ", "দারুন"),
        "priyo" to listOf("প্রিয়"),
        "prothom" to listOf("প্রথম"),
        "thik" to listOf("ঠিক"),
        "salam" to listOf("সালাম"),
        "assalamu" to listOf("আসসালামু"),
        "alaikum" to listOf("আলাইকুম"),
        "nomoshkar" to listOf("নমস্কার"),
        "ha" to listOf("হ্যাঁ", "হা"),
        "hya" to listOf("হ্যাঁ"),
        "na" to listOf("না"),
        "kintu" to listOf("কিন্তু"),
        "jodi" to listOf("যদি"),
        "tahole" to listOf("তাহলে"),
        "jonno" to listOf("জন্য"),
        "sathe" to listOf("সাথে"),
        "theke" to listOf("থেকে"),
        "kache" to listOf("কাছে"),
        "dure" to listOf("দূরে"),
        "sob" to listOf("সব"),
        "sobai" to listOf("সবাই"),
        "shobai" to listOf("সবাই"),
        "ektu" to listOf("একটু"),
        "pore" to listOf("পরে"),
        "age" to listOf("আগে"),
        "bari" to listOf("বাড়ি", "বাড়ি"),
        "basa" to listOf("বাসা"),
        "ghor" to listOf("ঘর"),
        "bajar" to listOf("বাজার"),
        "desh" to listOf("দেশ"),
        "gram" to listOf("গ্রাম"),
        "shohor" to listOf("শহর"),
        "kaj" to listOf("কাজ"),
        "mon" to listOf("মন"),
        "naam" to listOf("নাম"),
        "nam" to listOf("নাম"),
        "manush" to listOf("মানুষ"),
        "chele" to listOf("ছেলে"),
        "meye" to listOf("মেয়ে"),
        "somoy" to listOf("সময়", "সময়"),
        "shomoy" to listOf("সময়", "সময়"),
        "taka" to listOf("টাকা"),
        "jol" to listOf("জল"),
        "pani" to listOf("পানি"),
        "paani" to listOf("পানি"),
        "khabar" to listOf("খাবার"),
        "ek" to listOf("এক"),
        "ekti" to listOf("একটি", "একটী"),
        "akti" to listOf("একটি"),
        "ekta" to listOf("একটা"),
        "akta" to listOf("একটা"),
        "ekto" to listOf("একটা", "একটি"),
        "eki" to listOf("একই"),
        "ekoi" to listOf("একই"),
        "ekdin" to listOf("একদিন"),
        "ekbar" to listOf("একবার"),
        "ekjon" to listOf("একজন"),
        "ekshathe" to listOf("একসাথে"),
        "ekmatro" to listOf("একমাত্র"),
        "ektuku" to listOf("একটুকু"),
        "duti" to listOf("দুটি", "দুটী"),
        "duita" to listOf("দুইটা"),
        "tinti" to listOf("তিনটি"),
        "tinta" to listOf("তিনটা"),
        "eta" to listOf("এটা"),
        "eti" to listOf("এটি"),
        "ota" to listOf("ওটা"),
        "oti" to listOf("ওটি"),
        "seta" to listOf("সেটা"),
        "seti" to listOf("সেটি"),
        "jeta" to listOf("যেটা"),
        "jeti" to listOf("যেটি"),
        "konta" to listOf("কোনটা"),
        "konti" to listOf("কোনটি"),
        "konota" to listOf("কোনোটা"),
        "sotti" to listOf("সত্যি"),
        "shotti" to listOf("সত্যি"),
        "bolte" to listOf("বলতে"),
        "thakte" to listOf("থাকতে"),
        "dekhte" to listOf("দেখতে"),
        "rakhte" to listOf("রাখতে"),
        "hote" to listOf("হতে"),
        "choto" to listOf("ছোটো", "ছোট"),
        "boro" to listOf("বড়ো", "বড়"),
        "koti" to listOf("কোটি"),
        "thikana" to listOf("ঠিকানা"),
        "daktar" to listOf("ডাক্তার"),
        "mukti" to listOf("মুক্তি"),
        "shokti" to listOf("শক্তি"),
        "shakti" to listOf("শক্তি"),
        "bhokti" to listOf("ভক্তি"),
        "rokto" to listOf("রক্ত"),
        "lokkho" to listOf("লক্ষ্য"),
        "baktir" to listOf("ব্যক্তির"),
        "prokash" to listOf("প্রকাশ"),
        "proti" to listOf("প্রতি"),
        "protidin" to listOf("প্রতিদিন"),
        "somporke" to listOf("সম্পর্কে"),
        "kothin" to listOf("কঠিন"),
        "sohoj" to listOf("সহজ"),
        "khushi" to listOf("খুশি", "খুশী"),
        "dorkar" to listOf("দরকার"),
        "sorkar" to listOf("সরকার"),
        "shorkar" to listOf("সরকার"),
        "bishes" to listOf("বিশেষ"),
        "bishesh" to listOf("বিশেষ"),
        "shikkha" to listOf("শিক্ষা"),
        "shikhkha" to listOf("শিক্ষা"),
        "bikkhato" to listOf("বিখ্যাত"),
        "jibon" to listOf("জীবন"),
        "jeebon" to listOf("জীবন"),
        "prithibi" to listOf("পৃথিবী"),
        "shomossa" to listOf("সমস্যা"),
        "somossa" to listOf("সমস্যা"),
        "uttor" to listOf("উত্তর"),
        "proshno" to listOf("প্রশ্ন"),
        "prosno" to listOf("প্রশ্ন"),
        "shobdo" to listOf("শব্দ"),
        "sobdo" to listOf("শব্দ"),
        "bakko" to listOf("বাক্য"),
        "golpo" to listOf("গল্প"),
        "kobita" to listOf("কবিতা"),
        "gaan" to listOf("গান"),
        "gan" to listOf("গান"),
        "boi" to listOf("বই"),
        "shob" to listOf("সব"),
        "korun" to listOf("করুন"),
        "khabo" to listOf("খাবো", "খাব"),
        "bhat" to listOf("ভাত"),
        "bhai" to listOf("ভাই"),
        "vai" to listOf("ভাই"),
        "bon" to listOf("বোন"),
        "apu" to listOf("আপু"),
        "dada" to listOf("দাদা"),
        "didi" to listOf("দিদি"),
        "ma" to listOf("মা"),
        "baba" to listOf("বাবা"),
        "hello" to listOf("হ্যালো", "হেলো"),
        "hi" to listOf("হাই"),
        "bye" to listOf("বাই"),
        "ok" to listOf("ওকে", "ঠিক আছে"),
        "thanks" to listOf("থ্যাংকস", "ধন্যবাদ"),
        "sorry" to listOf("সরি", "দুঃখিত")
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
        "rh" to "ঢ়",
        "Rh" to "ঢ়",
        "T" to "ট",
        "D" to "ড",
        "N" to "ণ",
        "S" to "ষ",
        "R" to "ড়",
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
        "y" to "য়",
        "r" to "র",
        "l" to "ল",
        "s" to "স",
        "h" to "হ",
        "w" to "ও",
        "q" to "ক",
        "x" to "ক্স"
    )

    // Real Bengali consonant clusters that should form যুক্তাক্ষর (virama ্ join),
    // avoiding false joins like "l + p" inside "kotulpur" -> কোতুলপুর
    // or "k + t" inside "ekti" -> একটি (common Sanskrit kt words live in banglaDictionary).
    private val banglaValidConjuncts: Set<String> = setOf(
        "kk", "kr", "kl", "kw", "ky", "km", "kn", "ksh",
        "gr", "gl", "gn", "gy", "gd", "ghr",
        "ngk", "ngg", "nc", "nj",
        "cc", "cr", "cy",
        "jj", "jr", "jy", "jn",
        "tt", "tr", "tw", "ty", "tm", "tn", "tth",
        "dd", "dr", "dw", "dy", "dm", "dn", "dg", "db", "ddh",
        "nt", "nd", "nn", "nm", "ny", "nr", "nth", "ndh", "nT", "nD", "ns", "nk",
        "pp", "pt", "pr", "pl", "py", "pn", "ps",
        "bb", "bd", "br", "bl", "by", "bj",
        "mm", "mp", "mb", "mr", "ml", "my", "mn", "ms", "mh",
        "sk", "st", "sp", "sr", "sl", "sw", "sy", "sm", "sn", "sth",
        "ll", "ly", "lw",
        "hr", "hl", "hm", "hn", "hy", "hw",
        "bdh", "bhr", "phr", "khr", "thr", "dhr", "shr"
    )

    private fun normalizeInputForAvro(raw: String): String {
        if (raw.isEmpty()) return raw
        // If user capitalized only the first letter (e.g. Auto-Cap or Shift: "Ami", "Rofikul", "Kotulpur", "Gayen"),
        // treat the leading capital as lowercase so it matches natural phonetic rules cleanly.
        val restAllLower = raw.length == 1 || raw.substring(1).none { it.isUpperCase() }
        return if (raw[0].isUpperCase() && restAllLower) {
            raw[0].lowercaseChar() + raw.substring(1)
        } else {
            raw
        }
    }

    private fun suggestBanglaAvro(raw: String): List<String> {
        val lower = raw.lowercase()
        val normalized = normalizeInputForAvro(raw)
        val results = LinkedHashSet<String>()

        // 1. Exact dictionary matches first (highest accuracy for words, names, places)
        banglaDictionary[lower]?.let { results.addAll(it) }

        // 2. Smart rule-based transliteration (with place-suffix o-kar awareness)
        val preferOpenOKar = lower.endsWith("pur") ||
            lower.endsWith("bari") ||
            lower.endsWith("bazar") ||
            lower.endsWith("para") ||
            lower.endsWith("nagar") ||
            lower.endsWith("ganj") ||
            lower.endsWith("daha") ||
            lower.endsWith("ghat") ||
            lower.endsWith("hat") ||
            lower.endsWith("gram") ||
            lower.endsWith("bad")
        if (preferOpenOKar) {
            results.add(transliterateBanglaAvro(normalized, openSyllableOKar = true))
            results.add(transliterateBanglaAvro(normalized, openSyllableOKar = false))
        } else {
            results.add(transliterateBanglaAvro(normalized, openSyllableOKar = false))
            val oKarVariant = transliterateBanglaAvro(normalized, openSyllableOKar = true)
            results.add(oKarVariant)
        }

        // 3. Common phonetic alternate spellings (e.g., হ্রস্ব/দীর্ঘ ই-কার ও উ-কার, বিসর্গ)
        val primary = results.firstOrNull().orEmpty()
        if (primary.isNotEmpty()) {
            if (primary.contains('ি')) results.add(primary.replaceFirst('ি', 'ী'))
            if (primary.contains('ু')) results.add(primary.replaceFirst('ু', 'ূ'))
            if (primary.contains('ী')) results.add(primary.replaceFirst('ী', 'ি'))
            if (primary.contains('ূ')) results.add(primary.replaceFirst('ূ', 'ু'))
            if (primary.contains("য়")) results.add(primary.replace("য়", "য়"))
            if (primary.contains("ড়")) results.add(primary.replace("ড়", "ড়"))
        }

        // 4. Dictionary prefix completions for faster typing & expanded grid
        if (lower.length >= 2) {
            banglaDictionary.entries
                .asSequence()
                .filter { it.key.startsWith(lower) && it.key != lower }
                .take(8)
                .forEach { entry -> results.addAll(entry.value.take(2)) }
        }

        results.add(raw) // Always allow raw English/Banglish passthrough
        return results.filter { it.isNotEmpty() }.take(16)
    }

    fun transliterateBanglaAvro(input: String, openSyllableOKar: Boolean = false): String {
        val text = normalizeInputForAvro(input)
        val sb = StringBuilder()
        var i = 0
        var prevConsKey: String? = null

        while (i < text.length) {
            val ch = text[i]
            when (ch) {
                '.' -> {
                    sb.append('।')
                    prevConsKey = null
                    i++
                    continue
                }
                '^' -> {
                    sb.append('ঁ')
                    prevConsKey = null
                    i++
                    continue
                }
                ':' -> {
                    sb.append('ঃ')
                    prevConsKey = null
                    i++
                    continue
                }
            }
            if (ch in '0'..'9') {
                sb.append(('০'.code + (ch - '0')).toChar())
                prevConsKey = null
                i++
                continue
            }

            // Try consonant match first (case-sensitive match, then lowercase fallback for mid-word caps)
            val consMatch = banglaConsonants.firstOrNull { (key, _) ->
                text.startsWith(key, startIndex = i)
            } ?: banglaConsonants.firstOrNull { (key, _) ->
                key.all { it.isLowerCase() } && text.startsWith(key, startIndex = i, ignoreCase = true)
            }
            if (consMatch != null) {
                val curKey = consMatch.first
                val prevKey = prevConsKey
                var isConjunct = false
                if (prevKey != null && prevKey != "ng" && curKey != "ng") {
                    val pair = prevKey.lowercase() + curKey.lowercase()
                    if (pair in banglaValidConjuncts) {
                        sb.append('্')
                        isConjunct = true
                    }
                }
                // Use proper Bengali ya-phala (য) and ba-phala (ব) when forming conjuncts
                val glyph = when {
                    isConjunct && curKey.equals("y", ignoreCase = true) -> "য"
                    isConjunct && curKey.equals("w", ignoreCase = true) -> "ব"
                    else -> consMatch.second
                }
                sb.append(glyph)
                prevConsKey = curKey
                i += curKey.length
                continue
            }

            // Try vowel match (case-sensitive match, then lowercase fallback)
            val vowelMatch = banglaVowels.firstOrNull { (key, _) ->
                text.startsWith(key, startIndex = i)
            } ?: banglaVowels.firstOrNull { (key, _) ->
                key.all { it.isLowerCase() } && text.startsWith(key, startIndex = i, ignoreCase = true)
            }
            if (vowelMatch != null) {
                if (prevConsKey == "ng") {
                    // Convert anusvara (ং) to velar nasal (ঙ) before a vowel so the matra attaches properly
                    if (sb.isNotEmpty() && sb.last() == 'ং') {
                        sb.setCharAt(sb.length - 1, 'ঙ')
                    }
                    val vKey = vowelMatch.first
                    if (!(vKey == "o" && i + 1 < text.length && !openSyllableOKar)) {
                        sb.append(vowelMatch.second.second)
                    }
                } else if (prevConsKey != null) {
                    val vKey = vowelMatch.first
                    when {
                        vKey == "o" && i + 1 >= text.length -> sb.append('ো')
                        vKey == "o" && openSyllableOKar && i == 1 -> sb.append('ো')
                        vKey == "o" -> {
                            // Inherent vowel mid-word unless explicitly uppercase 'O' or open-syllable variant
                        }
                        else -> sb.append(vowelMatch.second.second)
                    }
                } else {
                    sb.append(vowelMatch.second.first)
                }
                prevConsKey = null
                i += vowelMatch.first.length
                continue
            }

            sb.append(ch)
            prevConsKey = null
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
        "bohot" to listOf("बहुत"),
        "dost" to listOf("दोस्त"),
        "pyaar" to listOf("प्यार"),
        "pyar" to listOf("प्यार"),
        "ghar" to listOf("घर"),
        "kaam" to listOf("काम"),
        "naam" to listOf("नाम"),
        "ek" to listOf("एक"),
        "do" to listOf("दो"),
        "teen" to listOf("तीन"),
        "char" to listOf("चार"),
        "paanch" to listOf("पाँच"),
        "saat" to listOf("सात"),
        "aath" to listOf("आठ"),
        "nau" to listOf("नौ"),
        "das" to listOf("दस"),
        "prakash" to listOf("प्रकाश"),
        "krishna" to listOf("कृष्ण"),
        "shri" to listOf("श्री"),
        "bhai" to listOf("भाई"),
        "behan" to listOf("बहन"),
        "maa" to listOf("माँ"),
        "pita" to listOf("पिता"),
        "beta" to listOf("बेटा"),
        "beti" to listOf("बेटी"),
        "mitra" to listOf("मित्र"),
        "desh" to listOf("देश"),
        "shehar" to listOf("शहर"),
        "gaon" to listOf("गाँव"),
        "paani" to listOf("पानी"),
        "pani" to listOf("पानी"),
        "khana" to listOf("खाना"),
        "subah" to listOf("सुबह"),
        "shaam" to listOf("शाम"),
        "raat" to listOf("रात"),
        "din" to listOf("दिन"),
        "aaj" to listOf("आज"),
        "kal" to listOf("कल"),
        "abhi" to listOf("अभी"),
        "yahan" to listOf("यहाँ"),
        "wahan" to listOf("वहाँ"),
        "jahan" to listOf("जहाँ"),
        "kyunki" to listOf("क्योंकि"),
        "lekin" to listOf("लेकिन"),
        "phir" to listOf("फिर"),
        "sab" to listOf("सब"),
        "sabko" to listOf("सबको"),
        "kuch" to listOf("कुछ"),
        "koi" to listOf("कोई"),
        "sundar" to listOf("सुंदर"),
        "pyara" to listOf("प्यारा"),
        "mubarak" to listOf("मुबारक"),
        "swagat" to listOf("स्वागत"),
        "dhanyavaad" to listOf("धन्यवाद"),
        "alvida" to listOf("अलविदा"),
        "salam" to listOf("सलाम"),
        "ji" to listOf("जी"),
        "han" to listOf("हाँ"),
        "nahin" to listOf("नहीं"),
        "karo" to listOf("करो"),
        "karna" to listOf("करना"),
        "karta" to listOf("करता"),
        "karti" to listOf("करती"),
        "raha" to listOf("रहा"),
        "rahi" to listOf("रही"),
        "rahe" to listOf("रहे"),
        "gaya" to listOf("गया"),
        "gayi" to listOf("गई"),
        "gaye" to listOf("गए"),
        "aaya" to listOf("आया"),
        "aayi" to listOf("आई"),
        "aaye" to listOf("आए"),
        "bhi" to listOf("भी"),
        "aur" to listOf("और"),
        "agar" to listOf("अगर"),
        "sirf" to listOf("सिर्फ़", "सिर्फ"),
        "sach" to listOf("सच"),
        "samay" to listOf("समय"),
        "duniya" to listOf("दुनिया"),
        "zindagi" to listOf("ज़िंदगी"),
        "khushi" to listOf("खुशी"),
        "shanti" to listOf("शांति"),
        "shakti" to listOf("शक्ति"),
        "bhakti" to listOf("भक्ति"),
        "prem" to listOf("प्रेम"),
        "dil" to listOf("दिल"),
        "bazar" to listOf("बाज़ार"),
        "paisa" to listOf("पैसा"),
        "rupya" to listOf("रुपया"),
        "kitab" to listOf("किताब"),
        "rasta" to listOf("रास्ता"),
        "bhasha" to listOf("भाषा"),
        "samajh" to listOf("समझ"),
        "madad" to listOf("मदद"),
        "zaroori" to listOf("ज़रूरी"),
        "aasaan" to listOf("आसान"),
        "mushkil" to listOf("मुश्किल"),
        "achha" to listOf("अच्छा"),
        "bura" to listOf("बुरा"),
        "bada" to listOf("बड़ा"),
        "chhota" to listOf("छोटा"),
        "naya" to listOf("नया"),
        "purana" to listOf("पुराना")
    )

    private val hindiVowels = listOf(
        "rri" to Pair("ऋ", "ृ"),
        "ri" to Pair("ऋ", "ृ"),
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
        "gya" to "ज्ञ",
        "chh" to "छ",
        "ng" to "ं",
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
        "S" to "ष",
        "R" to "ड़",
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
        "h" to "ह",
        "q" to "क़",
        "z" to "ज़"
    )

    private val hindiValidConjuncts: Set<String> = setOf(
        "kk", "kr", "kl", "ky", "kn", "km", "kt", "kw", "ksh",
        "gr", "gl", "gy", "gn", "gd", "ghr",
        "cc", "cr", "cy",
        "jj", "jr", "jy", "jn",
        "tt", "tr", "tw", "ty", "tm", "tn", "tth",
        "dd", "dr", "dw", "dy", "dm", "dn", "dg", "db", "ddh",
        "nt", "nd", "nn", "nm", "ny", "nr", "nth", "ndh", "nc", "nj", "ns", "nk",
        "pp", "pt", "pr", "pl", "py", "pn", "ps",
        "bb", "bd", "br", "bl", "by", "bj",
        "mm", "mp", "mb", "mr", "ml", "my", "mn", "ms", "mh",
        "sk", "st", "sp", "sr", "sl", "sw", "sy", "sm", "sn", "sth",
        "ll", "ly", "lw",
        "vr", "vy",
        "hr", "hl", "hm", "hn", "hy", "hw",
        "shr", "shy", "bhr", "phr", "khr", "thr", "dhr"
    )

    private fun suggestHindiPhonetic(raw: String): List<String> {
        val lower = raw.lowercase()
        val normalized = normalizeInputForAvro(raw)
        val results = LinkedHashSet<String>()
        hindiDictionary[lower]?.let { results.addAll(it) }
        results.add(transliterateHindi(normalized))
        if (lower.length >= 2) {
            hindiDictionary.entries
                .asSequence()
                .filter { it.key.startsWith(lower) && it.key != lower }
                .take(6)
                .forEach { entry -> results.addAll(entry.value.take(1)) }
        }
        results.add(raw)
        return results.filter { it.isNotEmpty() }.take(10)
    }

    fun transliterateHindi(input: String): String {
        val text = normalizeInputForAvro(input)
        val sb = StringBuilder()
        var i = 0
        var prevConsKey: String? = null
        while (i < text.length) {
            val ch = text[i]
            when (ch) {
                '.' -> {
                    sb.append('।')
                    prevConsKey = null
                    i++
                    continue
                }
                '^' -> {
                    sb.append('ँ')
                    prevConsKey = null
                    i++
                    continue
                }
                'M' -> {
                    sb.append('ं')
                    prevConsKey = null
                    i++
                    continue
                }
            }
            if (ch in '0'..'9') {
                sb.append(('०'.code + (ch - '0')).toChar())
                prevConsKey = null
                i++
                continue
            }
            val cons = hindiConsonants.firstOrNull { (k, _) -> text.startsWith(k, i) }
                ?: hindiConsonants.firstOrNull { (k, _) ->
                    k.all { it.isLowerCase() } && text.startsWith(k, i, ignoreCase = true)
                }
            if (cons != null) {
                val curKey = cons.first
                val prevKey = prevConsKey
                if (prevKey != null && prevKey != "ng" && curKey != "ng") {
                    val pair = prevKey.lowercase() + curKey.lowercase()
                    if (pair in hindiValidConjuncts) {
                        sb.append('्')
                    }
                }
                sb.append(cons.second)
                prevConsKey = if (curKey == "ng") null else curKey
                i += curKey.length
                continue
            }
            val vow = hindiVowels.firstOrNull { (k, _) ->
                // Avoid turning "ri" inside "rishi"/"karishma" into matra when preceded by vowel/start if "r"+"i" is clearer after consonant
                if (k == "ri" && prevConsKey == null) false else text.startsWith(k, i)
            } ?: hindiVowels.firstOrNull { (k, _) ->
                k != "ri" && k.all { it.isLowerCase() } && text.startsWith(k, i, ignoreCase = true)
            }
            if (vow != null) {
                if (prevConsKey != null) {
                    sb.append(vow.second.second)
                } else {
                    sb.append(vow.second.first)
                }
                prevConsKey = null
                i += vow.first.length
                continue
            }
            sb.append(ch)
            prevConsKey = null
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
        "sya" to "しゃ", "syu" to "しゅ", "syo" to "しょ",
        "tya" to "ちゃ", "tyu" to "ちゅ", "tyo" to "ちょ",
        "dya" to "ぢゃ", "dyu" to "ぢゅ", "dyo" to "ぢょ",
        "jya" to "じゃ", "jyu" to "じゅ", "jyo" to "じょ",
        "she" to "しぇ", "che" to "ちぇ", "je" to "じぇ",
        "shi" to "し", "chi" to "ち", "tsu" to "つ", "fu" to "ふ",
        "ja" to "じゃ", "ju" to "じゅ", "jo" to "じょ",
        "fa" to "ふぁ", "fi" to "ふぃ", "fe" to "ふぇ", "fo" to "ふぉ",
        "wi" to "うぃ", "we" to "うぇ",
        "si" to "し", "ti" to "ち", "tu" to "つ", "hu" to "ふ",
        "zi" to "じ", "di" to "ぢ", "du" to "づ",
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
        "a" to "あ", "i" to "い", "u" to "う", "e" to "え", "o" to "お",
        "-" to "ー", "." to "。", "," to "、"
    )

    private val japaneseCommonWords: Map<String, String> = mapOf(
        "konnichiwa" to "こんにちは",
        "konbanwa" to "こんばんは",
        "arigatou" to "ありがとう",
        "arigato" to "ありがとう",
        "ohayou" to "おはよう",
        "ohayo" to "おはよう",
        "sayounara" to "さようなら",
        "sumimasen" to "すみません",
        "gomen" to "ごめん",
        "hai" to "はい",
        "iie" to "いいえ",
        "watashi" to "わたし",
        "anata" to "あなた",
        "genki" to "げんき",
        "nihongo" to "にほんご",
        "kawaii" to "かわいい",
        "sugoi" to "すごい",
        "onegaishimasu" to "おねがいします",
        "itadakimasu" to "いただきます"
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
