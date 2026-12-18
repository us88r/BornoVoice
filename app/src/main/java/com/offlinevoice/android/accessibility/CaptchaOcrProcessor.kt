package com.offlinevoice.android.accessibility

import android.graphics.Bitmap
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
 */
class CaptchaOcrProcessor {
    companion object {
        private const val TAG = "CaptchaOcrProcessor"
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
        hasCaptchaContext: Boolean
    ): CaptchaSolution? {
        val lines = recognizeLines(bitmap)
        if (lines.isEmpty()) return null
        val detectedContext = hasCaptchaContext || CaptchaSolver.hasCaptchaContext(lines)
        return CaptchaSolver.findBestCaptchaInScreenText(
            screenTexts = lines,
            hasCaptchaContext = detectedContext
        )
    }

    fun close() {
        runCatching { recognizer.close() }
    }
}
