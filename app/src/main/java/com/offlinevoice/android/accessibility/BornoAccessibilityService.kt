package com.offlinevoice.android.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.offlinevoice.android.BornoVoiceApplication
import com.offlinevoice.core.keyboard.CaptchaSolution
import com.offlinevoice.core.keyboard.CaptchaSolver
import com.offlinevoice.core.keyboard.OtpDetector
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
 * - Multi-window & WebView/Chrome-safe screen text reading (`windows` + `rootInActiveWindow`)
 * - Sibling/ancestor context detection for captcha input fields (no fragile view IDs required)
 * - Explicit OTP field guard so screen text is NEVER auto-filled into OTP boxes
 * - Targeted image-region OCR via [ScreenReadingProjectionService] (`MediaProjection`)
 *   or Android 11+ `AccessibilityService.takeScreenshot()`
 * - Exact case-sensitive text filling via `ACTION_SET_TEXT` / `ACTION_PASTE` fallback
 */
class BornoAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "BornoAccessibility"
        private const val MAX_TRAVERSED_NODES = 800
        private const val EVENT_DEBOUNCE_MS = 280L
        private const val OCR_COOLDOWN_MS = 1_800L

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
        if (pkg == packageName) return

        val eventType = event.eventType
        if (eventType != AccessibilityEvent.TYPE_VIEW_FOCUSED &&
            eventType != AccessibilityEvent.TYPE_VIEW_CLICKED &&
            eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }

        val sourceNode = event.source
        val isEditableInteraction = (eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED ||
            eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) &&
            (sourceNode?.isEditable == true)
        val focusedCaptcha = isEditableInteraction && isNodeLikelyCaptchaField(sourceNode)
        val focusedOtp = isEditableInteraction && isNodeLikelyOtpField(sourceNode)

        if (focusedOtp) {
            // Never run captcha scraping/OCR while the user is focused on an OTP input field
            return
        }

        val shouldAllowOcr = focusedCaptcha || isEditableInteraction
        scheduleScreenScan(
            allowOcrFallback = shouldAllowOcr,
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
     * Triggers an immediate on-device scan of all visible app/WebView windows and runs
     * targeted ML Kit OCR on captcha image regions when needed.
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
     * input node across any active app/WebView window using `ACTION_SET_TEXT` first, then
     * `ACTION_PASTE` as fallback.
     */
    fun fillTextIntoFocusedField(text: String): Boolean {
        if (text.isEmpty()) return false
        val focused = findFocusedInputNodeAcrossWindows() ?: return false
        return try {
            if (!focused.isEditable) return false
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            val setOk = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (setOk) return true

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
            collectActiveWindowsSnapshot()
        }

        // Guard: if the currently focused box is clearly an OTP box, never publish captcha text
        if (snapshot.isOtpFieldFocused && !forceOcr) {
            return null
        }

        val hasContext = snapshot.hasCaptchaField || CaptchaSolver.hasCaptchaContext(snapshot.texts)

        // Step 1: Fast Accessibility node tree text inspection
        val textResult = withContext(Dispatchers.Default) {
            if (!hasContext) {
                // Without captcha context, only accept explicit equations like "13 + 19 = ?"
                CaptchaSolver.findBestCaptchaInScreenText(
                    screenTexts = snapshot.texts,
                    hasCaptchaContext = false
                )
            } else {
                CaptchaSolver.findBestCaptchaInScreenText(
                    screenTexts = snapshot.texts,
                    hasCaptchaContext = true
                )
            }
        }
        if (textResult != null && !forceOcr) {
            store.publishCaptcha(textResult)
            return textResult
        }

        // Step 2: Targeted on-device ML Kit OCR for image-based captchas (e.g., NPCI Aadhaar portal)
        val now = System.currentTimeMillis()
        val canRunOcr = allowOcrFallback &&
            (forceOcr || (hasContext && (now - lastOcrTimestampMs) >= OCR_COOLDOWN_MS))
        if (canRunOcr) {
            lastOcrTimestampMs = now
            val frame = captureScreenBitmapForOcr()
            if (frame != null) {
                val (screenW, screenH) = getDisplaySize()
                val ocrResult = try {
                    ocrProcessor.analyzeBitmapForCaptcha(
                        bitmap = frame,
                        hasCaptchaContext = hasContext,
                        candidateRegions = snapshot.candidateImageBounds,
                        contentBounds = snapshot.contentBoundsAboveIme,
                        screenWidth = screenW,
                        screenHeight = screenH
                    )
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
        if (ScreenReadingProjectionService.isProjectionActive()) {
            var projected = withContext(Dispatchers.Default) {
                ScreenReadingProjectionService.captureSingleFrameBitmap()
            }
            if (projected == null) {
                // Wait briefly for ImageReader to buffer a fresh frame
                delay(60L)
                projected = withContext(Dispatchers.Default) {
                    ScreenReadingProjectionService.captureSingleFrameBitmap()
                }
            }
            if (projected != null) return projected
        }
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
        val hasCaptchaField: Boolean,
        val isOtpFieldFocused: Boolean,
        val candidateImageBounds: List<Rect>,
        val contentBoundsAboveIme: Rect?
    )

    private fun findFocusedInputNodeAcrossWindows(): AccessibilityNodeInfo? {
        val windowRoots = getApplicationWindowRoots()
        for ((root, _) in windowRoots) {
            val focused = runCatching { root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
            if (focused != null) return focused
        }
        return rootInActiveWindow?.let { root ->
            runCatching { root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
        }
    }

    /**
     * Collects all interactive non-IME application window roots so Chrome/WebView content is
     * traversed even when a toolbar or split window temporarily holds focus.
     */
    private fun getApplicationWindowRoots(): List<Pair<AccessibilityNodeInfo, Rect>> {
        val result = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()
        val allWindows = runCatching { windows }.getOrNull().orEmpty()
        for (win in allWindows) {
            if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = runCatching { win.root }.getOrNull() ?: continue
            if (root.packageName?.toString() == packageName) continue
            val bounds = Rect()
            win.getBoundsInScreen(bounds)
            result.add(root to bounds)
        }
        if (result.isEmpty()) {
            val fallback = rootInActiveWindow
            if (fallback != null && fallback.packageName?.toString() != packageName) {
                val bounds = Rect()
                fallback.getBoundsInScreen(bounds)
                result.add(fallback to bounds)
            }
        }
        return result
    }

    private fun resolveImeTopY(screenHeight: Int): Int {
        val allWindows = runCatching { windows }.getOrNull().orEmpty()
        for (win in allWindows) {
            if (win.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                val rect = Rect()
                win.getBoundsInScreen(rect)
                if (rect.top > 0 && rect.top < screenHeight) {
                    return rect.top
                }
            }
        }
        return screenHeight
    }

    private fun collectActiveWindowsSnapshot(): WindowTextSnapshot {
        val (screenW, screenH) = getDisplaySize()
        val imeTopY = resolveImeTopY(screenH)
        val appRoots = getApplicationWindowRoots()
        if (appRoots.isEmpty()) {
            return WindowTextSnapshot(emptyList(), false, false, emptyList(), null)
        }

        val texts = mutableListOf<String>()
        val captchaHintedImages = mutableListOf<Rect>()
        val otherCaptchaAreaImages = mutableListOf<Rect>()
        var hasCaptchaField = false
        var isOtpFieldFocused = false
        var focusedNodeBounds: Rect? = null
        var contentTop = 0
        var contentBottom = imeTopY

        for ((root, winBounds) in appRoots) {
            if (!winBounds.isEmpty) {
                contentTop = contentTop.coerceAtLeast(winBounds.top)
                contentBottom = minOf(contentBottom, winBounds.bottom.coerceAtLeast(contentTop + 1))
            }

            val focused = runCatching { root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
            if (focused != null) {
                if (isNodeLikelyOtpField(focused)) {
                    isOtpFieldFocused = true
                }
                if (isNodeLikelyCaptchaField(focused)) {
                    hasCaptchaField = true
                }
                val fRect = Rect()
                focused.getBoundsInScreen(fRect)
                if (!fRect.isEmpty) {
                    focusedNodeBounds = fRect
                }
            }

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
                val className = node.className?.toString().orEmpty()

                if (!node.isPassword && !node.isEditable) {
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
                    hasCaptchaField = isNodeLikelyCaptchaField(node)
                }

                // Collect candidate captcha image bounds (handles WebView <img> & native ImageView)
                val isImageNode = className.contains("Image", ignoreCase = true) ||
                    className.contains("img", ignoreCase = true) ||
                    viewId.contains("captcha", ignoreCase = true) ||
                    CaptchaSolver.isLikelyCaptchaImageHint(contentDesc, viewId, nodeText)
                if (isImageNode) {
                    val rect = Rect()
                    node.getBoundsInScreen(rect)
                    val validSize = rect.width() in 60..(screenW * 9 / 10) &&
                        rect.height() in 24..(screenH / 4) &&
                        rect.bottom <= imeTopY + 24 &&
                        rect.top >= 0
                    if (validSize) {
                        if (CaptchaSolver.isLikelyCaptchaImageHint(contentDesc, viewId, nodeText)) {
                            captchaHintedImages.add(rect)
                        } else {
                            otherCaptchaAreaImages.add(rect)
                        }
                    }
                }

                val childCount = node.childCount
                for (i in 0 until childCount) {
                    node.getChild(i)?.let { queue.add(it) }
                }
            }
        }

        // Prioritize explicitly labeled captcha images, then images closest to the focused captcha input
        val prioritizedImages = if (captchaHintedImages.isNotEmpty()) {
            captchaHintedImages
        } else if (focusedNodeBounds != null && otherCaptchaAreaImages.isNotEmpty()) {
            val fx = focusedNodeBounds.centerX()
            val fy = focusedNodeBounds.centerY()
            otherCaptchaAreaImages
                .filter { img -> img.centerY() <= fy + 260 && kotlin.math.abs(img.centerY() - fy) <= 520 }
                .sortedBy { img -> kotlin.math.abs(img.centerY() - fy) + kotlin.math.abs(img.centerX() - fx) / 2 }
        } else {
            emptyList()
        }

        val safeContentBounds = Rect(
            0,
            contentTop.coerceIn(0, (screenH - 100).coerceAtLeast(0)),
            screenW,
            contentBottom.coerceIn(100, screenH)
        )

        return WindowTextSnapshot(
            texts = texts,
            hasCaptchaField = hasCaptchaField,
            isOtpFieldFocused = isOtpFieldFocused,
            candidateImageBounds = prioritizedImages,
            contentBoundsAboveIme = safeContentBounds
        )
    }

    /**
     * Checks both the node's own metadata and nearby parent/sibling labels so WebView forms
     * with bare `<input>` nodes are detected reliably without fragile view IDs.
     */
    private fun isNodeLikelyCaptchaField(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        if (isNodeLikelyOtpField(node)) return false

        val hintText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString()
        } else {
            null
        }
        if (CaptchaSolver.isCaptchaField(
                hintText = hintText,
                labelText = node.text?.toString(),
                contentDescription = node.contentDescription?.toString(),
                viewIdResourceName = node.viewIdResourceName
            )
        ) {
            return true
        }

        // Inspect immediate parent and sibling labels (common HTML <label> + <input> pattern)
        val parent = runCatching { node.parent }.getOrNull() ?: return false
        val siblingTexts = mutableListOf<String>()
        parent.text?.toString()?.takeIf { it.isNotBlank() }?.let { siblingTexts.add(it) }
        parent.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { siblingTexts.add(it) }
        val maxSiblings = parent.childCount.coerceAtMost(8)
        for (i in 0 until maxSiblings) {
            val sibling = runCatching { parent.getChild(i) }.getOrNull() ?: continue
            if (sibling == node) continue
            sibling.text?.toString()?.takeIf { it.isNotBlank() && it.length <= 80 }?.let { siblingTexts.add(it) }
            sibling.contentDescription?.toString()?.takeIf { it.isNotBlank() && it.length <= 80 }?.let { siblingTexts.add(it) }
        }
        if (siblingTexts.isEmpty()) return false
        val joined = siblingTexts.joinToString(" ")
        return CaptchaSolver.isCaptchaField(labelText = joined)
    }

    private fun isNodeLikelyOtpField(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        val hintText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString()
        } else {
            null
        }
        return OtpDetector.isOtpField(
            inputType = node.inputType,
            hintText = hintText,
            labelText = node.contentDescription?.toString(),
            fieldName = node.viewIdResourceName
        )
    }

    @Suppress("DEPRECATION")
    private fun getDisplaySize(): Pair<Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            wm.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }
}
