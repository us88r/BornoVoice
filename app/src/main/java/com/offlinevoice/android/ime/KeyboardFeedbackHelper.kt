package com.offlinevoice.android.ime

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.offlinevoice.core.keyboard.KeyboardSettings

/**
 * Handles customizable keypress haptics (intensity slider) and sound clicks (volume slider).
 */
class KeyboardFeedbackHelper(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun triggerKeyFeedback(settings: KeyboardSettings, isDelete: Boolean = false, isSpace: Boolean = false) {
        if (settings.hapticEnabled && settings.hapticIntensity > 0.02f) {
            triggerHaptic(settings.hapticIntensity)
        }
        if (settings.keypressSoundEnabled && settings.keypressSoundVolume > 0.02f) {
            val effect = when {
                isDelete -> AudioManager.FX_KEYPRESS_DELETE
                isSpace -> AudioManager.FX_KEYPRESS_SPACEBAR
                else -> AudioManager.FX_KEYPRESS_STANDARD
            }
            try {
                audioManager?.playSoundEffect(effect, settings.keypressSoundVolume)
            } catch (_: Exception) {
            }
        }
    }

    private fun triggerHaptic(intensity: Float) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        try {
            val durationMs = (8L + (intensity * 26L)).toLong()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val amplitude = (30 + (intensity * 225)).toInt().coerceIn(1, 255)
                vib.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(durationMs)
            }
        } catch (_: Exception) {
        }
    }
}
