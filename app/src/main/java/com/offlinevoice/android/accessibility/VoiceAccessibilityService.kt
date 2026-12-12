package com.offlinevoice.android.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.offlinevoice.android.util.ClipboardHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * AccessibilityService enabling direct offline text insertion from the Floating Mic Bubble
 * into the currently focused editable field across any Android application.
 */
class VoiceAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "VoiceAccessibilitySvc"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        @Volatile
        private var instanceRef: WeakReference<VoiceAccessibilityService>? = null

        /**
         * Inserts [text] into the currently focused editable input field using
         * [AccessibilityNodeInfo.ACTION_SET_TEXT] (preserving cursor selection) or
         * [AccessibilityNodeInfo.ACTION_PASTE] as fallback.
         *
         * @return true if text was inserted into an active text field, false otherwise.
         */
        fun insertTextIntoFocusedField(context: Context, text: String): Boolean {
            if (text.isBlank()) return false
            val service = instanceRef?.get() ?: return false
            return service.performInsert(context, text)
        }
    }

    @Volatile
    private var lastFocusedEditableNode: AccessibilityNodeInfo? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        _isRunning.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> {
                val source = event.source ?: return
                if (source.isEditable) {
                    replaceTrackedNode(source)
                }
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                if (focused != null && focused.isEditable) {
                    replaceTrackedNode(focused)
                }
            }
        }
    }

    override fun onInterrupt() {
        // No ongoing speech synthesis to interrupt.
    }

    override fun onDestroy() {
        super.onDestroy()
        _isRunning.value = false
        instanceRef = null
        clearTrackedNode()
    }

    private fun replaceTrackedNode(node: AccessibilityNodeInfo) {
        synchronized(this) {
            lastFocusedEditableNode = node
        }
    }

    private fun clearTrackedNode() {
        synchronized(this) {
            lastFocusedEditableNode = null
        }
    }

    private fun resolveTargetEditableNode(): AccessibilityNodeInfo? {
        // 1. Prefer the live input-focused node in the active window
        val activeFocus = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (activeFocus != null && activeFocus.isEditable) {
            return activeFocus
        }

        // 2. Scan active interactive windows for a focused editable node (helpful with overlays)
        try {
            for (window in windows) {
                val focus = window.root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                if (focus != null && focus.isEditable) {
                    return focus
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to inspect interactive windows: ${e.message}")
        }

        // 3. Fall back to last focused editable node if still refreshable
        val tracked = synchronized(this) { lastFocusedEditableNode }
        if (tracked != null && tracked.refresh() && tracked.isEditable) {
            return tracked
        }
        return null
    }

    private fun performInsert(context: Context, text: String): Boolean {
        val node = resolveTargetEditableNode() ?: return false
        return try {
            val isHint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.isShowingHintText
            } else {
                false
            }
            val existing = if (isHint) "" else (node.text?.toString().orEmpty())
            val selStart = node.textSelectionStart
            val selEnd = node.textSelectionEnd

            val newText = if (selStart in 0..existing.length && selEnd in selStart..existing.length) {
                val prefix = existing.substring(0, selStart)
                val suffix = existing.substring(selEnd)
                val spacer = if (prefix.isNotEmpty() && !prefix.last().isWhitespace()) " " else ""
                prefix + spacer + text + suffix
            } else {
                val spacer = if (existing.isNotEmpty() && !existing.last().isWhitespace()) " " else ""
                existing + spacer + text
            }

            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
            }
            val setOk = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (setOk) {
                // Move cursor to end of newly inserted text when supported
                val cursorPos = if (selStart in 0..existing.length && selEnd in selStart..existing.length) {
                    val prefix = existing.substring(0, selStart)
                    val spacerLen = if (prefix.isNotEmpty() && !prefix.last().isWhitespace()) 1 else 0
                    selStart + spacerLen + text.length
                } else {
                    newText.length
                }
                val selArgs = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursorPos)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursorPos)
                }
                node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
                true
            } else {
                // Fallback to Clipboard + ACTION_PASTE for custom editors/WebViews
                ClipboardHelper.copyText(context, "BornoVoice", text)
                node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Accessibility text insertion failed: ${e.message}")
            false
        }
    }
}
