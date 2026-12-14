package com.offlinevoice.core.keyboard

/**
 * Pure-Kotlin Unicode Prefix Trie supporting universal prefix matching across
 * letters (A-Z, a-z, Bengali, Arabic, Hindi, etc.), digits (0-9 for phone numbers/dates),
 * and symbols (+, -, /, @, #, _, etc.).
 */
class PrefixTrie {

    data class Entry(
        val word: String,
        val weight: Int,
        val isUserSaved: Boolean = false
    )

    private class Node {
        val children: HashMap<Char, Node> = HashMap(4)
        var entry: Entry? = null
    }

    private val root = Node()

    fun insert(word: String, weight: Int = 1, isUserSaved: Boolean = false) {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return
        val normalized = normalizeKey(trimmed)
        var current = root
        for (i in normalized.indices) {
            val ch = normalized[i]
            current = current.children.getOrPut(ch) { Node() }
        }
        val existing = current.entry
        if (existing == null ||
            (isUserSaved && !existing.isUserSaved) ||
            (isUserSaved == existing.isUserSaved && weight > existing.weight)
        ) {
            current.entry = Entry(word = trimmed, weight = weight, isUserSaved = isUserSaved)
        }
    }

    /**
     * Finds entries whose normalized key starts with [prefix], ordered by user-saved priority
     * first, then descending weight, then shorter exact completion first.
     */
    fun searchPrefix(
        prefix: String,
        limit: Int = 12,
        isBlocked: (String) -> Boolean = { false }
    ): List<Entry> {
        val clean = prefix.trim()
        if (clean.isEmpty() || limit <= 0) return emptyList()
        val normalized = normalizeKey(clean)

        var node: Node? = root
        for (i in normalized.indices) {
            node = node?.children?.get(normalized[i]) ?: return emptyList()
        }
        val startNode = node ?: return emptyList()

        val collected = ArrayList<Entry>(limit * 3)
        val maxCollect = (limit * 8).coerceAtLeast(32)
        collectEntries(startNode, collected, maxCollect, isBlocked)

        if (collected.isEmpty()) return emptyList()
        collected.sortWith(
            compareByDescending<Entry> { it.isUserSaved }
                .thenByDescending { it.weight }
                .thenBy { it.word.length }
                .thenBy { it.word }
        )
        return collected.take(limit)
    }

    private fun collectEntries(
        node: Node,
        out: MutableList<Entry>,
        maxCollect: Int,
        isBlocked: (String) -> Boolean
    ) {
        if (out.size >= maxCollect) return
        node.entry?.let { entry ->
            if (!isBlocked(entry.word)) {
                out.add(entry)
            }
        }
        if (out.size >= maxCollect) return
        for (child in node.children.values) {
            collectEntries(child, out, maxCollect, isBlocked)
            if (out.size >= maxCollect) return
        }
    }

    companion object {
        fun normalizeKey(text: String): String {
            val sb = StringBuilder(text.length)
            for (ch in text) {
                sb.append(if (ch in 'A'..'Z') ch + 32 else ch.lowercaseChar())
            }
            return sb.toString()
        }
    }
}
