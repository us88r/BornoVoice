package com.offlinevoice.android.data

import android.content.Context
import android.util.Log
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

    fun learnWord(rawWord: String) {
        val word = sanitizeWord(rawWord)
        if (word.length < 2 || word.length > 64) return

        synchronized(this) {
            val next = LinkedHashMap(_words.value)
            val existingKey = next.keys.firstOrNull { sameWord(it, word) }
            val prevCount = existingKey?.let { next.remove(it) } ?: 0
            next[existingKey ?: word] = prevCount + 1

            val nextDeleted = _deletedWords.value.toMutableSet()
            nextDeleted.removeAll { sameWord(it, word) }

            persist(trimToLimit(next), nextDeleted)
        }
    }

    fun addOrUpdateWord(rawWord: String, frequency: Int = 2): Boolean {
        val word = sanitizeWord(rawWord)
        if (word.isEmpty() || word.length > 64) return false

        synchronized(this) {
            val next = LinkedHashMap(_words.value)
            val existingKey = next.keys.firstOrNull { sameWord(it, word) }
            val existingFreq = existingKey?.let { next.remove(it) } ?: 0
            next[word] = maxOf(existingFreq, frequency.coerceAtLeast(1))

            val nextDeleted = _deletedWords.value.toMutableSet()
            nextDeleted.removeAll { sameWord(it, word) }

            persist(trimToLimit(next), nextDeleted)
            return true
        }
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
            val toRemove = next.keys.filter { sameWord(it, target) }
            toRemove.forEach { next.remove(it) }

            val nextDeleted = LinkedHashSet(_deletedWords.value)
            nextDeleted.add(normalizeBlockKey(target))

            persist(next, nextDeleted)
        }
    }

    /**
     * Replaces [oldWord] with [newWord] in the learned dictionary while preserving frequency
     * and suppressing [oldWord] if it differs from [newWord].
     */
    fun editWord(oldWord: String, newWord: String): Boolean {
        val oldClean = oldWord.trim()
        val newClean = sanitizeWord(newWord)
        if (oldClean.isEmpty() || newClean.isEmpty() || newClean.length > 64) return false

        synchronized(this) {
            val next = LinkedHashMap(_words.value)
            val matchedKeys = next.keys.filter { sameWord(it, oldClean) }
            var preservedFreq = 2
            matchedKeys.forEach { k ->
                preservedFreq = maxOf(preservedFreq, next.remove(k) ?: 2)
            }
            val existingNewKey = next.keys.firstOrNull { sameWord(it, newClean) }
            val existingNewFreq = existingNewKey?.let { next.remove(it) } ?: 0
            next[newClean] = maxOf(preservedFreq, existingNewFreq, 2)

            val nextDeleted = LinkedHashSet(_deletedWords.value)
            nextDeleted.removeAll { sameWord(it, newClean) }
            if (!sameWord(oldClean, newClean)) {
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
            val sanitized = LinkedHashMap<String, Int>()
            for ((k, v) in entries) {
                val word = k.trim()
                if (word.length in 1..64) {
                    sanitized[word] = v.coerceAtLeast(1)
                }
            }
            val cleanDeleted = restoredDeletedWords
                .map { normalizeBlockKey(it) }
                .filter { it.isNotEmpty() }
                .toSet()
            persist(trimToLimit(sanitized), cleanDeleted, syncDisk = syncDisk)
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
                val word = k.trim()
                if (word.length !in 1..64) continue
                val existingKey = merged.keys.firstOrNull { sameWord(it, word) }
                val existingFreq = existingKey?.let { merged[it] } ?: 0
                val targetKey = existingKey ?: word
                merged[targetKey] = maxOf(existingFreq, v.coerceAtLeast(1))
            }
            val cleanDeleted = LinkedHashSet(_deletedWords.value)
            restoredDeletedWords.forEach { w ->
                val norm = normalizeBlockKey(w)
                if (norm.isNotEmpty() && merged.keys.none { sameWord(it, norm) }) {
                    cleanDeleted.add(norm)
                }
            }
            // Any word explicitly present in the merged map should not stay blocked in deletedWords
            cleanDeleted.removeAll { blocked -> merged.keys.any { sameWord(it, blocked) } }
            persist(trimToLimit(merged), cleanDeleted, syncDisk = syncDisk)
        }
    }

    fun clear() {
        synchronized(this) {
            persist(emptyMap(), emptySet())
        }
    }

    /**
     * Preserves digits, phone numbers (+880...), dates (1998-05-14), emails, and leading symbols
     * (@, #, $) while trimming only outer quotes/sentence punctuation.
     */
    private fun sanitizeWord(raw: String): String {
        val trimmed = raw.trim()
            .trimStart { ch -> ch in "\"'([{“‘" }
            .trimEnd { ch -> ch in ",;!?\"')]}।—…“’" }
        // Trim a single trailing full-stop only if it isn't a numeric decimal/IP or ellipsis
        return if (trimmed.length >= 2 && trimmed.endsWith('.') && trimmed.count { it == '.' } == 1 && !trimmed.first().isDigit()) {
            trimmed.dropLast(1)
        } else {
            trimmed
        }
    }

    private fun normalizeBlockKey(word: String): String {
        val trimmed = word.trim()
        return if (trimmed.all { it.code < 128 }) trimmed.lowercase() else trimmed
    }

    private fun sameWord(a: String, b: String): Boolean {
        val aAscii = a.all { it.code < 128 }
        val bAscii = b.all { it.code < 128 }
        return if (aAscii && bAscii) a.equals(b, ignoreCase = true) else a == b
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
            val map = LinkedHashMap<String, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val freq = obj.optInt(k, 1).coerceAtLeast(1)
                if (k.isNotBlank()) map[k] = freq
            }
            map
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
