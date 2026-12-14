package com.offlinevoice.android.ime

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.offlinevoice.core.keyboard.KeyboardSettings
import com.offlinevoice.core.keyboard.KeypressSoundCatalog
import java.io.File
import java.util.LinkedHashMap
import java.util.concurrent.Executors

/**
 * Ultra-low-latency keypress haptics and 100-style procedural + custom audio sound engine.
 * - Uses cached 16-bit PCM synthesis + low-latency [AudioTrack] voice pool for all 100 built-in styles.
 * - Uses [SoundPool] for user-imported custom audio files (.wav, .mp3, .ogg, .m4a).
 * - Exposes [previewSoundStyle] for instant playback inside the Settings sound selector.
 */
class KeyboardFeedbackHelper(context: Context) {

    companion object {
        private const val MAX_CACHED_WAVEFORMS = 48
        private const val ACTIVE_TRACK_POOL_SIZE = 4
    }

    private val audioExecutor = Executors.newSingleThreadExecutor()
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val audioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val pcmCache = object : LinkedHashMap<String, ShortArray>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ShortArray>?): Boolean {
            return size > MAX_CACHED_WAVEFORMS
        }
    }

    private val trackPool = arrayOfNulls<AudioTrack>(ACTIVE_TRACK_POOL_SIZE)
    private var trackPoolIndex = 0

    // SoundPool for custom user-imported audio files
    private val customSoundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(audioAttributes)
        .build()

    @Volatile
    private var loadedCustomPath: String? = null
    @Volatile
    private var loadedCustomSoundId: Int = 0
    @Volatile
    private var isCustomSoundReady: Boolean = false
    @Volatile
    private var pendingCustomPlayVolume: Float? = null
    @Volatile
    private var pendingCustomPlayPitch: Float = 1.0f

    init {
        customSoundPool.setOnLoadCompleteListener { pool, sampleId, status ->
            if (status == 0 && sampleId == loadedCustomSoundId) {
                isCustomSoundReady = true
                val pendingVol = pendingCustomPlayVolume
                if (pendingVol != null) {
                    pendingCustomPlayVolume = null
                    try {
                        pool.play(sampleId, pendingVol, pendingVol, 1, 0, pendingCustomPlayPitch)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    fun triggerKeyFeedback(settings: KeyboardSettings, isDelete: Boolean = false, isSpace: Boolean = false) {
        if (settings.hapticEnabled && settings.hapticIntensity > 0.02f) {
            triggerHaptic(settings.hapticIntensity)
        }
        if (settings.keypressSoundEnabled && settings.keypressSoundVolume > 0.02f) {
            val pitch = when {
                isDelete -> 0.88f
                isSpace -> 0.82f
                else -> 1.0f
            }
            val variantKey = when {
                isDelete -> "del"
                isSpace -> "spc"
                else -> "std"
            }
            playStyleAsync(
                styleId = settings.keypressSoundStyleId,
                volume = settings.keypressSoundVolume,
                customSoundPath = settings.customKeypressSoundPath,
                pitchMultiplier = pitch,
                variantKey = variantKey
            )
        }
    }

    /**
     * Plays an immediate, low-latency preview of any of the 100 built-in sound styles
     * or the user's custom imported audio file.
     */
    fun previewSoundStyle(
        styleId: String,
        volume: Float = 0.75f,
        customSoundPath: String? = null
    ) {
        val safeVol = volume.coerceIn(0.25f, 1.0f)
        playStyleAsync(
            styleId = styleId,
            volume = safeVol,
            customSoundPath = customSoundPath,
            pitchMultiplier = 1.0f,
            variantKey = "std"
        )
    }

    private fun playStyleAsync(
        styleId: String,
        volume: Float,
        customSoundPath: String?,
        pitchMultiplier: Float,
        variantKey: String
    ) {
        audioExecutor.execute {
            try {
                if (styleId == KeypressSoundCatalog.CUSTOM_STYLE_ID &&
                    !customSoundPath.isNullOrBlank() &&
                    File(customSoundPath).exists()
                ) {
                    playCustomSoundLocked(customSoundPath, volume, pitchMultiplier)
                } else {
                    playSynthesizedStyleLocked(styleId, volume, pitchMultiplier, variantKey)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun playCustomSoundLocked(path: String, volume: Float, pitch: Float) {
        val clampedVol = volume.coerceIn(0.05f, 1.0f)
        val clampedPitch = pitch.coerceIn(0.75f, 1.25f)
        if (loadedCustomPath != path || loadedCustomSoundId == 0) {
            if (loadedCustomSoundId != 0) {
                try {
                    customSoundPool.unload(loadedCustomSoundId)
                } catch (_: Exception) {
                }
            }
            isCustomSoundReady = false
            loadedCustomPath = path
            pendingCustomPlayVolume = clampedVol
            pendingCustomPlayPitch = clampedPitch
            loadedCustomSoundId = customSoundPool.load(path, 1)
            return
        }
        if (isCustomSoundReady) {
            customSoundPool.play(loadedCustomSoundId, clampedVol, clampedVol, 1, 0, clampedPitch)
        } else {
            pendingCustomPlayVolume = clampedVol
            pendingCustomPlayPitch = clampedPitch
        }
    }

    private fun playSynthesizedStyleLocked(
        styleId: String,
        volume: Float,
        pitchMultiplier: Float,
        variantKey: String
    ) {
        val profile = KeypressSoundCatalog.findById(styleId)
        val cacheKey = "${profile.id}:$variantKey"
        val pcm = pcmCache[cacheKey] ?: KeypressSoundCatalog.synthesizePcm16(
            profile = profile,
            sampleRate = KeypressSoundCatalog.SAMPLE_RATE_HZ,
            pitchMultiplier = pitchMultiplier
        ).also { pcmCache[cacheKey] = it }

        val bufferBytes = pcm.size * 2
        val builder = AudioTrack.Builder()
            .setAudioAttributes(audioAttributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(KeypressSoundCatalog.SAMPLE_RATE_HZ)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferBytes)
            .setTransferMode(AudioTrack.MODE_STATIC)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }

        val track = builder.build()
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            return
        }
        val written = track.write(pcm, 0, pcm.size)
        if (written <= 0) {
            track.release()
            return
        }
        val gain = volume.coerceIn(0.05f, 1.0f)
        track.setVolume(gain)

        // Release oldest track slot so rapid typing has polyphony without leaking AudioTrack handles
        val slot = trackPoolIndex
        trackPoolIndex = (trackPoolIndex + 1) % ACTIVE_TRACK_POOL_SIZE
        trackPool[slot]?.let { old ->
            try {
                if (old.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    old.stop()
                }
                old.release()
            } catch (_: Exception) {
            }
        }
        trackPool[slot] = track
        track.play()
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
