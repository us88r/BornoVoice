package com.offlinevoice.android.data

import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import com.offlinevoice.core.keyboard.ClipboardItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Local persistent clipboard history store with UNLIMITED pinned items and up to 50 recent unpinned clips.
 * Actively monitors [ClipboardManager] and updates both the Main App and VoiceKeyboardIME.
 */
class ClipboardHistoryStore(context: Context) {

    companion object {
        private const val TAG = "ClipboardHistoryStore"
        private const val PREFS_NAME = "borno_voice_clipboard_history"
        private const val KEY_ITEMS = "clipboard_items_json"
        const val MAX_UNPINNED_ITEMS = 50
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val clipboardManager =
        appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    private val _items = MutableStateFlow(loadFromDisk())
    val items: StateFlow<List<ClipboardItem>> = _items.asStateFlow()

    private val listener = ClipboardManager.OnPrimaryClipChangedListener {
        syncSystemClipboard()
    }

    init {
        try {
            clipboardManager?.addPrimaryClipChangedListener(listener)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to attach clipboard listener: ${e.message}")
        }
    }

    fun syncSystemClipboard() {
        try {
            val clip = clipboardManager?.primaryClip ?: return
            if (clip.itemCount <= 0) return
            val text = clip.getItemAt(0)?.coerceToText(appContext)?.toString()?.trim()
            if (!text.isNullOrEmpty()) {
                addClip(text)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Clipboard sync skipped: ${e.message}")
        }
    }

    fun addClip(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return

        synchronized(this) {
            val current = _items.value.toMutableList()
            val existingIdx = current.indexOfFirst { it.text == text }
            val wasPinned = if (existingIdx >= 0) current.removeAt(existingIdx).isPinned else false

            val newItem = ClipboardItem(
                id = UUID.randomUUID().toString(),
                text = text,
                timestampMs = System.currentTimeMillis(),
                isPinned = wasPinned
            )
            current.add(0, newItem)

            // Keep ALL pinned items (unlimited) first, followed by up to MAX_UNPINNED_ITEMS recent clips
            val sorted = sortAndTrim(current)
            persist(sorted)
        }
    }

    fun togglePin(id: String) {
        synchronized(this) {
            val updated = _items.value.map { item ->
                if (item.id == id) item.copy(isPinned = !item.isPinned) else item
            }
            persist(sortAndTrim(updated))
        }
    }

    fun deleteClip(id: String) {
        synchronized(this) {
            val updated = _items.value.filterNot { it.id == id }
            persist(updated)
        }
    }

    fun clearUnpinned() {
        synchronized(this) {
            val remaining = _items.value.filter { it.isPinned }
            persist(remaining)
        }
    }

    fun replaceAll(restoredItems: List<ClipboardItem>, syncDisk: Boolean = true) {
        synchronized(this) {
            val sanitized = restoredItems.filter { it.text.isNotBlank() }
            persist(sortAndTrim(sanitized), syncDisk = syncDisk)
        }
    }

    fun mergeAll(restoredItems: List<ClipboardItem>, syncDisk: Boolean = true) {
        synchronized(this) {
            val merged = LinkedHashMap<String, ClipboardItem>()
            for (item in _items.value + restoredItems) {
                val text = item.text.trim()
                if (text.isEmpty()) continue
                val existing = merged[text]
                if (existing == null) {
                    merged[text] = item.copy(text = text)
                } else {
                    merged[text] = existing.copy(
                        id = if (existing.id.isNotBlank()) existing.id else item.id,
                        timestampMs = maxOf(existing.timestampMs, item.timestampMs),
                        isPinned = existing.isPinned || item.isPinned
                    )
                }
            }
            persist(sortAndTrim(merged.values.toList()), syncDisk = syncDisk)
        }
    }

    private fun sortAndTrim(list: List<ClipboardItem>): List<ClipboardItem> {
        val pinned = list.filter { it.isPinned }.sortedByDescending { it.timestampMs }
        val unpinned = list.filterNot { it.isPinned }.sortedByDescending { it.timestampMs }
        // Unlimited pinned items are always preserved without any cap
        return pinned + unpinned.take(MAX_UNPINNED_ITEMS)
    }

    private fun persist(list: List<ClipboardItem>, syncDisk: Boolean = false) {
        _items.value = list
        val arr = JSONArray()
        for (item in list) {
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("text", item.text)
            obj.put("ts", item.timestampMs)
            obj.put("pinned", item.isPinned)
            arr.put(obj)
        }
        val editor = prefs.edit().putString(KEY_ITEMS, arr.toString())
        if (syncDisk) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    private fun loadFromDisk(): List<ClipboardItem> {
        val raw = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<ClipboardItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    ClipboardItem(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        text = obj.optString("text", ""),
                        timestampMs = obj.optLong("ts", 0L),
                        isPinned = obj.optBoolean("pinned", false)
                    )
                )
            }
            sortAndTrim(list.filter { it.text.isNotEmpty() })
        } catch (e: Exception) {
            Log.w(TAG, "Failed parsing clipboard history: ${e.message}")
            emptyList()
        }
    }
}
