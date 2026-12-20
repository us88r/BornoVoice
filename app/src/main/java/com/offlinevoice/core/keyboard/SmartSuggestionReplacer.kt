package com.offlinevoice.core.keyboard

/**
 * Pure-Kotlin plan describing how [VoiceKeyboardIME] should replace the active/partial word
 * before the cursor when a suggestion chip is tapped across ANY Android app
 * (standard EditText, Compose, Chrome/WebViews, search bars, chat apps, and Termux/`TYPE_NULL`).
 */
data class SuggestionReplacePlan(
    val replaceViaComposing: Boolean,
    val deleteLength: Int,
    val useRawDeleteKeys: Boolean,
    val commitText: String,
)

object SmartSuggestionReplacer {

    fun plan(
        word: String,
        hasComposing: Boolean,
        composingText: String,
        extractedWord: String,
        shadowWord: String,
        textBeforePartial: String?,
        charBeforeEmpty: String?,
        isTerminalOrNull: Boolean,
        appendSpace: Boolean = true,
    ): SuggestionReplacePlan {
        val suffix = if (appendSpace) " " else ""

        // Case 1: Active composing buffer (Avro / Hindi Phonetic / Japanese)
        if (hasComposing && composingText.isNotEmpty()) {
            return if (isTerminalOrNull) {
                // Terminals like Termux often ignore composing spans, so remove the exact
                // typed characters with raw KEYCODE_DEL before committing the replacement.
                SuggestionReplacePlan(
                    replaceViaComposing = false,
                    deleteLength = composingText.length,
                    useRawDeleteKeys = true,
                    commitText = "$word$suffix",
                )
            } else {
                // Standard Android contract: commitText replaces the active composing span cleanly.
                SuggestionReplacePlan(
                    replaceViaComposing = true,
                    deleteLength = 0,
                    useRawDeleteKeys = false,
                    commitText = "$word$suffix",
                )
            }
        }

        // Case 2: Non-composing mode (English QWERTY, Bangla Probhat, direct scripts, numbers)
        val partialWord = extractedWord.ifEmpty { shadowWord }
        if (partialWord.isNotEmpty()) {
            val before = textBeforePartial.orEmpty()
            val exactIgnoreCaseMatch = before.isNotEmpty() && before.equals(partialWord, ignoreCase = true)
            val endsWithMatch = !exactIgnoreCaseMatch &&
                before.length > partialWord.length &&
                before.endsWith(partialWord, ignoreCase = true)
            val beforeMissingOrBlank = textBeforePartial.isNullOrEmpty()
            val shadowMatchesPartial = shadowWord.isNotEmpty() && shadowWord.equals(partialWord, ignoreCase = true)

            return when {
                exactIgnoreCaseMatch -> SuggestionReplacePlan(
                    replaceViaComposing = false,
                    deleteLength = before.length,
                    useRawDeleteKeys = isTerminalOrNull,
                    commitText = "$word$suffix",
                )
                endsWithMatch -> SuggestionReplacePlan(
                    replaceViaComposing = false,
                    deleteLength = partialWord.length,
                    useRawDeleteKeys = isTerminalOrNull,
                    commitText = "$word$suffix",
                )
                beforeMissingOrBlank && shadowMatchesPartial -> SuggestionReplacePlan(
                    // Fixes Termux / restricted / lagging WebViews where getTextBeforeCursor()
                    // returns empty/null even though the user just typed `shadowWord` (e.g., "e").
                    replaceViaComposing = false,
                    deleteLength = shadowWord.length,
                    useRawDeleteKeys = isTerminalOrNull,
                    commitText = "$word$suffix",
                )
                else -> {
                    // Partial mismatch (e.g. cursor moved elsewhere in editor) — never over-delete.
                    val needsLeadingSpace = before.isNotEmpty() && !before.last().isWhitespace()
                    val prefix = if (needsLeadingSpace) " " else ""
                    SuggestionReplacePlan(
                        replaceViaComposing = false,
                        deleteLength = 0,
                        useRawDeleteKeys = false,
                        commitText = "$prefix$word$suffix",
                    )
                }
            }
        }

        // Case 3: No active partial word (empty box or right after whitespace/word)
        val charBefore = charBeforeEmpty.orEmpty()
        val isMasked = charBefore.isEmpty() ||
            charBefore.all { it == '\u2022' || it == '\u25CF' || it == '*' || it.isWhitespace() }
        val leadingSpace = if (!isMasked && !charBefore.last().isWhitespace()) " " else ""
        return SuggestionReplacePlan(
            replaceViaComposing = false,
            deleteLength = 0,
            useRawDeleteKeys = false,
            commitText = "$leadingSpace$word$suffix",
        )
    }
}
