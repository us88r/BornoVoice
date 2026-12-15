package com.offlinevoice.android.ime

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.offlinevoice.core.keyboard.KeyboardSettings
import com.offlinevoice.core.keyboard.KeypressSoundCatalog
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Reliable, low-latency keypress haptics & 100-style + custom audio playback engine.
 *
 * Uses [AudioAttributes.USAGE_MEDIA] so both live "Test" previews and real IME keypresses
 * route through Android's standard Media volume stream (never silently swallowed by muted
 * system/touch-sounds streams), backed by cached 44.1 kHz RIFF WAV files in [SoundPool] with
 * [AudioTrack] (`MODE_STREAM`) and [MediaPlayer] fallbacks.
 */
class KeyboardFeedbackHelper(context: Context) {

    companion object {
        private const val TAG = "KeyboardFeedbackHelper"
        private const val SOUND_CACHE_DIR = "keypress_sounds_v2"
        private const val MAX_LOADED_SOUNDS = 32
    }

    private data class PendingPlay(val volume: Float, val pitch: Float)

    private val appContext = context.applicationContext
    private val cacheDir: File = File(appContext.cacheDir, SOUND_CACHE_DIR).apply { mkdirs() }
    private val audioExecutor = Executors.newSingleThreadExecutor()

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    // USAGE_MEDIA routes reliably through the user's Media volume stream on all Android OEMs
    private val mediaAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(mediaAudioAttributes)
        .build()

    private val soundPoolLock = Any()
    private val loadedStyleIds = LinkedHashMap<String, Int>(24, 0.75f, true)
    private val readySoundIds = ConcurrentHashMap.newKeySet<Int>()
    private val pendingPlays = ConcurrentHashMap<Int, PendingPlay>()

    @Volatile
    private var loadedCustomPath: String? = null
    @Volatile
    private var loadedCustomSoundId: Int = 0
    @Volatile
    private var activeMediaPlayer: MediaPlayer? = null

    init {
        soundPool.setOnLoadCompleteListener { pool, sampleId, status ->
            val pending = synchronized(soundPoolLock) {
                if (status == 0) {
                    readySoundIds.add(sampleId)
                    pendingPlays.remove(sampleId)
                } else {
                    pendingPlays.remove(sampleId)
                    null
                }
            }
            if (pending != null) {
                try {
                    pool.play(sampleId, pending.volume, pending.volume, 1, 0, pending.pitch)
                } catch (e: Exception) {
                    Log.w(TAG, "SoundPool onLoadComplete play failed: ${e.message}")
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
            playStyleAsync(
                styleId = settings.keypressSoundStyleId,
                volume = settings.keypressSoundVolume,
                customSoundPath = settings.customKeypressSoundPath,
                pitchMultiplier = pitch
            )
        }
    }

    /**
     * Plays an immediate preview of any of the 100 built-in sound styles or the user's custom audio file.
     */
    fun previewSoundStyle(
        styleId: String,
        volume: Float = 0.85f,
        customSoundPath: String? = null
    ) {
        val safeVol = volume.coerceIn(0.35f, 1.0f)
        playStyleAsync(
            styleId = styleId,
            volume = safeVol,
            customSoundPath = customSoundPath,
            pitchMultiplier = 1.0f
        )
    }

    private fun playStyleAsync(
        styleId: String,
        volume: Float,
        customSoundPath: String?,
        pitchMultiplier: Float
    ) {
        audioExecutor.execute {
            try {
                if (styleId == KeypressSoundCatalog.CUSTOM_STYLE_ID &&
                    !customSoundPath.isNullOrBlank() &&
                    File(customSoundPath).exists()
                ) {
                    playCustomSoundLocked(customSoundPath, volume, pitchMultiplier)
                } else {
                    playBuiltInStyleLocked(styleId, volume, pitchMultiplier)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Keypress sound playback error: ${e.message}")
            }
        }
    }

    private fun playBuiltInStyleLocked(
        styleId: String,
        volume: Float,
        pitchMultiplier: Float
    ) {
        val profile = KeypressSoundCatalog.findById(styleId)
        val clampedVol = volume.coerceIn(0.08f, 1.0f)
        val clampedPitch = pitchMultiplier.coerceIn(0.75f, 1.25f)

        val existingSoundId = synchronized(soundPoolLock) { loadedStyleIds[profile.id] }
        if (existingSoundId != null && existingSoundId != 0) {
            val shouldPlayNow = synchronized(soundPoolLock) {
                if (readySoundIds.contains(existingSoundId)) {
                    true
                } else {
                    pendingPlays[existingSoundId] = PendingPlay(clampedVol, clampedPitch)
                    false
                }
            }
            if (shouldPlayNow) {
                val streamId = soundPool.play(existingSoundId, clampedVol, clampedVol, 1, 0, clampedPitch)
                if (streamId != 0) return
            } else {
                return
            }
        }

        // Synthesize and cache 44.1 kHz RIFF WAV on disk for SoundPool
        val wavFile = File(cacheDir, "${profile.id}.wav")
        val pcm: ShortArray? = if (!wavFile.exists() || wavFile.length() < 100L) {
            val synthesized = KeypressSoundCatalog.synthesizePcm16(
                profile = profile,
                sampleRate = KeypressSoundCatalog.SAMPLE_RATE_HZ,
                pitchMultiplier = 1.0f
            )
            runCatching {
                wavFile.writeBytes(KeypressSoundCatalog.encodeWavBytes(synthesized, KeypressSoundCatalog.SAMPLE_RATE_HZ))
            }
            synthesized
        } else {
            null
        }

        if (wavFile.exists() && wavFile.length() >= 100L) {
            val playImmediatelyId = synchronized(soundPoolLock) {
                evictOldestLoadedSoundIfNeeded()
                val newId = soundPool.load(wavFile.absolutePath, 1)
                if (newId != 0) {
                    loadedStyleIds[profile.id] = newId
                    if (readySoundIds.contains(newId)) {
                        newId
                    } else {
                        pendingPlays[newId] = PendingPlay(clampedVol, clampedPitch)
                        -1
                    }
                } else {
                    0
                }
            }
            if (playImmediatelyId == -1) return
            if (playImmediatelyId > 0) {
                val streamId = soundPool.play(playImmediatelyId, clampedVol, clampedVol, 1, 0, clampedPitch)
                if (streamId != 0) return
            }
        }

        // Fallback: direct AudioTrack MODE_STREAM on USAGE_MEDIA
        val fallbackPcm = pcm ?: KeypressSoundCatalog.synthesizePcm16(
            profile = profile,
            sampleRate = KeypressSoundCatalog.SAMPLE_RATE_HZ,
            pitchMultiplier = clampedPitch
        )
        playViaAudioTrackStreamFallback(fallbackPcm, clampedVol)
    }

    private fun evictOldestLoadedSoundIfNeeded() {
        while (loadedStyleIds.size >= MAX_LOADED_SOUNDS) {
            val oldest = loadedStyleIds.entries.firstOrNull() ?: break
            loadedStyleIds.remove(oldest.key)
            readySoundIds.remove(oldest.value)
            pendingPlays.remove(oldest.value)
            runCatching { soundPool.unload(oldest.value) }
        }
    }

    private fun playViaAudioTrackStreamFallback(pcm: ShortArray, volume: Float) {
        val minBuf = AudioTrack.getMinBufferSize(
            KeypressSoundCatalog.SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        val bufferBytes = maxOf(minBuf, pcm.size * 2)

        val track = AudioTrack.Builder()
            .setAudioAttributes(mediaAudioAttributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(KeypressSoundCatalog.SAMPLE_RATE_HZ)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            return
        }
        try {
            track.setVolume(volume.coerceIn(0.08f, 1.0f))
            track.play()
            track.write(pcm, 0, pcm.size, AudioTrack.WRITE_BLOCKING)
            val sleepMs = ((pcm.size * 1000L) / KeypressSoundCatalog.SAMPLE_RATE_HZ + 40L).coerceIn(80L, 400L)
            Thread.sleep(sleepMs)
        } catch (_: Exception) {
        } finally {
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.stop()
                }
                track.release()
            }
        }
    }

    private fun playCustomSoundLocked(path: String, volume: Float, pitch: Float) {
        val clampedVol = volume.coerceIn(0.08f, 1.0f)
        val clampedPitch = pitch.coerceIn(0.75f, 1.25f)

        val customResult = synchronized(soundPoolLock) {
            if (loadedCustomPath != path || loadedCustomSoundId == 0) {
                if (loadedCustomSoundId != 0) {
                    readySoundIds.remove(loadedCustomSoundId)
                    pendingPlays.remove(loadedCustomSoundId)
                    runCatching { soundPool.unload(loadedCustomSoundId) }
                }
                loadedCustomPath = path
                val soundId = soundPool.load(path, 1)
                if (soundId != 0) {
                    loadedCustomSoundId = soundId
                    if (readySoundIds.contains(soundId)) {
                        soundId
                    } else {
                        pendingPlays[soundId] = PendingPlay(clampedVol, clampedPitch)
                        -1
                    }
                } else {
                    0
                }
            } else if (readySoundIds.contains(loadedCustomSoundId)) {
                loadedCustomSoundId
            } else {
                pendingPlays[loadedCustomSoundId] = PendingPlay(clampedVol, clampedPitch)
                -1
            }
        }

        if (customResult == -1) return
        if (customResult > 0) {
            val streamId = soundPool.play(customResult, clampedVol, clampedVol, 1, 0, clampedPitch)
            if (streamId != 0) return
        }

        // Fallback via MediaPlayer for longer/unusual custom audio encodings
        playCustomViaMediaPlayerFallback(path, clampedVol)
    }

    private fun playCustomViaMediaPlayerFallback(path: String, volume: Float) {
        try {
            activeMediaPlayer?.let { prev ->
                runCatching {
                    if (prev.isPlaying) prev.stop()
                    prev.release()
                }
            }
            val player = MediaPlayer().apply {
                setAudioAttributes(mediaAudioAttributes)
                setDataSource(path)
                setVolume(volume, volume)
                setOnCompletionListener { mp ->
                    runCatching { mp.release() }
                    if (activeMediaPlayer === mp) activeMediaPlayer = null
                }
                prepare()
                start()
            }
            activeMediaPlayer = player
        } catch (e: Exception) {
            Log.w(TAG, "MediaPlayer custom sound fallback failed: ${e.message}")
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
