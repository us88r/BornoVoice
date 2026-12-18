package com.offlinevoice.android.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.offlinevoice.android.BornoVoiceApplication
import com.offlinevoice.core.keyboard.CaptchaSolution
import com.offlinevoice.core.keyboard.CaptchaSolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import kotlin.coroutines.resume

/**
 * Dedicated AccessibilityService for BornoVoice that provides:
 * - On-device screen text reading (`canRetrieveWindowContent="true"`)
 * - On-demand image captcha OCR via [ScreenReadingProjectionService] (`MediaProjection`)
 *   or Android 11+ `AccessibilityService.takeScreenshot()`
 * - Math captcha calculation & case-sensitive alphanumeric captcha extraction
 * - Exact text filling via `ACTION_SET_TEXT` / `ACTION_PASTE` fallback when needed
 *
 * Strictly ignores our own keyboard package, keeps zero persistent screen logs,
 * and performs all analysis locally on-device.
 */
class BornoAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "BornoAccessibility"
        private const val MAX_TRAVERSED_NODES = 220
        private const val EVENT_DEBOUNCE_MS = 320L
        private const val OCR_COOLDOWN_MS = 2_500L

        @Volatile
        private var serviceRef: WeakReference<BornoAccessibilityService>? = null

        fun getInstance(): BornoAccessibilityService? = serviceRef?.get()

        fun isConnected(): Boolean = serviceRef?.get() != null
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ocrProcessor = CaptchaOcrProcessor()
    private var scanJob: Job? = null
    private var lastOcrTimestampMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceRef = WeakReference(this)
        BornoVoiceApplication.container(this).screenCaptchaStore.setAccessibilityConnected(true)
        Log.i(TAG, "BornoAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        // Ignore our own BornoVoice app / keyboard UI so we never read our own suggestion strip
        if (pkg == packageName) return

        val eventType = event.eventType
        if (eventType != AccessibilityEvent.TYPE_VIEW_FOCUSED &&
            eventType != AccessibilityEvent.TYPE_VIEW_CLICKED &&
            eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }

        val focusedCaptcha = eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED &&
            isNodeLikelyCaptchaField(event.source)

        scheduleScreenScan(
            allowOcrFallback = focusedCaptcha,
            debounceMs = if (focusedCaptcha) 80L else EVENT_DEBOUNCE_MS
        )
    }

    override fun onInterrupt() {
        scanJob?.cancel()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        markDisconnected()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        markDisconnected()
        scanJob?.cancel()
        ocrProcessor.close()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun markDisconnected() {
        if (serviceRef?.get() === this) {
            serviceRef = null
        }
        runCatching {
            BornoVoiceApplication.container(this).screenCaptchaStore.setAccessibilityConnected(false)
        }
    }

    /**
     * Triggers an immediate on-device scan of the active window text and (when enabled/needed)
     * captures a single screen frame for ML Kit OCR to solve math or text captchas.
     */
    fun requestManualScreenScan(onResult: (CaptchaSolution?) -> Unit = {}) {
        scanJob?.cancel()
        scanJob = serviceScope.launch {
            val result = performScreenScan(allowOcrFallback = true, forceOcr = true)
            onResult(result)
        }
    }

    /**
     * Attempts to fill exact case-sensitive [text] directly into the currently focused editable
     * input node using `ACTION_SET_TEXT` first, then `ACTION_PASTE` as fallback.
     */
    fun fillTextIntoFocusedField(text: String): Boolean {
        if (text.isEmpty()) return false
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return try {
            if (!focused.isEditable) return false
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            val setOk = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (setOk) return true

            // Fallback: copy exact case-sensitive string and trigger ACTION_PASTE
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            val previous = clipboard.primaryClip
            clipboard.setPrimaryClip(ClipData.newPlainText("captcha", text))
            val pasted = focused.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            if (previous != null && pasted) {
                serviceScope.launch {
                    delay(250L)
                    runCatching { clipboard.setPrimaryClip(previous) }
                }
            }
            pasted
        } catch (e: Exception) {
            Log.w(TAG, "fillTextIntoFocusedField failed: ${e.message}")
            false
        } finally {
            @Suppress("DEPRECATION")
            focused.recycle()
        }
    }

    private fun scheduleScreenScan(allowOcrFallback: Boolean, debounceMs: Long) {
        scanJob?.cancel()
        scanJob = serviceScope.launch {
            delay(debounceMs)
            performScreenScan(allowOcrFallback = allowOcrFallback, forceOcr = false)
        }
    }

    private suspend fun performScreenScan(
        allowOcrFallback: Boolean,
        forceOcr: Boolean
    ): CaptchaSolution? {
        val store = BornoVoiceApplication.container(this).screenCaptchaStore
        val snapshot = withContext(Dispatchers.Default) {
            collectActiveWindowText()
        }
        val hasContext = snapshot.hasCaptchaField || CaptchaSolver.hasCaptchaContext(snapshot.texts)

        // Step 1: Fast zero-overhead Accessibility node text inspection
        val textResult = withContext(Dispatchers.Default) {
            CaptchaSolver.findBestCaptchaInScreenText(
                screenTexts = snapshot.texts,
                hasCaptchaContext = hasContext
            )
        }
        if (textResult != null && !forceOcr) {
            store.publishCaptcha(textResult)
            return textResult
        }

        // Step 2: On-device ML Kit OCR fallback when a captcha image is present
        val now = System.currentTimeMillis()
        val canRunOcr = allowOcrFallback && (forceOcr || (hasContext && (now - lastOcrTimestampMs) >= OCR_COOLDOWN_MS))
        if (canRunOcr) {
            lastOcrTimestampMs = now
            val frame = captureScreenBitmapForOcr()
            if (frame != null) {
                val ocrResult = try {
                    ocrProcessor.analyzeBitmapForCaptcha(frame, hasCaptchaContext = hasContext)
                } finally {
                    if (!frame.isRecycled) frame.recycle()
                }
                if (ocrResult != null) {
                    store.publishCaptcha(ocrResult)
                    return ocrResult
                }
            }
        }

        if (textResult != null) {
            store.publishCaptcha(textResult)
            return textResult
        }
        return null
    }

    private suspend fun captureScreenBitmapForOcr(): Bitmap? {
        // Prefer MediaProjection frame when active (works on Android 7+)
        if (ScreenReadingProjectionService.isProjectionActive()) {
            val projected = withContext(Dispatchers.Default) {
                ScreenReadingProjectionService.captureSingleFrameBitmap()
            }
            if (projected != null) return projected
        }
        // Fallback to native Android 11+ AccessibilityService.takeScreenshot()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return takeAccessibilityScreenshotBitmap()
        }
        return null
    }

    private suspend fun takeAccessibilityScreenshotBitmap(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return suspendCancellableCoroutine { cont ->
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val bmp = try {
                                val hw = Bitmap.wrapHardwareBuffer(
                                    screenshot.hardwareBuffer,
                                    screenshot.colorSpace
                                )
                                val software = hw?.copy(Bitmap.Config.ARGB_8888, false)
                                hw?.recycle()
                                software
                            } catch (e: Exception) {
                                Log.w(TAG, "Screenshot bitmap conversion failed: ${e.message}")
                                null
                            } finally {
                                screenshot.hardwareBuffer.close()
                            }
                            if (cont.isActive) cont.resume(bmp)
                        }

                        override fun onFailure(errorCode: Int) {
                            Log.d(TAG, "takeScreenshot failed with error code $errorCode")
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                )
            } catch (e: Exception) {
                Log.w(TAG, "takeScreenshot exception: ${e.message}")
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private data class WindowTextSnapshot(
        val texts: List<String>,
        val hasCaptchaField: Boolean
    )

    private fun collectActiveWindowText(): WindowTextSnapshot {
        val root = rootInActiveWindow ?: return WindowTextSnapshot(emptyList(), false)
        val texts = mutableListOf<String>()
        var hasCaptchaField = false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_TRAVERSED_NODES) {
            val node = queue.removeFirst()
            visited++
            val pkg = node.packageName?.toString().orEmpty()
            if (pkg == packageName) continue

            val nodeText = node.text?.toString()?.trim().orEmpty()
            val contentDesc = node.contentDescription?.toString()?.trim().orEmpty()
            val hintText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()?.trim().orEmpty()
            } else {
                ""
            }
            val viewId = node.viewIdResourceName?.trim().orEmpty()

            if (!node.isPassword) {
                if (nodeText.isNotEmpty() && nodeText.length <= 160) {
                    texts.add(nodeText)
                }
                if (contentDesc.isNotEmpty() && contentDesc.length <= 160 && contentDesc != nodeText) {
                    texts.add(contentDesc)
                }
                if (hintText.isNotEmpty() && hintText.length <= 100 && hintText != nodeText) {
                    texts.add(hintText)
                }
            }

            if (!hasCaptchaField && node.isEditable) {
                hasCaptchaField = CaptchaSolver.isCaptchaField(
                    hintText = hintText,
                    labelText = nodeText,
                    contentDescription = contentDesc,
                    viewIdResourceName = viewId
                )
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return WindowTextSnapshot(texts = texts, hasCaptchaField = hasCaptchaField)
    }

    private fun isNodeLikelyCaptchaField(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        val hintText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString()
        } else {
            null
        }
        return CaptchaSolver.isCaptchaField(
            hintText = hintText,
            labelText = node.text?.toString(),
            contentDescription = node.contentDescription?.toString(),
            viewIdResourceName = node.viewIdResourceName
        )
    }
}
