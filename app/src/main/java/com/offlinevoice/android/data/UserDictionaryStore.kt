package com.offlinevoice.android.data

import android.content.Context
import android.util.Log
import com.offlinevoice.core.keyboard.AddCustomWordResult
import com.offlinevoice.core.keyboard.CustomWordPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent local custom dictionary storing words typed, edited, or deleted by the user
 * (English, Bengali & multilingual) along with frequency counts for personalized predictions
 * and dedicated `BornoVoice/Suggestion/` JSON storage.
 */
class UserDictionaryStore(context: Context) {

    companion object {
        private const val TAG = "UserDictionaryStore"
        private const val PREFS_NAME = "borno_voice_user_dictionary"
        private const val KEY_WORDS_JSON = "learned_words_json"
        private const val KEY_DELETED_WORDS_JSON = "deleted_words_json"
        const val MAX_WORDS = 5000
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _words = MutableStateFlow(loadWordsFromDisk())
    val words: StateFlow<Map<String, Int>> = _words.asStateFlow()

    private val _deletedWords = MutableStateFlow(loadDeletedWordsFromDisk())
    val deletedWords: StateFlow<Set<String>> = _deletedWords.asStateFlow()

    fun learnWord(rawWord: String, caseSensitive: Boolean = false) {
        val word = CustomWordPolicy.sanitize(rawWord)
        if (word.length < 2 || word.length > CustomWordPolicy.MAX_WORD_LENGTH) return

        synchronized(this) {
            val next = LinkedHashMap(_words.value)
            val existingKey = next.keys.firstOrNull {
                CustomWordPolicy.sameWord(it, word, caseSensitive = caseSensitive)
            }
            val prevCount = existingKey?.let { next.remove(it) } ?: 0
            next[existingKey ?: word] = prevCount + 1

            val nextDeleted = _deletedWords.value.toMutableSet()
            nextDeleted.removeAll { CustomWordPolicy.sameWord(it, word, caseSensitive = caseSensitive) }

            persist(trimToLimit(next), nextDeleted)
        }
    }

    fun findExistingWord(rawWord: String, caseSensitive: Boolean = false): String? {
        return CustomWordPolicy.findDuplicateKey(_words.value, rawWord, caseSensitive = caseSensitive)
    }

    /**
     * Adds a custom word/phrase only if no matching entry already exists.
     * When a duplicate is detected, no duplicate row is created and the total word count is NOT incremented.
     */
    fun addCustomWord(
        rawWord: String,
        frequency: Int = 2,
        caseSensitive: Boolean = false
    ): AddCustomWordResult {
        synchronized(this) {
            val evaluation = CustomWordPolicy.evaluateAdd(
                existingWords = _words.value,
                rawWord = rawWord,
                frequency = frequency,
                caseSensitive = caseSensitive
            )
            if (evaluation !is AddCustomWordResult.Added) {
                return evaluation
            }

            val next = LinkedHashMap(_words.value)
            next[evaluation.word] = evaluation.frequency

            val nextDeleted = _deletedWords.value.toMutableSet()
            nextDeleted.removeAll {
                CustomWordPolicy.sameWord(it, evaluation.word, caseSensitive = caseSensitive)
            }

            val trimmed = trimToLimit(next)
            persist(trimmed, nextDeleted)
            return evaluation.copy(totalCount = trimmed.size)
        }
    }

    /**
     * Convenience wrapper returning `true` only when a brand-new word was added (never for duplicates).
     */
    fun addOrUpdateWord(
        rawWord: String,
        frequency: Int = 2,
        caseSensitive: Boolean = false
    ): Boolean {
        return addCustomWord(rawWord, frequency, caseSensitive) is AddCustomWordResult.Added
    }

    /**
     * Permanently removes [rawWord] from the learned dictionary and records it in [deletedWords]
     * so built-in lexicon entries with the same spelling will not reappear in suggestions.
     */
    fun deleteWord(rawWord: String) {
        val target = rawWord.trim()
        if (target.isEmpty()) return

        synchronized(this) {
            val next = LinkedHashMap(_words.value)
            val toRemove = next.keys.filter { CustomWordPolicy.sameWord(it, target) }
            toRemove.forEach { next.remove(it) }

            val nextDeleted = LinkedHashSet(_deletedWords.value)
            nextDeleted.add(normalizeBlockKey(target))

            persist(next, nextDeleted)
        }
    }

    /**
     * Replaces [oldWord] with [newWord] in the learned dictionary while preserving frequency
     * and suppressing [oldWord] if it differs from [newWord]. Merges instead of creating duplicates
     * if [newWord] already exists.
     */
    fun editWord(oldWord: String, newWord: String, caseSensitive: Boolean = false): Boolean {
        val oldClean = oldWord.trim()
        val newClean = CustomWordPolicy.sanitize(newWord)
        if (oldClean.isEmpty() || newClean.isEmpty() || newClean.length > CustomWordPolicy.MAX_WORD_LENGTH) {
            return false
        }

        synchronized(this) {
            val next = LinkedHashMap(_words.value)
            val matchedKeys = next.keys.filter {
                CustomWordPolicy.sameWord(it, oldClean, caseSensitive = caseSensitive)
            }
            var preservedFreq = 2
            matchedKeys.forEach { k ->
                preservedFreq = maxOf(preservedFreq, next.remove(k) ?: 2)
            }
            val existingNewKey = next.keys.firstOrNull {
                CustomWordPolicy.sameWord(it, newClean, caseSensitive = caseSensitive)
            }
            val existingNewFreq = existingNewKey?.let { next.remove(it) } ?: 0
            next[newClean] = maxOf(preservedFreq, existingNewFreq, 2)

            val nextDeleted = LinkedHashSet(_deletedWords.value)
            nextDeleted.removeAll { CustomWordPolicy.sameWord(it, newClean, caseSensitive = caseSensitive) }
            if (!CustomWordPolicy.sameWord(oldClean, newClean, caseSensitive = caseSensitive)) {
                nextDeleted.add(normalizeBlockKey(oldClean))
            }

            persist(trimToLimit(next), nextDeleted)
            return true
        }
    }

    fun replaceAll(
        entries: Map<String, Int>,
        restoredDeletedWords: Set<String> = emptySet(),
        syncDisk: Boolean = true
    ) {
        synchronized(this) {
            val deduplicated = CustomWordPolicy.deduplicate(entries)
            val cleanDeleted = restoredDeletedWords
                .map { normalizeBlockKey(it) }
                .filter { it.isNotEmpty() }
                .toSet()
            persist(trimToLimit(deduplicated), cleanDeleted, syncDisk = syncDisk)
        }
    }

    fun mergeAll(
        entries: Map<String, Int>,
        restoredDeletedWords: Set<String> = emptySet(),
        syncDisk: Boolean = true
    ) {
        synchronized(this) {
            val merged = LinkedHashMap(_words.value)
            for ((k, v) in entries) {
                val word = CustomWordPolicy.sanitize(k)
                if (word.isEmpty() || word.length > CustomWordPolicy.MAX_WORD_LENGTH) continue
                val existingKey = merged.keys.firstOrNull { CustomWordPolicy.sameWord(it, word) }
                val existingFreq = existingKey?.let { merged[it] } ?: 0
                val targetKey = existingKey ?: word
                merged[targetKey] = maxOf(existingFreq, v.coerceAtLeast(1))
            }
            val cleanDeleted = LinkedHashSet(_deletedWords.value)
            restoredDeletedWords.forEach { w ->
                val norm = normalizeBlockKey(w)
                if (norm.isNotEmpty() && merged.keys.none { CustomWordPolicy.sameWord(it, norm) }) {
                    cleanDeleted.add(norm)
                }
            }
            // Any word explicitly present in the merged map should not stay blocked in deletedWords
            cleanDeleted.removeAll { blocked -> merged.keys.any { CustomWordPolicy.sameWord(it, blocked) } }
            persist(trimToLimit(merged), cleanDeleted, syncDisk = syncDisk)
        }
    }

    fun clear() {
        synchronized(this) {
            persist(emptyMap(), emptySet())
        }
    }

    private fun normalizeBlockKey(word: String): String {
        val trimmed = CustomWordPolicy.sanitize(word)
        return if (trimmed.all { it.code < 128 }) trimmed.lowercase() else trimmed
    }

    private fun trimToLimit(map: Map<String, Int>): Map<String, Int> {
        if (map.size <= MAX_WORDS) return map
        return map.entries
            .sortedByDescending { it.value }
            .take(MAX_WORDS)
            .associate { it.key to it.value }
    }

    private fun persist(map: Map<String, Int>, deleted: Set<String>, syncDisk: Boolean = false) {
        _words.value = map
        _deletedWords.value = deleted
        val obj = JSONObject()
        for ((k, v) in map) {
            obj.put(k, v)
        }
        val deletedArr = JSONArray()
        for (w in deleted) {
            deletedArr.put(w)
        }
        val editor = prefs.edit()
            .putString(KEY_WORDS_JSON, obj.toString())
            .putString(KEY_DELETED_WORDS_JSON, deletedArr.toString())
        if (syncDisk) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    private fun loadWordsFromDisk(): Map<String, Int> {
        val raw = prefs.getString(KEY_WORDS_JSON, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val rawMap = LinkedHashMap<String, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val freq = obj.optInt(k, 1).coerceAtLeast(1)
                if (k.isNotBlank()) rawMap[k] = freq
            }
            CustomWordPolicy.deduplicate(rawMap)
        } catch (e: Exception) {
            Log.w(TAG, "Failed parsing custom dictionary: ${e.message}")
            emptyMap()
        }
    }

    private fun loadDeletedWordsFromDisk(): Set<String> {
        val raw = prefs.getString(KEY_DELETED_WORDS_JSON, null) ?: return emptySet()
        return try {
            val arr = JSONArray(raw)
            val set = LinkedHashSet<String>()
            for (i in 0 until arr.length()) {
                val w = arr.optString(i, "").trim()
                if (w.isNotEmpty()) set.add(w)
            }
            set
        } catch (e: Exception) {
            Log.w(TAG, "Failed parsing deleted words: ${e.message}")
            emptySet()
        }
    }
}
