package com.offlinevoice.core

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin PCM audio conversion, waveform level calculation, gentle silence trimming,
 * and safe gain normalization utilities. Free of any Android dependencies so it can be
 * shared directly with desktop targets.
 */
object AudioBufferProcessor {

    const val SAMPLE_RATE_HZ = WhisperModelSpec.SAMPLE_RATE_HZ
    const val DEFAULT_WAVEFORM_BARS = 24
    private const val PCM_16_MAX = 32768.0f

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
     * Prepares manually recorded audio for offline Whisper inference.
     *
     * Uses a very low RMS threshold (0.0015f) with generous speech padding (350ms) and never
     * discards the utterance when [bypassStrictSilenceTrim] is true, ensuring soft or normal
     * speaking volume is always decoded by Whisper.
     */
    fun prepareForWhisper(
        samples: FloatArray,
        sampleRate: Int = SAMPLE_RATE_HZ,
        bypassStrictSilenceTrim: Boolean = false
    ): FloatArray {
        if (samples.isEmpty()) return FloatArray(0)

        // Remove DC offset first so low-amplitude speech isn't masked by mic bias
        var mean = 0.0
        for (s in samples) mean += s
        val dcOffset = (mean / samples.size).toFloat()
        val centered = FloatArray(samples.size) { i ->
            (samples[i] - dcOffset).coerceIn(-1.0f, 1.0f)
        }

        val working = if (bypassStrictSilenceTrim || centered.size < sampleRate) {
            centered
        } else {
            val frameSize = (sampleRate / 50).coerceAtLeast(1) // 20ms frames
            val energyThreshold = 0.0015f // Sensitive threshold for quiet microphones
            val totalFrames = (centered.size + frameSize - 1) / frameSize

            var firstSpeechFrame = -1
            var lastSpeechFrame = -1

            for (frame in 0 until totalFrames) {
                val start = frame * frameSize
                val end = min(start + frameSize, centered.size)
                var sumSq = 0.0
                for (i in start until end) {
                    val s = centered[i]
                    sumSq += s * s
                }
                val frameRms = sqrt(sumSq / max(1, end - start)).toFloat()
                if (frameRms >= energyThreshold) {
                    if (firstSpeechFrame == -1) firstSpeechFrame = frame
                    lastSpeechFrame = frame
                }
            }

            // Never drop audio if threshold wasn't crossed — pass the full clip to Whisper
            if (firstSpeechFrame == -1 || lastSpeechFrame == -1) {
                centered
            } else {
                val padFrames = 18 // 360ms margin on both ends
                val startSample = max(0, (firstSpeechFrame - padFrames) * frameSize)
                val endSample = min(centered.size, (lastSpeechFrame + padFrames + 1) * frameSize)
                centered.copyOfRange(startSample, endSample)
            }
        }

        // Safe peak boost for quiet mobile mics so Whisper gets healthy dynamic range
        var peak = 0f
        for (sample in working) {
            val mag = abs(sample)
            if (mag > peak) peak = mag
        }
        if (peak in 0.003f..0.55f) {
            val gain = min(0.88f / peak, 8.0f)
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
