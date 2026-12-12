package com.offlinevoice.android.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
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
 * Android microphone recorder capturing 16,000 Hz, 16-bit PCM Mono audio.
 *
 * Uses [MediaRecorder.AudioSource.MIC] directly and bypasses aggressive OEM hardware
 * AcousticEchoCanceler / NoiseSuppressor filters so normal speech is never attenuated
 * or muted before reaching the offline Sherpa-ONNX Whisper recognizer.
 */
class AndroidAudioRecorder(private val context: Context) : AudioCaptureSource {

    companion object {
        private const val TAG = "AndroidAudioRecorder"
        private const val SAMPLE_RATE = AudioBufferProcessor.SAMPLE_RATE_HZ
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
        private const val CHUNK_SAMPLES = 800 // 50ms chunks at 16 kHz for snappy waveform updates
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
    private var captureThread: Thread? = null

    fun hasRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    override fun startCapture(onError: (String) -> Unit): Boolean {
        if (!hasRecordPermission()) {
            onError("Microphone permission is required. Grant Microphone access in BornoVoice.")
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

        val bufferSizeBytes = maxOf(minBufBytes * 2, CHUNK_SAMPLES * 2 * 6)
        val recorder = createRecorder(bufferSizeBytes)
        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder?.release()
            capturingFlag.set(false)
            onError("Could not initialize microphone recorder.")
            return false
        }

        audioRecord = recorder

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
                    val read = recorder.read(
                        shortChunk,
                        0,
                        shortChunk.size,
                        AudioRecord.READ_BLOCKING
                    )
                    if (read > 0) {
                        // Convert 16-bit PCM ShortArray -> normalized FloatArray [-1.0f, 1.0f] (/ 32768.0f)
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
        val samples = accumulator.drainSamples()
        val diag = AudioBufferProcessor.computeDiagnostics(samples, SAMPLE_RATE)
        Log.d(
            TAG,
            "Captured audio: ${diag.sampleCount} samples (${String.format("%.2f", diag.durationSec)}s), " +
                "peak=${String.format("%.4f", diag.peak)}, rms=${String.format("%.4f", diag.rms)}"
        )
        return samples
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
            captureThread?.join(500L)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        captureThread = null
        cleanupHardware()
    }

    @SuppressLint("MissingPermission")
    private fun createRecorder(bufferSizeBytes: Int): AudioRecord? {
        // Prioritize raw MIC source so device AGC/attenuation does not mute quiet speech.
        val sources = listOf(
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.DEFAULT,
            MediaRecorder.AudioSource.VOICE_RECOGNITION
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

    private fun cleanupHardware() {
        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null
    }
}
