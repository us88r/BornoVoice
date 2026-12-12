package com.offlinevoice.core

/**
 * Platform-independent inference modes supported by the offline Whisper ONNX pipeline.
 */
enum class VoiceMode(
    val whisperTask: String,
    val whisperLanguage: String,
    val shortLabel: String
) {
    /**
     * Mode 1: Bangla & Banglish mixed speech transcribed into Bengali script with punctuation.
     */
    BANGLA_TRANSCRIBE(
        whisperTask = "transcribe",
        whisperLanguage = "bn",
        shortLabel = "বাংলা টাইপ"
    ),

    /**
     * Mode 2: Direct Bangla speech translated into English text offline.
     */
    ENGLISH_TRANSLATE(
        whisperTask = "translate",
        whisperLanguage = "bn",
        shortLabel = "EN অনুবাদ"
    )
}

/**
 * Expected quantized Whisper-small int8 ONNX model file specification.
 * Shared across Android and future Windows PC desktop targets.
 */
object WhisperModelSpec {
    const val MODEL_DIR_NAME = "models"
    const val SAMPLE_RATE_HZ = 16_000
    const val FEATURE_DIM = 80

    const val ENCODER_FILE = "small-encoder.int8.onnx"
    const val DECODER_FILE = "small-decoder.int8.onnx"
    const val TOKENS_FILE = "small-tokens.txt"

    val ENCODER_ALIASES = listOf(
        ENCODER_FILE,
        "encoder.int8.onnx",
        "small-encoder.onnx",
        "encoder.onnx"
    )

    val DECODER_ALIASES = listOf(
        DECODER_FILE,
        "decoder.int8.onnx",
        "small-decoder.onnx",
        "decoder.onnx"
    )

    val TOKENS_ALIASES = listOf(
        TOKENS_FILE,
        "tokens.txt"
    )

    fun classifyFileName(fileName: String): ModelFileSlot? {
        val lower = fileName.lowercase()
        return when {
            lower in ENCODER_ALIASES || (lower.contains("encoder") && lower.endsWith(".onnx")) ->
                ModelFileSlot.ENCODER
            lower in DECODER_ALIASES || (lower.contains("decoder") && lower.endsWith(".onnx")) ->
                ModelFileSlot.DECODER
            lower in TOKENS_ALIASES || (lower.contains("tokens") && lower.endsWith(".txt")) ->
                ModelFileSlot.TOKENS
            else -> null
        }
    }
}

enum class ModelFileSlot(
    val canonicalFileName: String,
    val displayTitle: String
) {
    ENCODER(WhisperModelSpec.ENCODER_FILE, "Whisper Encoder (int8 ONNX)"),
    DECODER(WhisperModelSpec.DECODER_FILE, "Whisper Decoder (int8 ONNX)"),
    TOKENS(WhisperModelSpec.TOKENS_FILE, "Whisper Vocabulary Tokens")
}

data class ModelFileEntry(
    val slot: ModelFileSlot,
    val expectedFileName: String,
    val resolvedFileName: String?,
    val exists: Boolean,
    val sizeBytes: Long
)

data class ModelFilesStatus(
    val directoryPath: String,
    val encoderPath: String?,
    val decoderPath: String?,
    val tokensPath: String?,
    val files: List<ModelFileEntry>
) {
    val isReady: Boolean
        get() = encoderPath != null && decoderPath != null && tokensPath != null

    val presentCount: Int
        get() = files.count { it.exists }

    val totalCount: Int
        get() = files.size

    val missingFileNames: List<String>
        get() = files.filterNot { it.exists }.map { it.expectedFileName }
}

data class VoiceSettings(
    val autoPunctuation: Boolean = true,
    val autoCopyToClipboard: Boolean = false
)

data class TranscriptionResult(
    val rawText: String,
    val formattedText: String,
    val mode: VoiceMode,
    val inferenceDurationMs: Long
)

sealed interface VoiceSessionState {
    data object Idle : VoiceSessionState
    data class Listening(
        val mode: VoiceMode,
        val elapsedMs: Long,
        val waveformBars: List<Float>
    ) : VoiceSessionState

    data class Processing(val mode: VoiceMode) : VoiceSessionState
    data class Error(val message: String) : VoiceSessionState
}
