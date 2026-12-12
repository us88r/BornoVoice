package com.offlinevoice.core

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin PCM audio conversion, waveform level calculation, silence trimming,
 * and normalization utilities. Free of any Android dependencies so it can be
 * shared directly with desktop targets.
 */
object AudioBufferProcessor {

    const val SAMPLE_RATE_HZ = WhisperModelSpec.SAMPLE_RATE_HZ
    const val DEFAULT_WAVEFORM_BARS = 24
    private const val PCM_16_MAX = 32768.0f

    /**
     * Converts signed 16-bit PCM samples into normalized 32-bit float audio in [-1.0, 1.0].
     */
    fun pcm16ToFloat32(pcm: ShortArray, count: Int = pcm.size): FloatArray {
        val safeCount = count.coerceIn(0, pcm.size)
        val output = FloatArray(safeCount)
        for (i in 0 until safeCount) {
            output[i] = (pcm[i] / PCM_16_MAX).coerceIn(-1.0f, 1.0f)
        }
        return output
    }

    /**
     * Computes a perceptually scaled amplitude in [0.05, 1.0] for smooth UI waveform rendering.
     */
    fun computeNormalizedLevel(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0.05f
        var sumSquares = 0.0
        for (sample in samples) {
            sumSquares += sample * sample
        }
        val rms = sqrt(sumSquares / samples.size).toFloat()
        if (rms <= 1e-5f) return 0.05f
        // Map roughly -52 dBFS .. -6 dBFS onto [0.05, 1.0]
        val db = 20.0f * log10(rms.toDouble()).toFloat()
        val normalized = ((db + 52.0f) / 46.0f).coerceIn(0.05f, 1.0f)
        return normalized
    }

    /**
     * Trims excessive leading/trailing silence (keeping a short natural speech margin)
     * and applies safe peak gain when microphone input is quiet so Whisper decodes cleanly.
     */
    fun prepareForWhisper(
        samples: FloatArray,
        sampleRate: Int = SAMPLE_RATE_HZ
    ): FloatArray {
        if (samples.isEmpty()) return FloatArray(0)

        val frameSize = (sampleRate / 50).coerceAtLeast(1) // 20ms frames
        val energyThreshold = 0.008f
        val totalFrames = (samples.size + frameSize - 1) / frameSize

        var firstSpeechFrame = -1
        var lastSpeechFrame = -1

        for (frame in 0 until totalFrames) {
            val start = frame * frameSize
            val end = min(start + frameSize, samples.size)
            var sumSq = 0.0
            for (i in start until end) {
                val s = samples[i]
                sumSq += s * s
            }
            val frameRms = sqrt(sumSq / max(1, end - start)).toFloat()
            if (frameRms >= energyThreshold) {
                if (firstSpeechFrame == -1) firstSpeechFrame = frame
                lastSpeechFrame = frame
            }
        }

        // If the entire recording is quiet, return original samples if at least 0.2s
        val trimmed = if (firstSpeechFrame == -1 || lastSpeechFrame == -1) {
            samples.copyOf()
        } else {
            val padFrames = 10 // 200ms padding on both ends
            val startSample = max(0, (firstSpeechFrame - padFrames) * frameSize)
            val endSample = min(samples.size, (lastSpeechFrame + padFrames + 1) * frameSize)
            samples.copyOfRange(startSample, endSample)
        }

        // Gentle peak normalization for soft microphones (without clipping)
        var peak = 0f
        for (sample in trimmed) {
            val mag = abs(sample)
            if (mag > peak) peak = mag
        }
        if (peak in 0.015f..0.45f) {
            val gain = min(0.85f / peak, 4.0f)
            for (i in trimmed.indices) {
                trimmed[i] = (trimmed[i] * gain).coerceIn(-1.0f, 1.0f)
            }
        }
        return trimmed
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
            // Smooth transition relative to previous bar for organic motion
            val prev = bars.lastOrNull() ?: 0.08f
            val smoothed = (prev * 0.25f + level * 0.75f).coerceIn(0.06f, 1.0f)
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
