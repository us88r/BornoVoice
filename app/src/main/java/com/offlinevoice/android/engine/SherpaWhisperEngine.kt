package com.offlinevoice.android.engine

import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.offlinevoice.android.model.ModelFileManager
import com.offlinevoice.core.ModelFilesStatus
import com.offlinevoice.core.OfflineWhisperRecognizer
import com.offlinevoice.core.VoiceMode
import com.offlinevoice.core.WhisperModelSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Android Sherpa-ONNX implementation of [OfflineWhisperRecognizer].
 *
 * Runs 100% locally with zero internet or API keys using quantized Whisper ONNX models
 * stored in internal storage (`filesDir/models/`):
 * - Mode 1 (`VoiceMode.BANGLA_TRANSCRIBE`): `task = "transcribe"`, `language = "bn"`
 * - Mode 2 (`VoiceMode.ENGLISH_TRANSLATE`): `task = "translate"`, `language = "bn"`
 */
class SherpaWhisperEngine(
    private val modelFileManager: ModelFileManager
) : OfflineWhisperRecognizer {

    companion object {
        private const val TAG = "SherpaWhisperEngine"
    }

    private val mutex = Mutex()

    @Volatile
    private var activeRecognizer: OfflineRecognizer? = null

    @Volatile
    private var activeMode: VoiceMode? = null

    override fun getModelStatus(): ModelFilesStatus = modelFileManager.refreshStatus()

    override suspend fun transcribe(
        samples: FloatArray,
        sampleRate: Int,
        mode: VoiceMode
    ): Result<String> = withContext(Dispatchers.Default) {
        if (samples.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No audio samples captured."))
        }

        mutex.withLock {
            try {
                val recognizer = ensureRecognizerForMode(mode)
                val stream = recognizer.createStream()
                try {
                    stream.acceptWaveform(samples, sampleRate)
                    recognizer.decode(stream)
                    val result = recognizer.getResult(stream)
                    Result.success(result.text.trim())
                } finally {
                    stream.release()
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Offline Whisper inference failed for mode=$mode", t)
                Result.failure(
                    IllegalStateException(
                        t.message ?: "Offline Whisper inference failed. Verify ONNX model files.",
                        t
                    )
                )
            }
        }
    }

    private fun ensureRecognizerForMode(mode: VoiceMode): OfflineRecognizer {
        val current = activeRecognizer
        if (current != null && activeMode == mode) {
            return current
        }

        releaseLocked()

        val status = modelFileManager.refreshStatus()
        val encoderPath = status.encoderPath
        val decoderPath = status.decoderPath
        val tokensPath = status.tokensPath

        if (encoderPath == null || decoderPath == null || tokensPath == null) {
            throw IllegalStateException(
                "Missing Whisper ONNX files in ${status.directoryPath}: " +
                    status.missingFileNames.joinToString(", ")
            )
        }

        val cpuThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

        val whisperConfig = OfflineWhisperModelConfig(
            encoder = encoderPath,
            decoder = decoderPath,
            language = mode.whisperLanguage,
            task = mode.whisperTask,
            tailPaddings = -1
        )

        val modelConfig = OfflineModelConfig(
            whisper = whisperConfig,
            tokens = tokensPath,
            numThreads = cpuThreads,
            debug = false,
            modelType = "whisper"
        )

        val recognizerConfig = OfflineRecognizerConfig(
            featConfig = FeatureConfig(
                sampleRate = WhisperModelSpec.SAMPLE_RATE_HZ,
                featureDim = WhisperModelSpec.FEATURE_DIM
            ),
            modelConfig = modelConfig,
            decodingMethod = "greedy_search"
        )

        // Pass assetManager = null so Sherpa-ONNX reads directly from absolute internal storage paths.
        val recognizer = OfflineRecognizer(
            assetManager = null,
            config = recognizerConfig
        )
        activeRecognizer = recognizer
        activeMode = mode
        return recognizer
    }

    override fun invalidateCache() {
        releaseLocked()
    }

    override fun release() {
        releaseLocked()
    }

    private fun releaseLocked() {
        try {
            activeRecognizer?.release()
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing OfflineRecognizer: ${e.message}")
        } finally {
            activeRecognizer = null
            activeMode = null
        }
    }
}
