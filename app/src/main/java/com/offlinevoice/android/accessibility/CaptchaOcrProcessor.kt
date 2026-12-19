package com.offlinevoice.android.accessibility

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.offlinevoice.core.keyboard.CaptchaSolution
import com.offlinevoice.core.keyboard.CaptchaSolver
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * On-device ML Kit OCR helper that reads math expressions and case-sensitive alphanumeric
 * captcha text directly from an in-memory [Bitmap] without saving screenshots or using network.
 *
 * Supports targeted cropping around WebView/Chrome captcha image bounds (with 2x upscaling for
 * small distorted fonts) plus full-content fallback excluding system status/IME bars.
 */
class CaptchaOcrProcessor {
    companion object {
        private const val TAG = "CaptchaOcrProcessor"
        private const val SMALL_CROP_UPSCALE_THRESHOLD_PX = 240
    }

    private val recognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizeLines(bitmap: Bitmap): List<String> = suspendCancellableCoroutine { cont ->
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    val lines = mutableListOf<String>()
                    for (block in visionText.textBlocks) {
                        for (line in block.lines) {
                            val trimmed = line.text.trim()
                            if (trimmed.isNotEmpty()) {
                                lines.add(trimmed)
                            }
                        }
                    }
                    if (cont.isActive) cont.resume(lines)
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "OCR failed: ${e.message}")
                    if (cont.isActive) cont.resume(emptyList())
                }
        } catch (e: Exception) {
            Log.w(TAG, "OCR error: ${e.message}")
            if (cont.isActive) cont.resume(emptyList())
        }
    }

    suspend fun analyzeBitmapForCaptcha(
        bitmap: Bitmap,
        hasCaptchaContext: Boolean,
        candidateRegions: List<Rect> = emptyList(),
        contentBounds: Rect? = null,
        screenWidth: Int = bitmap.width,
        screenHeight: Int = bitmap.height
    ): CaptchaSolution? {
        // 1. Try targeted crops around candidate captcha <img> / ImageView nodes first
        for (region in candidateRegions.take(3)) {
            val cropped = cropAndUpscaleSafely(
                source = bitmap,
                screenRect = region,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
                paddingPx = 10
            ) ?: continue
            val result = try {
                val lines = recognizeLines(cropped)
                if (lines.isEmpty()) {
                    null
                } else {
                    CaptchaSolver.findBestCaptchaInScreenText(
                        screenTexts = lines,
                        hasCaptchaContext = true
                    ) ?: CaptchaSolver.extractTextCaptcha(lines, hasCaptchaContext = true)
                }
            } finally {
                if (cropped !== bitmap && !cropped.isRecycled) cropped.recycle()
            }
            if (result != null) return result
        }

        // 2. Fallback to the active non-IME content region (excludes status bar, toolbar, and keyboard)
        val regionBitmap = if (contentBounds != null && !contentBounds.isEmpty) {
            cropAndUpscaleSafely(
                source = bitmap,
                screenRect = contentBounds,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
                paddingPx = 0
            ) ?: bitmap
        } else {
            bitmap
        }

        return try {
            val lines = recognizeLines(regionBitmap)
            if (lines.isEmpty()) return null
            val detectedContext = hasCaptchaContext || CaptchaSolver.hasCaptchaContext(lines)
            CaptchaSolver.findBestCaptchaInScreenText(
                screenTexts = lines,
                hasCaptchaContext = detectedContext
            )
        } finally {
            if (regionBitmap !== bitmap && !regionBitmap.isRecycled) regionBitmap.recycle()
        }
    }

    private fun cropAndUpscaleSafely(
        source: Bitmap,
        screenRect: Rect,
        screenWidth: Int,
        screenHeight: Int,
        paddingPx: Int
    ): Bitmap? {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
        if (screenWidth <= 0 || screenHeight <= 0) return null

        val scaleX = source.width.toFloat() / screenWidth.toFloat()
        val scaleY = source.height.toFloat() / screenHeight.toFloat()

        val left = ((screenRect.left - paddingPx) * scaleX).toInt().coerceIn(0, source.width - 1)
        val top = ((screenRect.top - paddingPx) * scaleY).toInt().coerceIn(0, source.height - 1)
        val right = ((screenRect.right + paddingPx) * scaleX).toInt().coerceIn(left + 1, source.width)
        val bottom = ((screenRect.bottom + paddingPx) * scaleY).toInt().coerceIn(top + 1, source.height)
        val width = right - left
        val height = bottom - top
        if (width < 24 || height < 16) return null

        return try {
            val cropped = Bitmap.createBitmap(source, left, top, width, height)
            // Upscale small captcha image crops so ML Kit recognizes distorted letters/digits sharply
            if (height < SMALL_CROP_UPSCALE_THRESHOLD_PX && width < 720) {
                val factor = (SMALL_CROP_UPSCALE_THRESHOLD_PX.toFloat() / height.toFloat()).coerceIn(1.5f, 3.0f)
                val targetW = (width * factor).toInt().coerceAtMost(1400)
                val targetH = (height * factor).toInt().coerceAtMost(600)
                val scaled = Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
                if (scaled !== cropped) cropped.recycle()
                scaled
            } else {
                cropped
            }
        } catch (e: Exception) {
            Log.w(TAG, "Crop failed: ${e.message}")
            null
        }
    }

    fun close() {
        runCatching { recognizer.close() }
    }
}
