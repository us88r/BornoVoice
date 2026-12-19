package com.offlinevoice.core.keyboard

sealed class AddCustomWordResult {
    data class Added(
        val word: String,
        val frequency: Int,
        val totalCount: Int
    ) : AddCustomWordResult()

    data class Duplicate(
        val existingWord: String,
        val existingFrequency: Int,
        val totalCount: Int
    ) : AddCustomWordResult()

    data class Invalid(
        val reason: String
    ) : AddCustomWordResult()
}

/**
 * Pure-Kotlin normalization and duplicate-detection rules for custom words & phrases
 * in the BornoVoice suggestions dictionary.
 */
object CustomWordPolicy {

    const val MAX_WORD_LENGTH = 64
    private val COLLAPSED_WHITESPACE = Regex("\\s+")

    /**
     * Preserves digits, phone numbers (+880...), dates (1998-05-14), emails, and leading symbols
     * (@, #, $) while trimming outer quotes/sentence punctuation and collapsing internal whitespace
     * for custom phrases.
     */
    fun sanitize(raw: String): String {
        val trimmed = raw.trim()
            .replace(COLLAPSED_WHITESPACE, " ")
            .trimStart { ch -> ch in "\"'([{“‘" }
            .trimEnd { ch -> ch in ",;!?\"')]}।—…“’" }
            .trim()
        // Trim a single trailing full-stop only if it isn't a numeric decimal/IP or ellipsis
        return if (trimmed.length >= 2 &&
            trimmed.endsWith('.') &&
            trimmed.count { it == '.' } == 1 &&
            !trimmed.first().isDigit()
        ) {
            trimmed.dropLast(1).trimEnd()
        } else {
            trimmed
        }
    }

    /**
     * Checks whether [a] and [b] represent the same word/phrase after whitespace normalization.
     * Supports both case-sensitive and case-insensitive matching.
     */
    fun sameWord(a: String, b: String, caseSensitive: Boolean = false): Boolean {
        val normA = a.trim().replace(COLLAPSED_WHITESPACE, " ")
        val normB = b.trim().replace(COLLAPSED_WHITESPACE, " ")
        if (normA.isEmpty() || normB.isEmpty()) return false
        return if (caseSensitive) {
            normA == normB
        } else {
            normA.equals(normB, ignoreCase = true)
        }
    }

    fun findDuplicateKey(
        existingWords: Map<String, Int>,
        candidate: String,
        caseSensitive: Boolean = false
    ): String? {
        val clean = sanitize(candidate)
        if (clean.isEmpty()) return null
        return existingWords.keys.firstOrNull { existing ->
            sameWord(existing, clean, caseSensitive = caseSensitive)
        }
    }

    /**
     * Evaluates adding [rawWord] into [existingWords] without mutating the map.
     * Blocks duplicates so no duplicate row is created and total word count stays unchanged.
     */
    fun evaluateAdd(
        existingWords: Map<String, Int>,
        rawWord: String,
        frequency: Int = 2,
        caseSensitive: Boolean = false
    ): AddCustomWordResult {
        val word = sanitize(rawWord)
        if (word.isEmpty()) {
            return AddCustomWordResult.Invalid("Enter a valid word or phrase.")
        }
        if (word.length > MAX_WORD_LENGTH) {
            return AddCustomWordResult.Invalid("Word must be $MAX_WORD_LENGTH characters or fewer.")
        }
        val duplicateKey = findDuplicateKey(existingWords, word, caseSensitive = caseSensitive)
        if (duplicateKey != null) {
            return AddCustomWordResult.Duplicate(
                existingWord = duplicateKey,
                existingFrequency = existingWords[duplicateKey] ?: 1,
                totalCount = existingWords.size
            )
        }
        return AddCustomWordResult.Added(
            word = word,
            frequency = frequency.coerceAtLeast(1),
            totalCount = existingWords.size + 1
        )
    }

    /**
     * Normalizes a dictionary map by collapsing any duplicate keys (keeping highest frequency).
     */
    fun deduplicate(
        entries: Map<String, Int>,
        caseSensitive: Boolean = false
    ): LinkedHashMap<String, Int> {
        val result = LinkedHashMap<String, Int>()
        for ((k, v) in entries) {
            val clean = sanitize(k)
            if (clean.isEmpty() || clean.length > MAX_WORD_LENGTH) continue
            val freq = v.coerceAtLeast(1)
            val existingKey = result.keys.firstOrNull { sameWord(it, clean, caseSensitive = caseSensitive) }
            if (existingKey == null) {
                result[clean] = freq
            } else {
                result[existingKey] = maxOf(result[existingKey] ?: 1, freq)
            }
        }
        return result
    }
}
