package com.offlinevoice.android.engine

import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.offlinevoice.android.model.ModelFileManager
import com.offlinevoice.core.AudioBufferProcessor
import com.offlinevoice.core.ModelDirectoryInspector
import com.offlinevoice.core.ModelFilesStatus
import com.offlinevoice.core.OfflineWhisperRecognizer
import com.offlinevoice.core.VoiceMode
import com.offlinevoice.core.WhisperModelSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Android Sherpa-ONNX implementation of [OfflineWhisperRecognizer].
 *
 * Runs 100% locally with zero internet or API keys using quantized Whisper ONNX models
 * stored in internal storage (`filesDir/models/`):
 * - Mode 1 (`VoiceMode.BANGLA_TRANSCRIBE`): `language = "bn"`, `task = "transcribe"`
 * - Mode 2 (`VoiceMode.ENGLISH_TRANSLATE`): `language = "bn"`, `task = "translate"`
 */
class SherpaWhisperEngine(
    private val modelFileManager: ModelFileManager
) : OfflineWhisperRecognizer {

    companion object {
        private const val TAG = "SherpaWhisperEngine"
        private const val DEFAULT_NUM_THREADS = 4
    }

    private data class RecognizerKey(
        val mode: VoiceMode,
        val languageOverride: String?,
        val tailPaddings: Int
    )

    private val mutex = Mutex()

    @Volatile
    private var activeRecognizer: OfflineRecognizer? = null

    @Volatile
    private var activeKey: RecognizerKey? = null

    override fun getModelStatus(): ModelFilesStatus = modelFileManager.refreshStatus()

    override suspend fun transcribe(
        samples: FloatArray,
        sampleRate: Int,
        mode: VoiceMode
    ): Result<String> = withContext(Dispatchers.Default) {
        if (samples.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No audio samples captured."))
        }

        val diag = AudioBufferProcessor.computeDiagnostics(samples, sampleRate)

        mutex.withLock {
            try {
                // Primary decode with explicit language = "bn", task = transcribe/translate, tailPaddings = -1
                val primaryKey = RecognizerKey(
                    mode = mode,
                    languageOverride = null,
                    tailPaddings = -1
                )
                val primaryText = decodeWithKey(primaryKey, samples, sampleRate, diag)
                if (primaryText.isNotEmpty()) {
                    return@withContext Result.success(primaryText)
                }

                // Fallback diagnostic retry: some Whisper ONNX builds (e.g. English-only `.en` models
                // or older exports) reject explicit language="bn" or negative tailPaddings. Retry once
                // with language="" (auto-detect) and tailPaddings=1000 so valid speech is never lost.
                Log.w(
                    TAG,
                    "Primary decode returned empty text for mode=$mode " +
                        "(dur=${format2(diag.durationSec)}s, peak=${format4(diag.peak)}, rms=${format4(diag.rms)}). " +
                        "Retrying with auto-language & tailPaddings=1000..."
                )
                val fallbackKey = RecognizerKey(
                    mode = mode,
                    languageOverride = "",
                    tailPaddings = 1000
                )
                val fallbackText = decodeWithKey(fallbackKey, samples, sampleRate, diag)
                Result.success(fallbackText)
            } catch (t: Throwable) {
                Log.e(TAG, "Offline Whisper inference failed for mode=$mode", t)
                releaseLocked()
                Result.failure(
                    IllegalStateException(
                        t.message ?: "Offline Whisper inference failed. Verify ONNX model files.",
                        t
                    )
                )
            }
        }
    }

    private fun decodeWithKey(
        key: RecognizerKey,
        samples: FloatArray,
        sampleRate: Int,
        diag: com.offlinevoice.core.AudioDiagnostics
    ): String {
        val recognizer = ensureRecognizerForKey(key)
        val stream = recognizer.createStream()
        if (stream.ptr == 0L) {
            releaseLocked()
            val status = modelFileManager.refreshStatus()
            val encSize = status.encoderPath?.let { File(it).length() } ?: 0L
            val decSize = status.decoderPath?.let { File(it).length() } ?: 0L
            val tokSize = status.tokensPath?.let { File(it).length() } ?: 0L
            throw IllegalStateException(
                "Sherpa-ONNX failed to initialize Whisper native engine (stream ptr=0). " +
                    "Verify ONNX model files are valid & uncorrupted " +
                    "(encoder=${ModelDirectoryInspector.formatByteSize(encSize)}, " +
                    "decoder=${ModelDirectoryInspector.formatByteSize(decSize)}, " +
                    "tokens=${ModelDirectoryInspector.formatByteSize(tokSize)})."
            )
        }
        return try {
            stream.acceptWaveform(samples, sampleRate)
            recognizer.decode(stream)
            val result = recognizer.getResult(stream)
            val text = result.text.trim()
            Log.d(
                TAG,
                "Whisper decode mode=${key.mode} lang='${key.languageOverride ?: key.mode.whisperLanguage}' " +
                    "task='${key.mode.whisperTask}' tail=${key.tailPaddings} -> " +
                    "text='$text' tokens=${result.tokens.size} detectedLang='${result.lang}' " +
                    "audio=${format2(diag.durationSec)}s (${diag.sampleCount} samples, peak=${format4(diag.peak)}, rms=${format4(diag.rms)})"
            )
            text
        } finally {
            stream.release()
        }
    }

    private fun ensureRecognizerForKey(key: RecognizerKey): OfflineRecognizer {
        val current = activeRecognizer
        if (current != null && activeKey == key) {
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

        val encoderFile = File(encoderPath)
        val decoderFile = File(decoderPath)
        val tokensFile = File(tokensPath)
        if (!encoderFile.canRead() || !decoderFile.canRead() || !tokensFile.canRead()) {
            throw IllegalStateException(
                "Whisper ONNX model files in ${status.directoryPath} cannot be read."
            )
        }

        val resolvedLanguage = key.languageOverride ?: key.mode.whisperLanguage
        val whisperConfig = OfflineWhisperModelConfig(
            encoder = encoderPath,
            decoder = decoderPath,
            language = resolvedLanguage,
            task = key.mode.whisperTask,
            tailPaddings = key.tailPaddings
        )

        val modelConfig = OfflineModelConfig(
            whisper = whisperConfig,
            tokens = tokensPath,
            numThreads = DEFAULT_NUM_THREADS,
            debug = true,
            provider = "cpu",
            modelType = "whisper"
        )

        val recognizerConfig = OfflineRecognizerConfig(
            featConfig = FeatureConfig(
                sampleRate = WhisperModelSpec.SAMPLE_RATE_HZ,
                featureDim = WhisperModelSpec.FEATURE_DIM,
                dither = 0.0f
            ),
            modelConfig = modelConfig,
            decodingMethod = "greedy_search"
        )

        Log.d(
            TAG,
            "Creating OfflineRecognizer: encoder=${encoderFile.name} (${ModelDirectoryInspector.formatByteSize(encoderFile.length())}), " +
                "decoder=${decoderFile.name} (${ModelDirectoryInspector.formatByteSize(decoderFile.length())}), " +
                "tokens=${tokensFile.name} (${ModelDirectoryInspector.formatByteSize(tokensFile.length())}), " +
                "lang='$resolvedLanguage', task='${key.mode.whisperTask}', tailPaddings=${key.tailPaddings}, threads=$DEFAULT_NUM_THREADS, provider=cpu"
        )

        // Pass assetManager = null so Sherpa-ONNX reads directly from absolute internal storage paths.
        val recognizer = OfflineRecognizer(
            assetManager = null,
            config = recognizerConfig
        )
        activeRecognizer = recognizer
        activeKey = key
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
            activeKey = null
        }
    }

    private fun format2(value: Float): String = String.format(Locale.US, "%.2f", value)
    private fun format4(value: Float): String = String.format(Locale.US, "%.4f", value)
}
