package com.offlinevoice.core

/**
 * Platform-independent post-processing and punctuation cleanup for speech recognition output.
 * Handles Bengali script punctuation (দাঁড়ি ।, কমা ,, প্রশ্নবোধক চিহ্ন ?), Banglish mixed text,
 * and English sentence formatting.
 */
object TextPostProcessor {

    private val specialTokenRegex = Regex("<\\|[^|]+\\|>")
    private val bracketNoiseRegex = Regex(
        "\\[(BLANK_AUDIO|MUSIC|APPLAUSE|LAUGHTER|SILENCE|INAUDIBLE)]|\\((music|applause|laughter|silence)\\)",
        RegexOption.IGNORE_CASE
    )
    private val multiSpaceRegex = Regex("\\s+")
    private val bengaliCharRegex = Regex("[\\u0980-\\u09FF]")
    private val bengaliSentencePeriodRegex = Regex("([\\u0980-\\u09FF])\\.(?=\\s|$)")
    private val spaceBeforePunctRegex = Regex("\\s+([।,.?!;:])")
    private val missingSpaceAfterPunctRegex = Regex("([।,?!;:])([^\\s\\d\"')\\]।,?!;:])")
    private val repeatedWordTailRegex = Regex("(\\b\\S+(?:\\s+\\S+){0,2}\\b)(?:\\s+\\1){2,}$", RegexOption.IGNORE_CASE)

    /**
     * Cleans raw recognized text according to the active [VoiceMode] and user's [autoPunctuation] toggle.
     */
    fun format(
        rawText: String,
        mode: VoiceMode,
        autoPunctuation: Boolean,
        overrideLocaleTag: String? = null
    ): String {
        var text = rawText
            .replace(specialTokenRegex, " ")
            .replace(bracketNoiseRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()

        if (text.isEmpty()) return ""

        // Trim repeated phrase loops at tail (e.g., identical phrase repeated 3+ times)
        text = repeatedWordTailRegex.replace(text, "$1").trim()

        if (!autoPunctuation) {
            return text
        }

        val explicitLang = overrideLocaleTag
            ?.trim()
            ?.lowercase()
            ?.substringBefore('-')
            ?.substringBefore('_')
            .orEmpty()
        if (explicitLang.isNotEmpty()) {
            return when (explicitLang) {
                "bn" -> formatBangla(text)
                "en" -> formatEnglish(text)
                else -> text
                    .replace(spaceBeforePunctRegex, "$1")
                    .replace(multiSpaceRegex, " ")
                    .trim()
            }
        }

        return when (mode) {
            VoiceMode.BANGLA_TRANSCRIBE -> formatBangla(text)
            VoiceMode.ENGLISH_TRANSLATE -> formatEnglish(text)
            VoiceMode.AUTO_DETECT -> formatAutoDetected(text)
        }
    }

    private fun formatAutoDetected(input: String): String {
        if (bengaliCharRegex.containsMatchIn(input)) {
            return formatBangla(input)
        }
        val hasLatinLetters = input.any { it in 'A'..'Z' || it in 'a'..'z' }
        val hasNonLatinScript = input.any { ch ->
            val c = ch.code
            c in 0x0600..0x06FF || c in 0x0900..0x097F || c in 0x0400..0x04FF ||
                c in 0x3040..0x30FF || c in 0x4E00..0x9FFF || c in 0xAC00..0xD7AF ||
                c in 0x0A80..0x0CFF
        }
        return if (hasLatinLetters && !hasNonLatinScript) {
            formatEnglish(input)
        } else {
            input
                .replace(spaceBeforePunctRegex, "$1")
                .replace(multiSpaceRegex, " ")
                .trim()
        }
    }

    private fun formatBangla(input: String): String {
        var text = input
            // Replace spoken Bengali punctuation cues when clearly standalone
            .replace(Regex("\\s+দাঁড়ি(?=\\s|$)"), "।")
            .replace(Regex("\\s+দাড়ি(?=\\s|$)"), "।")
            .replace(Regex("\\s+প্রশ্নবোধক চিহ্ন(?=\\s|$)"), "?")
            // Collapse spaces before punctuation first so "যাব ." becomes "যাব." -> "যাব।"
            .replace(spaceBeforePunctRegex, "$1")
            // Convert ASCII period directly following Bengali characters into Bengali dari (।)
            .replace(bengaliSentencePeriodRegex, "$1।")
            // Clean double punctuation
            .replace(Regex("।{2,}"), "।")
            .replace(Regex(",{2,}"), ",")
            .replace(Regex("\\?{2,}"), "?")
            // Normalize spacing around punctuation
            .replace(spaceBeforePunctRegex, "$1")
            .replace(missingSpaceAfterPunctRegex, "$1 $2")
            .replace(multiSpaceRegex, " ")
            .trim()

        if (text.isEmpty()) return ""

        // If utterance ends without terminal punctuation and contains Bengali script, append dari (।)
        val lastChar = text.last()
        val hasTerminalPunct = lastChar == '।' || lastChar == '?' || lastChar == '!' || lastChar == '.'
        if (!hasTerminalPunct && bengaliCharRegex.containsMatchIn(text)) {
            val isBanglaQuestion = looksLikeBanglaQuestion(text)
            text += if (isBanglaQuestion) "?" else "।"
        }
        return text
    }

    private fun looksLikeBanglaQuestion(text: String): Boolean {
        val questionMarkers = listOf(
            "কেন", "কোথায়", "কোথায়", "কখন", "কীভাবে", "কিভাবে", "কত", "কেমন", "কারা"
        )
        return questionMarkers.any { marker ->
            Regex("(^|\\s)$marker(\\s|$)").containsMatchIn(text)
        } || text.endsWith(" কি") || text.endsWith(" কী")
    }

    private fun formatEnglish(input: String): String {
        var text = input
            // Replace stray Bengali dari in translated English with ASCII period
            .replace('।', '.')
            .replace(spaceBeforePunctRegex, "$1")
            .replace(Regex("([,?!;:])([^\\s\\d\"')\\]])"), "$1 $2")
            .replace(Regex("([.])([A-Za-z])"), "$1 $2")
            .replace(multiSpaceRegex, " ")
            .trim()

        if (text.isEmpty()) return ""

        // Capitalize first letter and sentence starts after . ? !
        val chars = text.toCharArray()
        var capitalizeNext = true
        for (i in chars.indices) {
            val ch = chars[i]
            if (capitalizeNext && ch.isLetter()) {
                chars[i] = ch.uppercaseChar()
                capitalizeNext = false
            } else if (ch == '.' || ch == '?' || ch == '!') {
                capitalizeNext = true
            }
        }
        text = String(chars)

        // Ensure standalone 'i' is capitalized
        text = text.replace(Regex("\\bi\\b"), "I")

        val lastChar = text.last()
        if (lastChar != '.' && lastChar != '?' && lastChar != '!') {
            val startsQuestion = Regex(
                "^(What|Where|When|Why|How|Who|Is|Are|Do|Does|Did|Can|Could|Will|Would)\\b"
            ).containsMatchIn(text)
            text += if (startsQuestion) "?" else "."
        }
        return text
    }
}
