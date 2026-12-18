package com.offlinevoice.android.data

import com.offlinevoice.core.keyboard.CaptchaSolution
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared reactive bridge between [com.offlinevoice.android.accessibility.BornoAccessibilityService],
 * [com.offlinevoice.android.accessibility.ScreenReadingProjectionService], [com.offlinevoice.android.ime.VoiceKeyboardIME],
 * and the Permission Manager UI.
 *
 * Keeps zero persistent history and never transmits screen data off-device.
 */
class ScreenCaptchaStore {
    companion object {
        const val FRESHNESS_WINDOW_MS = 2 * 60 * 1000L
    }

    private val _latestCaptcha = MutableStateFlow<CaptchaSolution?>(null)
    val latestCaptcha: StateFlow<CaptchaSolution?> = _latestCaptcha.asStateFlow()

    private val _isAccessibilityConnected = MutableStateFlow(false)
    val isAccessibilityConnected: StateFlow<Boolean> = _isAccessibilityConnected.asStateFlow()

    private val _isMediaProjectionActive = MutableStateFlow(false)
    val isMediaProjectionActive: StateFlow<Boolean> = _isMediaProjectionActive.asStateFlow()

    @Volatile
    private var lastConsumedAnswer: String? = null

    fun setAccessibilityConnected(connected: Boolean) {
        _isAccessibilityConnected.value = connected
    }

    fun setMediaProjectionActive(active: Boolean) {
        _isMediaProjectionActive.value = active
    }

    fun publishCaptcha(solution: CaptchaSolution) {
        synchronized(this) {
            if (solution.answer.isEmpty()) return
            val prev = _latestCaptcha.value
            if (prev != null &&
                prev.answer == solution.answer &&
                prev.kind == solution.kind &&
                (solution.detectedAtMs - prev.detectedAtMs) < 1200L
            ) {
                return
            }
            // If a brand-new different captcha appears, clear consumed guard
            if (lastConsumedAnswer != null && solution.answer != lastConsumedAnswer) {
                lastConsumedAnswer = null
            }
            _latestCaptcha.value = solution
        }
    }

    fun getFreshUnconsumedCaptcha(nowMs: Long = System.currentTimeMillis()): CaptchaSolution? {
        val current = _latestCaptcha.value ?: return null
        if (current.detectedAtMs > 0L && (nowMs - current.detectedAtMs) > FRESHNESS_WINDOW_MS) {
            _latestCaptcha.value = null
            return null
        }
        if (current.answer == lastConsumedAnswer) return null
        return current
    }

    fun getFreshCaptcha(nowMs: Long = System.currentTimeMillis()): CaptchaSolution? {
        val current = _latestCaptcha.value ?: return null
        if (current.detectedAtMs > 0L && (nowMs - current.detectedAtMs) > FRESHNESS_WINDOW_MS) {
            _latestCaptcha.value = null
            return null
        }
        return current
    }

    fun markConsumed(answer: String) {
        synchronized(this) {
            lastConsumedAnswer = answer
            if (_latestCaptcha.value?.answer == answer) {
                _latestCaptcha.value = null
            }
        }
    }

    fun clear() {
        synchronized(this) {
            lastConsumedAnswer = null
            _latestCaptcha.value = null
        }
    }
}
