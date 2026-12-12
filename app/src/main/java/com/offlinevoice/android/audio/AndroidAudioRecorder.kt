package com.offlinevoice.android.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import androidx.core.content.ContextCompat
import com.offlinevoice.core.AudioBufferProcessor
import com.offlinevoice.core.AudioCaptureSource
import com.offlinevoice.core.PcmAudioAccumulator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android microphone recorder capturing 16,000 Hz, 16-bit PCM Mono audio
 * with hardware AcousticEchoCanceler and NoiseSuppressor enabled when available.
 */
class AndroidAudioRecorder(private val context: Context) : AudioCaptureSource {

    companion object {
        private const val TAG = "AndroidAudioRecorder"
        private const val SAMPLE_RATE = AudioBufferProcessor.SAMPLE_RATE_HZ
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
        private const val CHUNK_SAMPLES = 1600 // 100ms chunks at 16 kHz
    }

    private val accumulator = PcmAudioAccumulator(sampleRate = SAMPLE_RATE)
    private val capturingFlag = AtomicBoolean(false)

    private val _isCapturing = MutableStateFlow(false)
    override val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

    private val _waveformBars = MutableStateFlow(accumulator.currentBars())
    override val waveformBars: StateFlow<List<Float>> = _waveformBars.asStateFlow()

    @Volatile
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var echoCanceler: AcousticEchoCanceler? = null

    @Volatile
    private var noiseSuppressor: NoiseSuppressor? = null

    @Volatile
    private var captureThread: Thread? = null

    @SuppressLint("MissingPermission")
    override fun startCapture(onError: (String) -> Unit): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            onError("Microphone permission is required to record voice.")
            return false
        }

        if (!capturingFlag.compareAndSet(false, true)) {
            return false
        }

        accumulator.reset()
        _waveformBars.value = accumulator.currentBars()

        val minBufBytes = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)
        if (minBufBytes == AudioRecord.ERROR || minBufBytes == AudioRecord.ERROR_BAD_VALUE) {
            capturingFlag.set(false)
            onError("Audio hardware does not support 16 kHz Mono PCM capture.")
            return false
        }

        val bufferSizeBytes = maxOf(minBufBytes * 2, CHUNK_SAMPLES * 2 * 4)
        val recorder = createRecorder(bufferSizeBytes)
        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder?.release()
            capturingFlag.set(false)
            onError("Could not initialize Android AudioRecord.")
            return false
        }

        audioRecord = recorder
        attachAudioEffects(recorder.audioSessionId)

        try {
            recorder.startRecording()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start AudioRecord", e)
            cleanupHardware()
            capturingFlag.set(false)
            onError("Microphone busy or unavailable: ${e.message}")
            return false
        }

        _isCapturing.value = true

        val thread = Thread({
            val shortChunk = ShortArray(CHUNK_SAMPLES)
            try {
                while (capturingFlag.get()) {
                    val read = recorder.read(shortChunk, 0, shortChunk.size)
                    if (read > 0) {
                        val floatChunk = AudioBufferProcessor.pcm16ToFloat32(shortChunk, read)
                        _waveformBars.value = accumulator.append(floatChunk)
                    } else if (read < 0) {
                        Log.w(TAG, "AudioRecord.read returned error code $read")
                        break
                    }
                }
            } catch (e: Exception) {
                if (capturingFlag.get()) {
                    Log.e(TAG, "Audio capture loop failed", e)
                    onError("Audio capture interrupted: ${e.message}")
                }
            }
        }, "BornoVoice-AudioCapture").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
        captureThread = thread
        return true
    }

    override fun stopCapture(): FloatArray {
        stopInternal()
        return accumulator.drainSamples()
    }

    override fun cancelCapture() {
        stopInternal()
        accumulator.reset()
        _waveformBars.value = accumulator.currentBars()
    }

    private fun stopInternal() {
        capturingFlag.set(false)
        _isCapturing.value = false
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        try {
            captureThread?.join(350L)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        captureThread = null
        cleanupHardware()
    }

    @SuppressLint("MissingPermission")
    private fun createRecorder(bufferSizeBytes: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (source in sources) {
            try {
                val candidate = AudioRecord(
                    source,
                    SAMPLE_RATE,
                    CHANNEL_CONFIG,
                    AUDIO_FORMAT,
                    bufferSizeBytes
                )
                if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                    return candidate
                }
                candidate.release()
            } catch (e: Exception) {
                Log.w(TAG, "AudioSource $source unavailable: ${e.message}")
            }
        }
        return null
    }

    private fun attachAudioEffects(sessionId: Int) {
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(sessionId)?.apply {
                    enabled = true
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "AcousticEchoCanceler could not be enabled: ${e.message}")
        }

        try {
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply {
                    enabled = true
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "NoiseSuppressor could not be enabled: ${e.message}")
        }
    }

    private fun cleanupHardware() {
        try {
            echoCanceler?.release()
        } catch (_: Exception) {
        }
        echoCanceler = null

        try {
            noiseSuppressor?.release()
        } catch (_: Exception) {
        }
        noiseSuppressor = null

        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null
    }
}
