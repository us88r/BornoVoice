package com.offlinevoice.core

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin audio telemetry snapshot for diagnosing capture levels and duration.
 */
data class AudioDiagnostics(
    val durationSec: Float,
    val sampleCount: Int,
    val peak: Float,
    val rms: Float
)

/**
 * Pure-Kotlin PCM audio conversion, waveform level calculation, diagnostics,
 * and safe gain normalization utilities. Free of any Android dependencies so it can be
 * shared directly with desktop targets.
 */
object AudioBufferProcessor {

    const val SAMPLE_RATE_HZ = WhisperModelSpec.SAMPLE_RATE_HZ
    const val MIN_CAPTURE_SAMPLES = SAMPLE_RATE_HZ / 2 // 0.5 seconds minimum at 16 kHz
    const val DEFAULT_WAVEFORM_BARS = 24
    private const val PCM_16_MAX = 32768.0f
    private const val PEAK_GAIN_MIN_THRESHOLD = 0.005f
    private const val PEAK_NORMALIZE_TARGET = 0.8f
    private const val MAX_SOFTWARE_GAIN = 25.0f

    /**
     * Converts signed 16-bit PCM samples into normalized 32-bit float audio in [-1.0f, 1.0f]
     * by dividing each sample by 32768.0f, as required by sherpa-onnx Whisper.
     */
    fun pcm16ToFloat32(pcm: ShortArray, count: Int = pcm.size): FloatArray {
        val safeCount = count.coerceIn(0, pcm.size)
        val output = FloatArray(safeCount)
        for (i in 0 until safeCount) {
            output[i] = (pcm[i].toFloat() / PCM_16_MAX).coerceIn(-1.0f, 1.0f)
        }
        return output
    }

    /**
     * Converts little-endian 16-bit PCM byte buffer into normalized Float32 in [-1.0f, 1.0f].
     */
    fun pcm16LittleEndianBytesToFloat32(bytes: ByteArray, byteCount: Int = bytes.size): FloatArray {
        val sampleCount = (byteCount.coerceIn(0, bytes.size)) / 2
        val output = FloatArray(sampleCount)
        for (i in 0 until sampleCount) {
            val low = bytes[i * 2].toInt() and 0xFF
            val high = bytes[i * 2 + 1].toInt()
            val sample = (low or (high shl 8)).toShort()
            output[i] = (sample.toFloat() / PCM_16_MAX).coerceIn(-1.0f, 1.0f)
        }
        return output
    }

    /**
     * Computes duration, sample count, peak amplitude, and RMS energy for diagnostics.
     */
    fun computeDiagnostics(
        samples: FloatArray,
        sampleRate: Int = SAMPLE_RATE_HZ
    ): AudioDiagnostics {
        if (samples.isEmpty()) {
            return AudioDiagnostics(durationSec = 0f, sampleCount = 0, peak = 0f, rms = 0f)
        }
        var peak = 0f
        var sumSq = 0.0
        for (s in samples) {
            val mag = abs(s)
            if (mag > peak) peak = mag
            sumSq += s.toDouble() * s.toDouble()
        }
        val rms = sqrt(sumSq / samples.size).toFloat()
        val durationSec = samples.size.toFloat() / sampleRate.coerceAtLeast(1).toFloat()
        return AudioDiagnostics(
            durationSec = durationSec,
            sampleCount = samples.size,
            peak = peak,
            rms = rms
        )
    }

    /**
     * Computes a responsive perceptually scaled amplitude in [0.06, 1.0] for live UI waveforms.
     */
    fun computeNormalizedLevel(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0.06f
        var sumSquares = 0.0
        for (sample in samples) {
            sumSquares += sample * sample
        }
        val rms = sqrt(sumSquares / samples.size).toFloat()
        if (rms <= 1e-6f) return 0.06f
        // Map roughly -60 dBFS .. -8 dBFS onto [0.06, 1.0] so normal speaking clearly animates the meter
        val db = 20.0f * log10(rms.toDouble()).toFloat()
        return ((db + 60.0f) / 52.0f).coerceIn(0.06f, 1.0f)
    }

    /**
     * Prepares captured 16 kHz Float32 audio for offline Whisper ONNX inference.
     *
     * Never discards or filters out audio based on RMS/VAD thresholds:
     * 1. Removes DC microphone offset.
     * 2. If peak amplitude is low (> 0.005f and < 0.8f), applies gentle software gain normalization
     *    targeting peak = 0.8f so quiet speech is preserved cleanly for Whisper.
     */
    fun prepareForWhisper(
        samples: FloatArray,
        sampleRate: Int = SAMPLE_RATE_HZ,
        bypassStrictSilenceTrim: Boolean = true
    ): FloatArray {
        if (samples.isEmpty()) return FloatArray(0)

        // Remove DC offset so microphone bias does not distort peak or Whisper mel features
        var mean = 0.0
        for (s in samples) mean += s
        val dcOffset = (mean / samples.size).toFloat()
        val working = FloatArray(samples.size) { i ->
            (samples[i] - dcOffset).coerceIn(-1.0f, 1.0f)
        }

        // Compute peak amplitude across the full clip
        var peak = 0f
        for (sample in working) {
            val mag = abs(sample)
            if (mag > peak) peak = mag
        }

        // Gentle software gain normalization to peak 0.8f when peak > 0.005f
        if (peak > PEAK_GAIN_MIN_THRESHOLD && peak < PEAK_NORMALIZE_TARGET) {
            val gain = min(PEAK_NORMALIZE_TARGET / peak, MAX_SOFTWARE_GAIN)
            for (i in working.indices) {
                working[i] = (working[i] * gain).coerceIn(-1.0f, 1.0f)
            }
        }
        return working
    }
}

/**
 * Thread-safe audio accumulator that collects 16 kHz Float32 audio frames during an
 * active utterance and maintains a rolling waveform bar history for visualizers.
 */
class PcmAudioAccumulator(
    private val sampleRate: Int = AudioBufferProcessor.SAMPLE_RATE_HZ,
    maxDurationSeconds: Int = 60,
    private val barCount: Int = AudioBufferProcessor.DEFAULT_WAVEFORM_BARS
) {
    private val maxSamples = sampleRate * maxDurationSeconds
    private val lock = Any()
    private var buffer = FloatArray(sampleRate * 5)
    private var length = 0
    private val bars = ArrayDeque<Float>(barCount)

    init {
        resetBars()
    }

    fun reset() {
        synchronized(lock) {
            length = 0
            resetBars()
        }
    }

    private fun resetBars() {
        bars.clear()
        repeat(barCount) { bars.addLast(0.08f) }
    }

    /**
     * Appends normalized Float32 audio samples and returns the updated rolling waveform bars.
     */
    fun append(chunk: FloatArray): List<Float> {
        if (chunk.isEmpty()) return currentBars()
        synchronized(lock) {
            val remainingCapacity = maxSamples - length
            val copyCount = min(chunk.size, remainingCapacity)
            if (copyCount > 0) {
                ensureCapacity(length + copyCount)
                chunk.copyInto(buffer, destinationOffset = length, startIndex = 0, endIndex = copyCount)
                length += copyCount
            }

            val level = AudioBufferProcessor.computeNormalizedLevel(chunk)
            if (bars.size >= barCount) {
                bars.removeFirst()
            }
            val prev = bars.lastOrNull() ?: 0.08f
            val smoothed = (prev * 0.2f + level * 0.8f).coerceIn(0.06f, 1.0f)
            bars.addLast(smoothed)
            return bars.toList()
        }
    }

    fun currentBars(): List<Float> = synchronized(lock) { bars.toList() }

    fun durationMs(): Long = synchronized(lock) {
        (length * 1000L) / sampleRate
    }

    fun drainSamples(): FloatArray = synchronized(lock) {
        val result = buffer.copyOf(length)
        length = 0
        resetBars()
        result
    }

    private fun ensureCapacity(required: Int) {
        if (required <= buffer.size) return
        val newSize = min(maxSamples, max(required, buffer.size * 2))
        buffer = buffer.copyOf(newSize)
    }
}
