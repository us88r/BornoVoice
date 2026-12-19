package com.offlinevoice.core.keyboard

/**
 * Pure-Kotlin JSON codecs for dedicated BornoVoice data folders:
 * - `BornoVoice/Clipboard/clipboard.json`
 * - `BornoVoice/Suggestion/suggestion.json`
 */
data class ClipboardBackupData(
    val version: Int = 1,
    val savedAtMs: Long = 0L,
    val items: List<ClipboardItem> = emptyList()
)

data class SuggestionsBackupData(
    val version: Int = 1,
    val savedAtMs: Long = 0L,
    val words: Map<String, Int> = emptyMap(),
    val deletedWords: Set<String> = emptySet()
)

object DataFolderBackupCodecs {

    fun encodeClipboard(data: ClipboardBackupData): String {
        val sb = StringBuilder(2048)
        sb.appendLine("{")
        sb.appendLine("  \"version\": ${data.version},")
        sb.appendLine("  \"savedAtMs\": ${data.savedAtMs},")
        sb.appendLine("  \"pinnedCount\": ${data.items.count { it.isPinned }},")
        sb.appendLine("  \"totalCount\": ${data.items.size},")
        sb.appendLine("  \"items\": [")
        data.items.forEachIndexed { idx, item ->
            val comma = if (idx < data.items.lastIndex) "," else ""
            sb.appendLine(
                "    {\"id\": ${quote(item.id)}, \"text\": ${quote(item.text)}, " +
                    "\"timestampMs\": ${item.timestampMs}, \"isPinned\": ${item.isPinned}}$comma"
            )
        }
        sb.appendLine("  ]")
        sb.appendLine("}")
        return sb.toString()
    }

    /**
     * Guards persisted backup files against accidental wipes (e.g., empty fresh-install state
     * or stale smaller state overwriting a richer `/storage/emulated/0/BornoVoice/` JSON backup).
     */
    fun shouldWriteBackup(
        newItemCount: Int,
        existingItemCount: Int,
        allowShrink: Boolean = false,
        allowCreateEmpty: Boolean = false
    ): Boolean {
        if (newItemCount <= 0) {
            return allowCreateEmpty && existingItemCount <= 0
        }
        if (!allowShrink && existingItemCount > newItemCount) {
            return false
        }
        return true
    }

    fun decodeClipboard(rawJson: String): ClipboardBackupData {
        val cleaned = stripBom(rawJson)
        val root = SimpleJsonParser(cleaned).parseValue() as? Map<*, *>
            ?: throw IllegalArgumentException("Clipboard backup must be a JSON object.")
        val version = root.intOr("version", 1)
        val savedAtMs = root.longOr("savedAtMs", 0L)
        val rawItems = (root["items"] as? List<*>) ?: (root["clipboardHistory"] as? List<*>) ?: emptyList<Any>()
        val items = rawItems.mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            val text = map.stringOr("text", "").trim()
            if (text.isEmpty()) return@mapNotNull null
            val id = map.stringOr("id", "").ifBlank { "clip_${text.hashCode()}" }
            val ts = map.longOr("timestampMs", map.longOr("ts", 0L))
            val pinned = map.boolOr("isPinned", map.boolOr("pinned", false))
            ClipboardItem(id = id, text = text, timestampMs = ts, isPinned = pinned)
        }
        return ClipboardBackupData(version = version, savedAtMs = savedAtMs, items = items)
    }

    fun encodeSuggestions(data: SuggestionsBackupData): String {
        val sb = StringBuilder(2048)
        sb.appendLine("{")
        sb.appendLine("  \"version\": ${data.version},")
        sb.appendLine("  \"savedAtMs\": ${data.savedAtMs},")
        sb.appendLine("  \"wordCount\": ${data.words.size},")
        sb.appendLine("  \"words\": {")
        val sortedWords = data.words.entries.sortedByDescending { it.value }
        sortedWords.forEachIndexed { idx, (word, freq) ->
            val comma = if (idx < sortedWords.lastIndex) "," else ""
            sb.appendLine("    ${quote(word)}: ${freq.coerceAtLeast(1)}$comma")
        }
        sb.appendLine("  },")
        val sortedDeleted = data.deletedWords.sorted()
        sb.append("  \"deletedWords\": [")
        sb.append(sortedDeleted.joinToString(", ") { quote(it) })
        sb.appendLine("]")
        sb.appendLine("}")
        return sb.toString()
    }

    fun decodeSuggestions(rawJson: String): SuggestionsBackupData {
        val cleaned = stripBom(rawJson)
        val root = SimpleJsonParser(cleaned).parseValue() as? Map<*, *>
            ?: throw IllegalArgumentException("Suggestions backup must be a JSON object.")
        val version = root.intOr("version", 1)
        val savedAtMs = root.longOr("savedAtMs", 0L)
        val words = LinkedHashMap<String, Int>()
        val rawWords = (root["words"] as? Map<*, *>) ?: (root["customDictionary"] as? Map<*, *>)
        rawWords?.forEach { (k, v) ->
            val key = (k as? String)?.trim().orEmpty()
            val freq = (v as? Number)?.toInt()?.coerceAtLeast(1) ?: 1
            if (key.length in 1..64) {
                words[key] = freq
            }
        }
        val deletedWords = LinkedHashSet<String>()
        (root["deletedWords"] as? List<*>)?.forEach { item ->
            val w = (item as? String)?.trim().orEmpty()
            if (w.isNotEmpty()) deletedWords.add(w)
        }
        return SuggestionsBackupData(
            version = version,
            savedAtMs = savedAtMs,
            words = words,
            deletedWords = deletedWords
        )
    }

    private fun stripBom(raw: String): String =
        if (raw.startsWith('\uFEFF')) raw.substring(1) else raw

    private fun quote(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append(String.format("\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private fun Map<*, *>.boolOr(key: String, default: Boolean): Boolean =
        (this[key] as? Boolean) ?: default

    private fun Map<*, *>.intOr(key: String, default: Int): Int =
        (this[key] as? Number)?.toInt() ?: default

    private fun Map<*, *>.longOr(key: String, default: Long): Long =
        (this[key] as? Number)?.toLong() ?: default

    private fun Map<*, *>.stringOr(key: String, default: String): String =
        (this[key] as? String) ?: default

    private class SimpleJsonParser(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected char '${src[pos]}' at $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val hex = src.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek() == '-') pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            var isFloat = false
            if (pos < src.length && src[pos] == '.') {
                isFloat = true
                pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            val token = src.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }

        private fun parseLiteral(expected: String, result: Any?): Any? {
            if (src.startsWith(expected, pos)) {
                pos += expected.length
                return result
            }
            throw IllegalArgumentException("Expected '$expected' at $pos")
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun peek(): Char = if (pos < src.length) src[pos] else '\u0000'

        private fun expect(ch: Char) {
            if (pos >= src.length || src[pos] != ch) {
                throw IllegalArgumentException("Expected '$ch' at $pos")
            }
            pos++
        }
    }
}
