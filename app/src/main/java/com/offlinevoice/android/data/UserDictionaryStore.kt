package com.offlinevoice.android.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Persistent local custom dictionary storing words typed or selected by the user
 * (both English & Bengali) along with frequency counts for personalized predictions
 * and `.json` backup/restore.
 */
class UserDictionaryStore(context: Context) {

    companion object {
        private const val TAG = "UserDictionaryStore"
        private const val PREFS_NAME = "borno_voice_user_dictionary"
        private const val KEY_WORDS_JSON = "learned_words_json"
        const val MAX_WORDS = 1000
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _words = MutableStateFlow(loadFromDisk())
    val words: StateFlow<Map<String, Int>> = _words.asStateFlow()

    fun learnWord(rawWord: String) {
        val word = rawWord.trim().trim { ch ->
            ch in ".,!?;:\"'()[]{}।-—…"
        }
        if (word.length < 2 || word.length > 48) return
        if (word.all { it.isDigit() }) return

        synchronized(this) {
            val next = LinkedHashMap(_words.value)
            val prevCount = next[word] ?: 0
            next[word] = prevCount + 1
            val trimmed = trimToLimit(next)
            persist(trimmed)
        }
    }

    fun replaceAll(entries: Map<String, Int>) {
        synchronized(this) {
            val sanitized = LinkedHashMap<String, Int>()
            for ((k, v) in entries) {
                val word = k.trim()
                if (word.length in 2..48) {
                    sanitized[word] = v.coerceAtLeast(1)
                }
            }
            persist(trimToLimit(sanitized))
        }
    }

    fun clear() {
        synchronized(this) {
            persist(emptyMap())
        }
    }

    private fun trimToLimit(map: Map<String, Int>): Map<String, Int> {
        if (map.size <= MAX_WORDS) return map
        return map.entries
            .sortedByDescending { it.value }
            .take(MAX_WORDS)
            .associate { it.key to it.value }
    }

    private fun persist(map: Map<String, Int>) {
        _words.value = map
        val obj = JSONObject()
        for ((k, v) in map) {
            obj.put(k, v)
        }
        prefs.edit().putString(KEY_WORDS_JSON, obj.toString()).apply()
    }

    private fun loadFromDisk(): Map<String, Int> {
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
}
