package com.offlinevoice.core.keyboard

enum class EmojiCategory(val label: String, val tabIcon: String) {
    RECENT("Recent", "🕒"),
    SMILEYS("Smileys", "😊"),
    PEOPLE("People", "👋"),
    ANIMALS("Nature", "🌿"),
    FOOD("Food", "🍕"),
    TRAVEL("Travel", "✈️"),
    ACTIVITIES("Objects", "⚽"),
    SYMBOLS("Flags", "🇧🇩"),
    MATH_KAOMOJI("Math & Kaomoji", "৳±")
}

enum class EmojiSkinTone(val label: String, val modifier: String, val preview: String) {
    DEFAULT("Default", "", "👋"),
    LIGHT("Light", "\uD83C\uDFFB", "👋🏻"),
    MEDIUM_LIGHT("Med-Light", "\uD83C\uDFFC", "👋🏼"),
    MEDIUM("Medium", "\uD83C\uDFFD", "👋🏽"),
    MEDIUM_DARK("Med-Dark", "\uD83C\uDFFE", "👋🏾"),
    DARK("Dark", "\uD83C\uDFFF", "👋🏿");

    companion object {
        fun fromNameOrDefault(name: String?): EmojiSkinTone =
            entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

data class EmojiEntry(
    val glyph: String,
    val keywords: String,
    val category: EmojiCategory,
    val supportsSkinTone: Boolean = false
) {
    fun render(tone: EmojiSkinTone): String {
        if (!supportsSkinTone || tone == EmojiSkinTone.DEFAULT) return glyph
        return glyph + tone.modifier
    }
}

/**
 * Categorized Unicode Emoji, Math/Currency, and Kaomoji catalog with fast offline search.
 */
object EmojiCatalog {

    val allEntries: List<EmojiEntry> by lazy {
        smileys + people + animals + food + travel + activities + symbols + mathAndKaomoji
    }

    fun byCategory(category: EmojiCategory, recents: List<String>): List<EmojiEntry> {
        if (category == EmojiCategory.RECENT) {
            if (recents.isEmpty()) {
                return smileys.take(18)
            }
            return recents.map { glyph ->
                allEntries.firstOrNull { it.glyph == glyph }
                    ?: EmojiEntry(glyph, "recent", EmojiCategory.RECENT)
            }
        }
        return allEntries.filter { it.category == category }
    }

    fun search(query: String): List<EmojiEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return allEntries.filter { entry ->
            entry.keywords.contains(q) || entry.glyph.contains(q)
        }
    }

    private fun e(glyph: String, kw: String, cat: EmojiCategory, tone: Boolean = false) =
        EmojiEntry(glyph, kw, cat, tone)

    private val smileys = listOf(
        e("😀", "grin smile happy", EmojiCategory.SMILEYS),
        e("😃", "smiley happy joy", EmojiCategory.SMILEYS),
        e("😄", "smile laugh happy", EmojiCategory.SMILEYS),
        e("😁", "grin beam teeth", EmojiCategory.SMILEYS),
        e("😆", "laugh haha lol", EmojiCategory.SMILEYS),
        e("😅", "sweat smile relief", EmojiCategory.SMILEYS),
        e("🤣", "rofl laugh lol funny", EmojiCategory.SMILEYS),
        e("😂", "joy tears laugh lol", EmojiCategory.SMILEYS),
        e("🙂", "slightly smile", EmojiCategory.SMILEYS),
        e("🙃", "upside down silly", EmojiCategory.SMILEYS),
        e("😉", "wink flirt", EmojiCategory.SMILEYS),
        e("😊", "blush smile warm", EmojiCategory.SMILEYS),
        e("😇", "angel halo innocent", EmojiCategory.SMILEYS),
        e("🥰", "love hearts adore", EmojiCategory.SMILEYS),
        e("😍", "heart eyes love", EmojiCategory.SMILEYS),
        e("🤩", "star struck wow", EmojiCategory.SMILEYS),
        e("😘", "kiss love", EmojiCategory.SMILEYS),
        e("😗", "kissing", EmojiCategory.SMILEYS),
        e("😋", "yummy delicious food", EmojiCategory.SMILEYS),
        e("😛", "tongue playful", EmojiCategory.SMILEYS),
        e("😜", "wink tongue crazy", EmojiCategory.SMILEYS),
        e("🤪", "zany goofy", EmojiCategory.SMILEYS),
        e("🤗", "hug warm", EmojiCategory.SMILEYS),
        e("🤭", "oops giggle", EmojiCategory.SMILEYS),
        e("🤫", "shush quiet secret", EmojiCategory.SMILEYS),
        e("🤔", "thinking hmm wonder", EmojiCategory.SMILEYS),
        e("🤐", "zipper quiet", EmojiCategory.SMILEYS),
        e("🤨", "raised eyebrow doubt", EmojiCategory.SMILEYS),
        e("😐", "neutral meh", EmojiCategory.SMILEYS),
        e("😑", "expressionless", EmojiCategory.SMILEYS),
        e("😶", "no mouth silent", EmojiCategory.SMILEYS),
        e("😏", "smirk smug", EmojiCategory.SMILEYS),
        e("😒", "unamused annoyed", EmojiCategory.SMILEYS),
        e("🙄", "eye roll", EmojiCategory.SMILEYS),
        e("😬", "grimace awkward", EmojiCategory.SMILEYS),
        e("😌", "relieved calm", EmojiCategory.SMILEYS),
        e("😔", "pensive sad", EmojiCategory.SMILEYS),
        e("😪", "sleepy tired", EmojiCategory.SMILEYS),
        e("😴", "sleeping zzz", EmojiCategory.SMILEYS),
        e("😷", "mask sick", EmojiCategory.SMILEYS),
        e("🤒", "fever sick", EmojiCategory.SMILEYS),
        e("🤕", "bandage hurt", EmojiCategory.SMILEYS),
        e("🥵", "hot heat", EmojiCategory.SMILEYS),
        e("🥶", "cold freezing", EmojiCategory.SMILEYS),
        e("🥳", "party celebrate birthday", EmojiCategory.SMILEYS),
        e("😎", "cool sunglasses", EmojiCategory.SMILEYS),
        e("🤓", "nerd geek glasses", EmojiCategory.SMILEYS),
        e("🧐", "monocle inspect", EmojiCategory.SMILEYS),
        e("😕", "confused", EmojiCategory.SMILEYS),
        e("😟", "worried", EmojiCategory.SMILEYS),
        e("😮", "surprised open mouth", EmojiCategory.SMILEYS),
        e("😲", "astonished shocked", EmojiCategory.SMILEYS),
        e("😳", "flushed shy", EmojiCategory.SMILEYS),
        e("🥺", "pleading puppy eyes", EmojiCategory.SMILEYS),
        e("😢", "cry tear sad", EmojiCategory.SMILEYS),
        e("😭", "sob cry loud", EmojiCategory.SMILEYS),
        e("😱", "scream fear omg", EmojiCategory.SMILEYS),
        e("😤", "triumph steam", EmojiCategory.SMILEYS),
        e("😡", "angry mad rage", EmojiCategory.SMILEYS),
        e("🤬", "cursing furious", EmojiCategory.SMILEYS),
        e("🤯", "mind blown", EmojiCategory.SMILEYS),
        e("💀", "skull dead", EmojiCategory.SMILEYS),
        e("❤️", "red heart love", EmojiCategory.SMILEYS),
        e("🧡", "orange heart", EmojiCategory.SMILEYS),
        e("💛", "yellow heart", EmojiCategory.SMILEYS),
        e("💚", "green heart", EmojiCategory.SMILEYS),
        e("💙", "blue heart", EmojiCategory.SMILEYS),
        e("💜", "purple heart", EmojiCategory.SMILEYS),
        e("🖤", "black heart", EmojiCategory.SMILEYS),
        e("🤍", "white heart", EmojiCategory.SMILEYS),
        e("💔", "broken heart", EmojiCategory.SMILEYS),
        e("💯", "100 perfect score", EmojiCategory.SMILEYS),
        e("🔥", "fire hot lit", EmojiCategory.SMILEYS),
        e("✨", "sparkles magic shiny", EmojiCategory.SMILEYS)
    )

    private val people = listOf(
        e("👋", "wave hello hi bye", EmojiCategory.PEOPLE, tone = true),
        e("🤚", "raised back hand", EmojiCategory.PEOPLE, tone = true),
        e("✋", "hand stop high five", EmojiCategory.PEOPLE, tone = true),
        e("👌", "ok fine perfect", EmojiCategory.PEOPLE, tone = true),
        e("🤌", "pinched fingers", EmojiCategory.PEOPLE, tone = true),
        e("✌️", "peace victory", EmojiCategory.PEOPLE, tone = true),
        e("🤞", "crossed fingers luck", EmojiCategory.PEOPLE, tone = true),
        e("🤟", "love you gesture", EmojiCategory.PEOPLE, tone = true),
        e("🤘", "rock metal", EmojiCategory.PEOPLE, tone = true),
        e("🤙", "call me shaka", EmojiCategory.PEOPLE, tone = true),
        e("👈", "point left", EmojiCategory.PEOPLE, tone = true),
        e("👉", "point right", EmojiCategory.PEOPLE, tone = true),
        e("👆", "point up", EmojiCategory.PEOPLE, tone = true),
        e("👇", "point down", EmojiCategory.PEOPLE, tone = true),
        e("👍", "thumbs up yes good like", EmojiCategory.PEOPLE, tone = true),
        e("👎", "thumbs down no bad", EmojiCategory.PEOPLE, tone = true),
        e("✊", "fist power", EmojiCategory.PEOPLE, tone = true),
        e("👊", "punch fist bump", EmojiCategory.PEOPLE, tone = true),
        e("👏", "clap applause bravo", EmojiCategory.PEOPLE, tone = true),
        e("🙌", "raising hands hooray", EmojiCategory.PEOPLE, tone = true),
        e("🫶", "heart hands love", EmojiCategory.PEOPLE, tone = true),
        e("👐", "open hands", EmojiCategory.PEOPLE, tone = true),
        e("🤲", "palms up dua pray", EmojiCategory.PEOPLE, tone = true),
        e("🤝", "handshake deal agree", EmojiCategory.PEOPLE),
        e("🙏", "pray thanks please namaste", EmojiCategory.PEOPLE, tone = true),
        e("💪", "muscle strong flex", EmojiCategory.PEOPLE, tone = true),
        e("✍️", "writing pen", EmojiCategory.PEOPLE, tone = true),
        e("🤳", "selfie phone", EmojiCategory.PEOPLE, tone = true),
        e("👀", "eyes look see", EmojiCategory.PEOPLE),
        e("🧠", "brain smart mind", EmojiCategory.PEOPLE),
        e("👶", "baby", EmojiCategory.PEOPLE, tone = true),
        e("👦", "boy", EmojiCategory.PEOPLE, tone = true),
        e("👧", "girl", EmojiCategory.PEOPLE, tone = true),
        e("👨", "man", EmojiCategory.PEOPLE, tone = true),
        e("👩", "woman", EmojiCategory.PEOPLE, tone = true),
        e("👴", "older man", EmojiCategory.PEOPLE, tone = true),
        e("👵", "older woman", EmojiCategory.PEOPLE, tone = true),
        e("🧑‍💻", "developer coder laptop", EmojiCategory.PEOPLE),
        e("👨‍⚕️", "doctor health", EmojiCategory.PEOPLE),
        e("👩‍🏫", "teacher", EmojiCategory.PEOPLE),
        e("🏃", "running exercise", EmojiCategory.PEOPLE, tone = true),
        e("💃", "dance", EmojiCategory.PEOPLE, tone = true)
    )

    private val animals = listOf(
        e("🐶", "dog puppy pet", EmojiCategory.ANIMALS),
        e("🐱", "cat kitty pet", EmojiCategory.ANIMALS),
        e("🐭", "mouse", EmojiCategory.ANIMALS),
        e("🐰", "rabbit bunny", EmojiCategory.ANIMALS),
        e("🦊", "fox", EmojiCategory.ANIMALS),
        e("🐻", "bear", EmojiCategory.ANIMALS),
        e("🐼", "panda", EmojiCategory.ANIMALS),
        e("🐯", "tiger bengal", EmojiCategory.ANIMALS),
        e("🦁", "lion", EmojiCategory.ANIMALS),
        e("🐮", "cow", EmojiCategory.ANIMALS),
        e("🐵", "monkey", EmojiCategory.ANIMALS),
        e("🐔", "chicken", EmojiCategory.ANIMALS),
        e("🐧", "penguin", EmojiCategory.ANIMALS),
        e("🐦", "bird", EmojiCategory.ANIMALS),
        e("🦅", "eagle", EmojiCategory.ANIMALS),
        e("🦋", "butterfly", EmojiCategory.ANIMALS),
        e("🐝", "bee honey", EmojiCategory.ANIMALS),
        e("🐢", "turtle", EmojiCategory.ANIMALS),
        e("🐬", "dolphin", EmojiCategory.ANIMALS),
        e("🐟", "fish", EmojiCategory.ANIMALS),
        e("🌸", "cherry blossom flower", EmojiCategory.ANIMALS),
        e("🌹", "rose flower love", EmojiCategory.ANIMALS),
        e("🌺", "hibiscus flower", EmojiCategory.ANIMALS),
        e("🌻", "sunflower", EmojiCategory.ANIMALS),
        e("🌷", "tulip", EmojiCategory.ANIMALS),
        e("🌿", "herb leaf nature", EmojiCategory.ANIMALS),
        e("🍀", "clover lucky", EmojiCategory.ANIMALS),
        e("🌴", "palm tree", EmojiCategory.ANIMALS),
        e("🌳", "tree green", EmojiCategory.ANIMALS),
        e("☀️", "sun bright", EmojiCategory.ANIMALS),
        e("🌙", "crescent moon eid night", EmojiCategory.ANIMALS),
        e("⭐", "star", EmojiCategory.ANIMALS),
        e("🌈", "rainbow", EmojiCategory.ANIMALS),
        e("☁️", "cloud", EmojiCategory.ANIMALS),
        e("🌧️", "rain", EmojiCategory.ANIMALS),
        e("⚡", "lightning bolt fast", EmojiCategory.ANIMALS)
    )

    private val food = listOf(
        e("🍎", "apple fruit", EmojiCategory.FOOD),
        e("🥭", "mango fruit", EmojiCategory.FOOD),
        e("🍌", "banana", EmojiCategory.FOOD),
        e("🍉", "watermelon", EmojiCategory.FOOD),
        e("🍇", "grapes", EmojiCategory.FOOD),
        e("🍓", "strawberry", EmojiCategory.FOOD),
        e("🥥", "coconut", EmojiCategory.FOOD),
        e("🍞", "bread", EmojiCategory.FOOD),
        e("🥐", "croissant", EmojiCategory.FOOD),
        e("🍔", "burger fast food", EmojiCategory.FOOD),
        e("🍕", "pizza", EmojiCategory.FOOD),
        e("🌭", "hotdog", EmojiCategory.FOOD),
        e("🥪", "sandwich", EmojiCategory.FOOD),
        e("🍟", "fries", EmojiCategory.FOOD),
        e("🍗", "chicken leg", EmojiCategory.FOOD),
        e("🍛", "curry rice biryani", EmojiCategory.FOOD),
        e("🍜", "noodles ramen", EmojiCategory.FOOD),
        e("🍲", "pot stew", EmojiCategory.FOOD),
        e("🥗", "salad healthy", EmojiCategory.FOOD),
        e("🍣", "sushi", EmojiCategory.FOOD),
        e("🥟", "dumpling momo", EmojiCategory.FOOD),
        e("🍦", "ice cream", EmojiCategory.FOOD),
        e("🍩", "donut", EmojiCategory.FOOD),
        e("🍪", "cookie", EmojiCategory.FOOD),
        e("🎂", "birthday cake", EmojiCategory.FOOD),
        e("🍰", "cake slice", EmojiCategory.FOOD),
        e("🍫", "chocolate", EmojiCategory.FOOD),
        e("☕", "coffee tea cha", EmojiCategory.FOOD),
        e("🍵", "green tea cup", EmojiCategory.FOOD),
        e("🧋", "bubble tea boba", EmojiCategory.FOOD),
        e("🧃", "juice box", EmojiCategory.FOOD),
        e("🥤", "soda drink", EmojiCategory.FOOD)
    )

    private val travel = listOf(
        e("🚗", "car drive", EmojiCategory.TRAVEL),
        e("🚕", "taxi cab", EmojiCategory.TRAVEL),
        e("🚌", "bus", EmojiCategory.TRAVEL),
        e("🏍️", "motorcycle bike", EmojiCategory.TRAVEL),
        e("🚲", "bicycle", EmojiCategory.TRAVEL),
        e("🛺", "auto rickshaw cng", EmojiCategory.TRAVEL),
        e("🚆", "train rail", EmojiCategory.TRAVEL),
        e("✈️", "airplane flight travel", EmojiCategory.TRAVEL),
        e("🚀", "rocket launch space", EmojiCategory.TRAVEL),
        e("🚢", "ship boat", EmojiCategory.TRAVEL),
        e("🏠", "house home", EmojiCategory.TRAVEL),
        e("🏢", "office building", EmojiCategory.TRAVEL),
        e("🏥", "hospital", EmojiCategory.TRAVEL),
        e("🏫", "school", EmojiCategory.TRAVEL),
        e("🕌", "mosque masjid", EmojiCategory.TRAVEL),
        e("🛕", "temple mandir", EmojiCategory.TRAVEL),
        e("⛪", "church", EmojiCategory.TRAVEL),
        e("🗺️", "map world", EmojiCategory.TRAVEL),
        e("🧭", "compass", EmojiCategory.TRAVEL),
        e("🏔️", "mountain", EmojiCategory.TRAVEL),
        e("🏖️", "beach vacation", EmojiCategory.TRAVEL),
        e("🌆", "city dusk", EmojiCategory.TRAVEL),
        e("⏰", "alarm clock time", EmojiCategory.TRAVEL),
        e("⏳", "hourglass wait", EmojiCategory.TRAVEL)
    )

    private val activities = listOf(
        e("⚽", "football soccer", EmojiCategory.ACTIVITIES),
        e("🏏", "cricket bat ball", EmojiCategory.ACTIVITIES),
        e("🏀", "basketball", EmojiCategory.ACTIVITIES),
        e("🏸", "badminton", EmojiCategory.ACTIVITIES),
        e("🎮", "gaming controller video game", EmojiCategory.ACTIVITIES),
        e("🎲", "dice game", EmojiCategory.ACTIVITIES),
        e("🏆", "trophy win cup", EmojiCategory.ACTIVITIES),
        e("🥇", "gold medal first", EmojiCategory.ACTIVITIES),
        e("🎯", "target dart goal", EmojiCategory.ACTIVITIES),
        e("🎵", "music note", EmojiCategory.ACTIVITIES),
        e("🎶", "music notes", EmojiCategory.ACTIVITIES),
        e("🎤", "microphone voice sing", EmojiCategory.ACTIVITIES),
        e("🎧", "headphones audio", EmojiCategory.ACTIVITIES),
        e("🎬", "movie film", EmojiCategory.ACTIVITIES),
        e("🎨", "art palette theme", EmojiCategory.ACTIVITIES),
        e("📷", "camera photo", EmojiCategory.ACTIVITIES),
        e("📱", "phone mobile", EmojiCategory.ACTIVITIES),
        e("💻", "laptop computer", EmojiCategory.ACTIVITIES),
        e("⌨️", "keyboard typing", EmojiCategory.ACTIVITIES),
        e("💡", "idea bulb", EmojiCategory.ACTIVITIES),
        e("📚", "books study", EmojiCategory.ACTIVITIES),
        e("📝", "memo note write", EmojiCategory.ACTIVITIES),
        e("📌", "pin lock", EmojiCategory.ACTIVITIES),
        e("📎", "paperclip attach", EmojiCategory.ACTIVITIES),
        e("🔒", "lock secure privacy", EmojiCategory.ACTIVITIES),
        e("🔑", "key", EmojiCategory.ACTIVITIES),
        e("🎁", "gift present", EmojiCategory.ACTIVITIES),
        e("🎉", "party popper congrats", EmojiCategory.ACTIVITIES),
        e("💰", "money bag cash", EmojiCategory.ACTIVITIES),
        e("💳", "credit card pay", EmojiCategory.ACTIVITIES)
    )

    private val symbols = listOf(
        e("✅", "check done yes ok", EmojiCategory.SYMBOLS),
        e("❌", "cross no cancel wrong", EmojiCategory.SYMBOLS),
        e("⚠️", "warning alert", EmojiCategory.SYMBOLS),
        e("ℹ️", "info information", EmojiCategory.SYMBOLS),
        e("❓", "question mark", EmojiCategory.SYMBOLS),
        e("❗", "exclamation", EmojiCategory.SYMBOLS),
        e("💬", "speech chat message", EmojiCategory.SYMBOLS),
        e("🔔", "bell notification", EmojiCategory.SYMBOLS),
        e("⭐", "star favorite", EmojiCategory.SYMBOLS),
        e("🔴", "red circle", EmojiCategory.SYMBOLS),
        e("🟢", "green circle", EmojiCategory.SYMBOLS),
        e("🔵", "blue circle", EmojiCategory.SYMBOLS),
        e("➡️", "arrow right", EmojiCategory.SYMBOLS),
        e("⬅️", "arrow left", EmojiCategory.SYMBOLS),
        e("⬆️", "arrow up", EmojiCategory.SYMBOLS),
        e("⬇️", "arrow down", EmojiCategory.SYMBOLS),
        e("🔄", "refresh sync", EmojiCategory.SYMBOLS),
        e("🇧🇩", "bangladesh flag bd dhaka", EmojiCategory.SYMBOLS),
        e("🇮🇳", "india flag in", EmojiCategory.SYMBOLS),
        e("🇺🇸", "usa america flag", EmojiCategory.SYMBOLS),
        e("🇬🇧", "uk britain flag", EmojiCategory.SYMBOLS),
        e("🇸🇦", "saudi arabia flag", EmojiCategory.SYMBOLS),
        e("🇵🇰", "pakistan flag", EmojiCategory.SYMBOLS),
        e("🇦🇪", "uae dubai flag", EmojiCategory.SYMBOLS),
        e("🇪🇸", "spain flag", EmojiCategory.SYMBOLS),
        e("🇫🇷", "france flag", EmojiCategory.SYMBOLS),
        e("🇩🇪", "germany flag", EmojiCategory.SYMBOLS),
        e("🇷🇺", "russia flag", EmojiCategory.SYMBOLS),
        e("🇯🇵", "japan flag", EmojiCategory.SYMBOLS),
        e("🇨🇦", "canada flag", EmojiCategory.SYMBOLS),
        e("🇦🇺", "australia flag", EmojiCategory.SYMBOLS),
        e("🇲🇾", "malaysia flag", EmojiCategory.SYMBOLS)
    )

    private val mathAndKaomoji = listOf(
        // Currencies
        e("৳", "taka bdt bangladesh currency", EmojiCategory.MATH_KAOMOJI),
        e("₹", "rupee inr india currency", EmojiCategory.MATH_KAOMOJI),
        e("$", "dollar usd currency", EmojiCategory.MATH_KAOMOJI),
        e("€", "euro eur currency", EmojiCategory.MATH_KAOMOJI),
        e("£", "pound gbp currency", EmojiCategory.MATH_KAOMOJI),
        e("¥", "yen yuan currency", EmojiCategory.MATH_KAOMOJI),
        e("₩", "won krw currency", EmojiCategory.MATH_KAOMOJI),
        e("₿", "bitcoin btc crypto", EmojiCategory.MATH_KAOMOJI),
        // Math & Typographic Symbols
        e("±", "plus minus math", EmojiCategory.MATH_KAOMOJI),
        e("×", "multiply times math", EmojiCategory.MATH_KAOMOJI),
        e("÷", "divide math", EmojiCategory.MATH_KAOMOJI),
        e("≠", "not equal math", EmojiCategory.MATH_KAOMOJI),
        e("≈", "approx math", EmojiCategory.MATH_KAOMOJI),
        e("≤", "less equal math", EmojiCategory.MATH_KAOMOJI),
        e("≥", "greater equal math", EmojiCategory.MATH_KAOMOJI),
        e("∞", "infinity math", EmojiCategory.MATH_KAOMOJI),
        e("√", "square root math", EmojiCategory.MATH_KAOMOJI),
        e("π", "pi math", EmojiCategory.MATH_KAOMOJI),
        e("∑", "sum sigma math", EmojiCategory.MATH_KAOMOJI),
        e("°", "degree temp", EmojiCategory.MATH_KAOMOJI),
        e("²", "squared power", EmojiCategory.MATH_KAOMOJI),
        e("³", "cubed power", EmojiCategory.MATH_KAOMOJI),
        e("½", "half fraction", EmojiCategory.MATH_KAOMOJI),
        e("©", "copyright", EmojiCategory.MATH_KAOMOJI),
        e("®", "registered", EmojiCategory.MATH_KAOMOJI),
        e("™", "trademark", EmojiCategory.MATH_KAOMOJI),
        e("•", "bullet dot", EmojiCategory.MATH_KAOMOJI),
        e("→", "arrow right", EmojiCategory.MATH_KAOMOJI),
        e("←", "arrow left", EmojiCategory.MATH_KAOMOJI),
        e("★", "star black", EmojiCategory.MATH_KAOMOJI),
        e("✓", "check tick", EmojiCategory.MATH_KAOMOJI),
        // Kaomoji
        e("(◕‿◕)", "happy cute kaomoji", EmojiCategory.MATH_KAOMOJI),
        e("¯\\_(ツ)_/¯", "shrug dunno kaomoji", EmojiCategory.MATH_KAOMOJI),
        e("(づ｡◕‿‿◕｡)づ", "hug cute kaomoji", EmojiCategory.MATH_KAOMOJI),
        e("(╯°□°)╯︵ ┻━┻", "table flip angry kaomoji", EmojiCategory.MATH_KAOMOJI),
        e("┬─┬ノ( º _ ºノ)", "put table back kaomoji", EmojiCategory.MATH_KAOMOJI),
        e("(ง •̀_•́)ง", "fight determined kaomoji", EmojiCategory.MATH_KAOMOJI),
        e("(ಥ﹏ಥ)", "cry sad kaomoji", EmojiCategory.MATH_KAOMOJI),
        e("(¬‿¬)", "smirk kaomoji", EmojiCategory.MATH_KAOMOJI),
        e("(•̀ᴗ•́)و", "yes yay kaomoji", EmojiCategory.MATH_KAOMOJI),
        e("(｡♥‿♥｡)", "love heart kaomoji", EmojiCategory.MATH_KAOMOJI),
        e("(o_O)", "surprised confused kaomoji", EmojiCategory.MATH_KAOMOJI),
        e("(*^▽^*)", "joy smile kaomoji", EmojiCategory.MATH_KAOMOJI)
    )
}
