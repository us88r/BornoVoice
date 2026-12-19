package com.offlinevoice.core.keyboard

import kotlin.math.abs
import kotlin.math.min

/**
 * Active keyboard capitalization state used to dynamically transform suggestion casing
 * before displaying or inserting into any text field.
 */
enum class SuggestionCaseMode {
    LOWERCASE,
    TITLE_CASE,
    ALL_CAPS
}

/**
 * 100% offline text prediction, Trie-based universal prefix matching, next-word suggestion,
 * and spelling auto-correction engine supporting English, Bengali (Probhat / Avro),
 * numbers (phone numbers, dates), symbols, saved clipboard snippets, and learned dictionary entries.
 * Pure Kotlin (zero Android imports) for desktop reuse.
 */
data class PredictionCandidate(
    val text: String,
    val isAutoCorrection: Boolean = false,
    val isNextWord: Boolean = false
)

object TextPredictionEngine {

    private val englishCommonWords: List<String> = listOf(
        "the", "be", "to", "of", "and", "a", "in", "that", "have", "I",
        "it", "for", "not", "on", "with", "he", "as", "you", "do", "at",
        "this", "but", "his", "by", "from", "they", "we", "say", "her", "she",
        "or", "an", "will", "my", "one", "all", "would", "there", "their", "what",
        "so", "up", "out", "if", "about", "who", "get", "which", "go", "me",
        "when", "make", "can", "like", "time", "no", "just", "him", "know", "take",
        "people", "into", "year", "your", "good", "some", "could", "them", "see", "other",
        "than", "then", "now", "look", "only", "come", "its", "over", "think", "also",
        "back", "after", "use", "two", "how", "our", "work", "first", "well", "way",
        "even", "new", "want", "because", "any", "these", "give", "day", "most", "us",
        "hello", "hey", "hi", "thanks", "thank", "please", "sorry", "okay", "sure", "yes",
        "great", "awesome", "nice", "fine", "morning", "afternoon", "evening", "night", "today", "tomorrow",
        "yesterday", "week", "month", "meeting", "call", "message", "email", "phone", "number", "address",
        "home", "office", "school", "college", "university", "friend", "friends", "family", "mother", "father",
        "brother", "sister", "love", "miss", "happy", "birthday", "congratulations", "welcome", "goodbye", "bye",
        "where", "why", "here", "always", "never", "sometimes", "maybe", "probably", "actually", "really",
        "very", "much", "many", "more", "less", "little", "big", "small", "right", "left",
        "best", "better", "important", "ready", "busy", "free", "soon", "later", "wait", "waiting",
        "coming", "going", "doing", "working", "talking", "sending", "checking", "looking", "trying", "starting",
        "finished", "done", "send", "sent", "receive", "received", "check", "update", "updated", "share",
        "file", "photo", "video", "link", "document", "report", "project", "plan", "schedule",
        "keyboard", "voice", "offline", "translate", "translation", "language", "bangla", "bengali", "english", "dhaka",
        "bangladesh", "india", "water", "food", "coffee", "tea", "lunch", "dinner", "breakfast", "weather",
        "rain", "sunny", "money", "price", "market", "order", "delivery", "payment", "confirmed", "cancel",
        "question", "answer", "problem", "solution", "help", "support", "understand", "remember", "forget",
        "believe", "agree", "disagree", "different", "same", "together", "alone", "everyone", "someone", "nothing",
        "everything", "anything", "something", "before", "during", "without", "between", "through", "around", "against",
        "should", "might", "must", "need", "needs", "needed", "started", "called", "asked",
        "beautiful", "wonderful", "perfect", "amazing", "interesting", "exciting", "difficult", "easy", "quick", "fast",
        "slow", "early", "late", "open", "close", "closed", "start", "stop", "keep", "leave",
        "bring", "buy", "sell", "pay", "read", "write", "listen", "speak", "watch", "play"
    ).distinct()

    private val englishTypos: Map<String, String> = mapOf(
        "teh" to "the",
        "hte" to "the",
        "adn" to "and",
        "nad" to "and",
        "taht" to "that",
        "tahnk" to "thank",
        "thnak" to "thank",
        "thnaks" to "thanks",
        "thx" to "thanks",
        "pls" to "please",
        "plz" to "please",
        "plesae" to "please",
        "helo" to "hello",
        "hllo" to "hello",
        "wrold" to "world",
        "wrld" to "world",
        "recieve" to "receive",
        "recieved" to "received",
        "becuase" to "because",
        "beacuse" to "because",
        "bc" to "because",
        "tomorow" to "tomorrow",
        "tommorow" to "tomorrow",
        "tmrw" to "tomorrow",
        "mornign" to "morning",
        "moring" to "morning",
        "evning" to "evening",
        "nite" to "night",
        "msg" to "message",
        "mesage" to "message",
        "meetign" to "meeting",
        "freind" to "friend",
        "frend" to "friend",
        "langauge" to "language",
        "keybaord" to "keyboard",
        "im" to "I'm",
        "ive" to "I've",
        "id" to "I'd",
        "dont" to "don't",
        "cant" to "can't",
        "wont" to "won't",
        "didnt" to "didn't",
        "doesnt" to "doesn't",
        "isnt" to "isn't",
        "arent" to "aren't",
        "wasnt" to "wasn't",
        "werent" to "weren't",
        "havent" to "haven't",
        "hasnt" to "hasn't",
        "wouldnt" to "wouldn't",
        "couldnt" to "couldn't",
        "shouldnt" to "shouldn't",
        "youre" to "you're",
        "theyre" to "they're",
        "thats" to "that's",
        "whats" to "what's",
        "lets" to "let's",
        "ok" to "okay",
        "u" to "you",
        "ur" to "your",
        "r" to "are",
        "definately" to "definitely",
        "seperate" to "separate",
        "occured" to "occurred",
        "untill" to "until",
        "wierd" to "weird",
        "acheive" to "achieve",
        "beleive" to "believe",
        "calender" to "calendar",
        "diffrent" to "different",
        "adress" to "address",
        "buisness" to "business",
        "goverment" to "government",
        "importnat" to "important",
        "intersting" to "interesting",
        "probabaly" to "probably",
        "realy" to "really",
        "sory" to "sorry",
        "welcom" to "welcome"
    )

    private val englishBigrams: Map<String, List<String>> = mapOf(
        "i" to listOf("am", "will", "have", "think"),
        "i'm" to listOf("good", "on", "coming", "working"),
        "you" to listOf("are", "can", "will", "have"),
        "we" to listOf("are", "can", "will", "need"),
        "they" to listOf("are", "will", "have", "were"),
        "he" to listOf("is", "was", "will", "has"),
        "she" to listOf("is", "was", "will", "has"),
        "it" to listOf("is", "was", "will", "works"),
        "how" to listOf("are", "is", "much", "about"),
        "are" to listOf("you", "we", "they", "ready"),
        "what" to listOf("is", "are", "time", "about"),
        "where" to listOf("are", "is", "can", "did"),
        "when" to listOf("will", "are", "is", "can"),
        "good" to listOf("morning", "night", "evening", "luck"),
        "thank" to listOf("you", "so", "god", "everyone"),
        "thanks" to listOf("a", "so", "for", "again"),
        "please" to listOf("send", "check", "let", "call"),
        "let" to listOf("me", "us", "you", "them"),
        "see" to listOf("you", "the", "if", "what"),
        "talk" to listOf("to", "soon", "later", "about"),
        "call" to listOf("me", "you", "back", "later"),
        "send" to listOf("me", "the", "it", "you"),
        "on" to listOf("my", "the", "time", "your"),
        "my" to listOf("way", "friend", "home", "phone"),
        "in" to listOf("the", "a", "my", "dhaka"),
        "at" to listOf("the", "home", "office", "night"),
        "for" to listOf("the", "you", "me", "today"),
        "to" to listOf("the", "be", "see", "do"),
        "happy" to listOf("birthday", "new", "to", "for"),
        "have" to listOf("a", "to", "you", "been"),
        "will" to listOf("be", "do", "send", "call"),
        "can" to listOf("you", "we", "i", "be"),
        "could" to listOf("you", "we", "be", "not"),
        "would" to listOf("you", "like", "be", "love"),
        "do" to listOf("you", "not", "it", "this"),
        "did" to listOf("you", "not", "it", "that"),
        "no" to listOf("problem", "worries", "way", "thanks"),
        "of" to listOf("course", "the", "my", "all"),
        "as" to listOf("soon", "well", "possible", "a"),
        "soon" to listOf("as", "possible", "today", "tomorrow")
    )

    private val banglaCommonWords: List<String> = listOf(
        "আমি", "তুমি", "আপনি", "আমরা", "তোমরা", "আপনারা", "সে", "তিনি", "তারা", "ওরা",
        "আমার", "তোমার", "আপনার", "আমাদের", "তাদের", "এই", "সেই", "ওই", "এটা", "সেটা",
        "কেমন", "আছেন", "আছো", "আছি", "ভালো", "খুব", "অনেক", "একটু", "সবাই", "সবকিছু",
        "ধন্যবাদ", "স্বাগতম", "দুঃখিত", "ক্ষমা", "দয়া", "করে", "প্লিজ", "হ্যাঁ", "না", "ঠিক",
        "আসসালামু", "আলাইকুম", "ওয়ালাইকুম", "সালাম", "নমস্কার", "শুভ", "সকাল", "দুপুর", "বিকাল", "সন্ধ্যা",
        "রাত", "রাত্রি", "জন্মদিন", "নববর্ষ", "ঈদ", "মোবারক", "শুভেচ্ছা", "অভিনন্দন", "ভালোবাসা", "ভালোবাসি",
        "আজ", "আজকে", "কাল", "আগামীকাল", "গতকাল", "এখন", "পরে", "আগে", "সর্বদা", "সবসময়",
        "কোথায়", "কখন", "কেন", "কিভাবে", "কী", "কি", "কে", "কার", "কাকে", "কত",
        "বাংলা", "বাংলাদেশ", "ঢাকা", "চট্টগ্রাম", "সিলেট", "রাজশাহী", "খুলনা", "বরিশাল", "রংপুর", "ময়মনসিংহ",
        "বাসা", "বাসায়", "বাড়ি", "অফিস", "অফিসে", "স্কুল", "কলেজ", "বিশ্ববিদ্যালয়", "বাজার", "হাসপাতাল",
        "কাজ", "কাজে", "সময়", "দিন", "মাস", "বছর", "সপ্তাহ", "ঘণ্টা", "মিনিট", "মিটিং",
        "ফোন", "কল", "মেসেজ", "ইমেইল", "ছবি", "ভিডিও", "ফাইল", "লিংক", "ঠিকানা", "নম্বর",
        "বন্ধু", "পরিবার", "মা", "বাবা", "ভাই", "বোন", "ছেলে", "মেয়ে", "মানুষ", "লোক",
        "কথা", "বলো", "বলুন", "বলেছি", "বলি", "শুনুন", "দেখুন", "দেখা", "পাঠিয়ে", "পাঠান",
        "নিন", "আসুন", "যান", "যাচ্ছি", "আসছি", "করছি", "করব", "যাব", "আসব",
        "হবে", "হয়েছে", "হয়", "হয়নি", "ছিল", "থাকবে", "থাকবেন", "পারি", "পারব", "পারেন",
        "চাই", "দরকার", "প্রয়োজন", "সমস্যা", "সমাধান", "সাহায্য", "খবর", "তথ্য", "প্রশ্ন", "উত্তর",
        "সুন্দর", "চমৎকার", "দারুণ", "অসাধারণ", "সহজ", "কঠিন", "নতুন", "পুরাতন", "বড়", "ছোট",
        "টাকা", "দাম", "অর্ডার", "ডেলিভারি", "পেমেন্ট", "খাবার", "পানি", "চা", "কফি", "বৃষ্টি",
        "ভয়েস", "কীবোর্ড", "অনুবাদ", "ভাষা", "লিখুন", "পড়ুন", "শুরু", "শেষ", "বন্ধ", "খোলা",
        "অবশ্যই", "নিশ্চয়ই", "সম্ভবত", "আসলে", "তাই", "কিন্তু", "তবে", "এবং", "অথবা", "যদি",
        "কারণ", "জন্য", "সাথে", "থেকে", "পর্যন্ত", "মধ্যে", "উপরে", "নিচে", "কাছে", "দূরে"
    ).distinct()

    private val banglaTypos: Map<String, String> = mapOf(
        "আসসালাম" to "আসসালামু",
        "ভাল" to "ভালো",
        "কোথায" to "কোথায়",
        "ধন্যবদ" to "ধন্যবাদ",
        "বাংলাদশ" to "বাংলাদেশ",
        "কেমণ" to "কেমন",
        "আছন" to "আছেন",
        "আগামিকাল" to "আগামীকাল",
        "দয়া" to "দয়া",
        "সময়" to "সময়",
        "নিশ্চয়" to "নিশ্চয়ই"
    )

    private val banglaBigrams: Map<String, List<String>> = mapOf(
        "আমি" to listOf("ভালো", "এখন", "আজকে", "যাব"),
        "আপনি" to listOf("কেমন", "কোথায়", "কি", "ভালো"),
        "তুমি" to listOf("কেমন", "কোথায়", "কি", "এখন"),
        "আমরা" to listOf("সবাই", "এখন", "আজকে", "একসাথে"),
        "কেমন" to listOf("আছেন", "আছো", "হলো", "লাগছে"),
        "ভালো" to listOf("আছি", "আছেন", "থাকবেন", "লাগছে"),
        "শুভ" to listOf("সকাল", "রাত্রি", "সন্ধ্যা", "জন্মদিন"),
        "আসসালামু" to listOf("আলাইকুম"),
        "ওয়ালাইকুম" to listOf("আসসালাম", "সালাম"),
        "অনেক" to listOf("ধন্যবাদ", "ভালো", "সুন্দর", "সময়"),
        "খুব" to listOf("ভালো", "সুন্দর", "দারুণ", "দরকার"),
        "দয়া" to listOf("করে"),
        "করে" to listOf("পাঠান", "দিন", "বলুন", "দেখুন"),
        "পাঠিয়ে" to listOf("দিন", "দিয়েছি", "দাও"),
        "ঠিক" to listOf("আছে", "বলেছেন", "সময়ে"),
        "কোনো" to listOf("সমস্যা", "কথা", "খবর"),
        "আজকে" to listOf("আমার", "অফিসে", "মিটিং", "বৃষ্টি"),
        "আগামীকাল" to listOf("সকালে", "দেখা", "অফিসে", "মিটিং"),
        "দেখা" to listOf("হবে", "করব", "করে"),
        "ঈদ" to listOf("মোবারক"),
        "আমার" to listOf("বাসায়", "অফিসে", "ফোন", "নাম")
    )

    private val defaultEnglishStarters = listOf("I", "the", "hello", "thanks")
    private val defaultBanglaStarters = listOf("আমি", "আপনি", "কেমন", "ধন্যবাদ")

    // Pre-built static Tries for built-in English & Bengali lexicons (fast O(prefix) lookup)
    private val englishLexiconTrie: PrefixTrie = PrefixTrie().apply {
        val total = englishCommonWords.size
        englishCommonWords.forEachIndexed { index, word ->
            insert(word = word, weight = (total - index).coerceAtLeast(1), isUserSaved = false)
        }
    }

    private val banglaLexiconTrie: PrefixTrie = PrefixTrie().apply {
        val total = banglaCommonWords.size
        banglaCommonWords.forEachIndexed { index, word ->
            insert(word = word, weight = (total - index).coerceAtLeast(1), isUserSaved = false)
        }
    }

    // Cached universal user Trie (rebuilt automatically whenever customDictionary or savedSnippets change)
    @Volatile
    private var cachedDictRef: Map<String, Int>? = null
    @Volatile
    private var cachedSnippetsRef: List<String>? = null
    @Volatile
    private var cachedUserTrie: PrefixTrie = PrefixTrie()

    private fun getOrBuildUserTrie(
        customDictionary: Map<String, Int>,
        savedSnippets: List<String>
    ): PrefixTrie {
        if (customDictionary === cachedDictRef && savedSnippets === cachedSnippetsRef) {
            return cachedUserTrie
        }
        val trie = PrefixTrie()
        for ((word, freq) in customDictionary) {
            trie.insert(word = word, weight = freq.coerceAtLeast(1) + 1000, isUserSaved = true)
        }
        savedSnippets.forEachIndexed { idx, snippet ->
            val clean = snippet.trim()
            if (clean.length in 2..64 && !clean.contains('\n')) {
                trie.insert(word = clean, weight = (500 - idx).coerceAtLeast(10), isUserSaved = true)
            }
        }
        cachedDictRef = customDictionary
        cachedSnippetsRef = savedSnippets
        cachedUserTrie = trie
        return trie
    }

    /**
     * Dynamically transforms [word] to match the active keyboard [caseMode] while leaving
     * numbers, symbols, and non-cased scripts (Bengali, Arabic, Hindi, Japanese) untouched.
     */
    fun applyDynamicCase(word: String, caseMode: SuggestionCaseMode): String {
        if (word.isEmpty()) return word
        val hasCasedLetter = word.any { ch ->
            ch.isLetter() && (ch.isLowerCase() || ch.isUpperCase())
        }
        if (!hasCasedLetter) return word

        return when (caseMode) {
            SuggestionCaseMode.ALL_CAPS -> word.uppercase()
            SuggestionCaseMode.LOWERCASE -> word.lowercase()
            SuggestionCaseMode.TITLE_CASE -> {
                val lower = word.lowercase()
                val firstLetterIdx = lower.indexOfFirst { it.isLetter() }
                if (firstLetterIdx < 0) {
                    lower
                } else {
                    val sb = StringBuilder(lower)
                    val ch = sb[firstLetterIdx]
                    sb.replace(firstLetterIdx, firstLetterIdx + 1, ch.titlecase())
                    sb.toString()
                }
            }
        }
    }

    /**
     * Generates up to [maxResults] real-time candidates using Universal Prefix Trie matching:
     * - Triggers for ANY character typed: letters A-Z, digits 0-9 (phone numbers, dates),
     *   symbols (+, @, #, /, -), and Bengali characters.
     * - Searches learned user dictionary + saved clipboard items + built-in lexicons.
     * - Dynamically applies [caseMode] when provided so suggestions match Lowercase, Title Case,
     *   or ALL CAPS keyboard states seamlessly.
     */
    fun predict(
        currentWord: String,
        previousWord: String,
        language: KeyboardLanguageId,
        customDictionary: Map<String, Int> = emptyMap(),
        blockedWords: Set<String> = emptySet(),
        savedSnippets: List<String> = emptyList(),
        caseMode: SuggestionCaseMode? = null,
        maxResults: Int = 4
    ): List<PredictionCandidate> {
        val isBangla = language == KeyboardLanguageId.BN_PROBHAT || language == KeyboardLanguageId.BN_AVRO
        val cleanCurrent = currentWord.trim()
        val cleanPrev = previousWord.trim()

        if (cleanCurrent.isEmpty()) {
            return predictNextWords(
                previousWord = cleanPrev,
                isBangla = isBangla,
                customDictionary = customDictionary,
                blockedWords = blockedWords,
                caseMode = caseMode,
                maxResults = maxResults
            )
        }

        val userTrie = getOrBuildUserTrie(customDictionary, savedSnippets)

        // Phonetic Bangla (Avro): show raw English text first (e.g. `Ami`), followed by the primary
        // auto-commit Bengali word highlighted (`আমি`), alternate Bengali spellings, and completions.
        if (language == KeyboardLanguageId.BN_AVRO && cleanCurrent.all { it in 'A'..'Z' || it in 'a'..'z' || it == '^' }) {
            val phonetic = PhoneticEngine.suggest(cleanCurrent, KeyboardLanguageId.BN_AVRO)
            val banglaPhonetic = phonetic.filterNot { it.equals(cleanCurrent, ignoreCase = true) }
            val primaryBangla = banglaPhonetic.firstOrNull().orEmpty()
            val results = LinkedHashMap<String, PredictionCandidate>()

            // 1. Raw English text as the first option (Gboard style: Ami | আমি | অমি | ...)
            results.putIfAbsent(cleanCurrent, PredictionCandidate(text = cleanCurrent))

            // 2. Primary Bengali auto-commit word highlighted second
            var primaryAdded = false
            for (word in banglaPhonetic) {
                if (!isBlocked(word, blockedWords)) {
                    val markPrimary = !primaryAdded
                    results.putIfAbsent(
                        word,
                        PredictionCandidate(text = word, isAutoCorrection = markPrimary)
                    )
                    primaryAdded = true
                }
            }

            // 3. User-saved Latin/code entries matching prefix
            for (entry in userTrie.searchPrefix(cleanCurrent, limit = maxResults) { isBlocked(it, blockedWords) }) {
                val styled = styleForMode(entry.word, caseMode, fallbackCase = false, query = cleanCurrent)
                results.putIfAbsent(styled, PredictionCandidate(text = styled))
            }

            // 4. Bengali lexicon/user completions & fuzzy suggestions
            if (primaryBangla.isNotEmpty()) {
                val banglaCompletions = findPrefixAndFuzzy(
                    query = primaryBangla,
                    previousWord = cleanPrev,
                    lexicon = banglaCommonWords,
                    lexiconTrie = banglaLexiconTrie,
                    userTrie = userTrie,
                    typos = banglaTypos,
                    blockedWords = blockedWords,
                    isBangla = true,
                    caseMode = caseMode,
                    limit = maxResults
                )
                for (cand in banglaCompletions) {
                    results.putIfAbsent(cand.text, cand)
                }
            }
            return results.values.take(maxResults)
        }

        // Other phonetic modes (Hindi / Japanese) when typing pure ASCII letters
        if (language.isPhonetic && cleanCurrent.all { it.isLetter() && it.code < 128 }) {
            val results = LinkedHashMap<String, PredictionCandidate>()
            for (entry in userTrie.searchPrefix(cleanCurrent, limit = maxResults) { isBlocked(it, blockedWords) }) {
                val styled = styleForMode(entry.word, caseMode, fallbackCase = false, query = cleanCurrent)
                results.putIfAbsent(styled, PredictionCandidate(text = styled))
            }
            PhoneticEngine.suggest(cleanCurrent, language)
                .filterNot { isBlocked(it, blockedWords) }
                .forEach { results.putIfAbsent(it, PredictionCandidate(text = it)) }
            return results.values.take(maxResults)
        }

        val containsBengali = cleanCurrent.any { it in '\u0980'..'\u09FF' }
        val useBangla = isBangla || containsBengali
        val lexicon = if (useBangla) banglaCommonWords else englishCommonWords
        val lexiconTrie = if (useBangla) banglaLexiconTrie else englishLexiconTrie
        val typos = if (useBangla) banglaTypos else englishTypos

        return findPrefixAndFuzzy(
            query = cleanCurrent,
            previousWord = cleanPrev,
            lexicon = lexicon,
            lexiconTrie = lexiconTrie,
            userTrie = userTrie,
            typos = typos,
            blockedWords = blockedWords,
            isBangla = useBangla,
            caseMode = caseMode,
            limit = maxResults
        )
    }

    private fun isBlocked(word: String, blockedWords: Set<String>): Boolean {
        if (blockedWords.isEmpty()) return false
        val key = if (word.all { it.code < 128 }) word.lowercase() else word
        return key in blockedWords || word in blockedWords
    }

    private fun styleForMode(
        word: String,
        caseMode: SuggestionCaseMode?,
        fallbackCase: Boolean,
        query: String
    ): String {
        if (caseMode != null) {
            return applyDynamicCase(word, caseMode)
        }
        if (!fallbackCase) return word
        val preserveCapital = query.isNotEmpty() && query[0].isUpperCase()
        val preserveAllCaps = query.length >= 2 && query.any { it.isLetter() } && query.all { !it.isLetter() || it.isUpperCase() }
        return when {
            preserveAllCaps -> word.uppercase()
            preserveCapital -> applyDynamicCase(word, SuggestionCaseMode.TITLE_CASE)
            else -> word
        }
    }

    private fun predictNextWords(
        previousWord: String,
        isBangla: Boolean,
        customDictionary: Map<String, Int>,
        blockedWords: Set<String>,
        caseMode: SuggestionCaseMode?,
        maxResults: Int
    ): List<PredictionCandidate> {
        val results = LinkedHashMap<String, PredictionCandidate>()
        val prevContainsBengali = previousWord.any { it in '\u0980'..'\u09FF' }
        val useBangla = isBangla || prevContainsBengali

        if (previousWord.isNotEmpty()) {
            val key = if (useBangla) previousWord else previousWord.lowercase()
            val bigramMap = if (useBangla) banglaBigrams else englishBigrams
            bigramMap[key]?.forEach { next ->
                if (!isBlocked(next, blockedWords)) {
                    val styled = if (caseMode != null) applyDynamicCase(next, caseMode) else next
                    results.putIfAbsent(styled, PredictionCandidate(text = styled, isNextWord = true))
                }
            }
        }

        // Fill remaining slots with top custom-learned words matching the script
        val learnedMatches = customDictionary.entries
            .asSequence()
            .filter { (word, _) ->
                if (useBangla) word.any { it in '\u0980'..'\u09FF' }
                else word.all { it.code < 128 }
            }
            .sortedByDescending { it.value }
            .map { it.key }
            .filterNot { it.equals(previousWord, ignoreCase = !useBangla) || isBlocked(it, blockedWords) }
            .take(maxResults)

        for (word in learnedMatches) {
            if (results.size >= maxResults) break
            val styled = if (caseMode != null) applyDynamicCase(word, caseMode) else word
            results.putIfAbsent(styled, PredictionCandidate(text = styled, isNextWord = true))
        }

        // Fallback to high-frequency language starters
        val starters = if (useBangla) defaultBanglaStarters else defaultEnglishStarters
        for (starter in starters) {
            if (results.size >= maxResults) break
            if (!isBlocked(starter, blockedWords)) {
                val styled = if (caseMode != null) applyDynamicCase(starter, caseMode) else starter
                results.putIfAbsent(styled, PredictionCandidate(text = styled, isNextWord = true))
            }
        }

        return results.values.take(maxResults)
    }

    private fun findPrefixAndFuzzy(
        query: String,
        previousWord: String,
        lexicon: List<String>,
        lexiconTrie: PrefixTrie,
        userTrie: PrefixTrie,
        typos: Map<String, String>,
        blockedWords: Set<String>,
        isBangla: Boolean,
        caseMode: SuggestionCaseMode?,
        limit: Int
    ): List<PredictionCandidate> {
        val qNorm = if (isBangla) query else query.lowercase()
        val ordered = LinkedHashMap<String, PredictionCandidate>()

        fun putCandidate(word: String, isAutoCorrection: Boolean = false, isNextWord: Boolean = false) {
            if (isBlocked(word, blockedWords)) return
            val styled = styleForMode(word, caseMode, fallbackCase = !isBangla, query = query)
            ordered.putIfAbsent(
                styled,
                PredictionCandidate(
                    text = styled,
                    isAutoCorrection = isAutoCorrection,
                    isNextWord = isNextWord
                )
            )
        }

        // 1. Direct typo auto-correction (highest priority)
        typos[qNorm]?.let { fixed ->
            putCandidate(fixed, isAutoCorrection = true)
        }

        // 2. Universal User Trie prefix matches (phone numbers, dates, symbols, learned words, saved snippets)
        val userMatches = userTrie.searchPrefix(query, limit = limit + 2) { isBlocked(it, blockedWords) }
        for (entry in userMatches) {
            putCandidate(entry.word)
        }

        // 3. Built-in Lexicon Trie prefix matches (fast O(prefix) lookup)
        if (ordered.size < limit) {
            val lexMatches = lexiconTrie.searchPrefix(query, limit = limit + 2) { isBlocked(it, blockedWords) }
            for (entry in lexMatches) {
                putCandidate(entry.word)
            }
        }

        // Also search the opposite built-in Trie if query is pure Latin while in Bangla mode (or vice-versa)
        if (ordered.size < limit) {
            val secondaryTrie = if (isBangla) englishLexiconTrie else banglaLexiconTrie
            val secondaryMatches = secondaryTrie.searchPrefix(query, limit = limit) { isBlocked(it, blockedWords) }
            for (entry in secondaryMatches) {
                putCandidate(entry.word)
            }
        }

        // 4. Fuzzy spelling auto-correction (Levenshtein distance <= 2) when query has >= 3 letters
        if (ordered.size < limit && qNorm.length >= 3 && qNorm.any { it.isLetter() }) {
            val maxDist = if (qNorm.length <= 4) 1 else 2
            val fuzzy = lexicon
                .asSequence()
                .filterNot { isBlocked(it, blockedWords) }
                .filter { abs(it.length - qNorm.length) <= maxDist }
                .map { word ->
                    val wNorm = if (isBangla) word else word.lowercase()
                    word to editDistance(qNorm, wNorm)
                }
                .filter { (_, dist) -> dist in 1..maxDist }
                .sortedBy { it.second }
                .take(limit)

            for ((word, _) in fuzzy) {
                if (ordered.size >= limit) break
                putCandidate(word, isAutoCorrection = true)
            }
        }

        // 5. Fill any remaining open slots with relevant next-word predictions so the bar stays helpful
        if (ordered.size < limit && previousWord.isNotEmpty()) {
            val prevKey = if (isBangla) previousWord else previousWord.lowercase()
            val bigramMap = if (isBangla) banglaBigrams else englishBigrams
            bigramMap[prevKey]?.forEach { next ->
                if (ordered.size < limit) {
                    putCandidate(next, isNextWord = true)
                }
            }
        }

        return ordered.values.take(limit)
    }

    private fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            System.arraycopy(curr, 0, prev, 0, curr.size)
        }
        return prev[b.length]
    }
}
