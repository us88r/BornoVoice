package com.offlinevoice.core

/**
 * Speech recognition modes supported by BornoVoice.
 */
enum class VoiceMode(
    val localeTag: String,
    val shortLabel: String
) {
    /**
     * Mode 1: Bangla speech recognition into Bengali script with punctuation cleanup.
     */
    BANGLA_TRANSCRIBE(
        localeTag = "bn-BD",
        shortLabel = "বাংলা টাইপ"
    ),

    /**
     * Mode 2: English speech recognition with automatic capitalization and punctuation.
     */
    ENGLISH_TRANSLATE(
        localeTag = "en-US",
        shortLabel = "English"
    ),

    /**
     * Mode 3: Auto-detect spoken language speech recognition, optionally translated into any target language.
     */
    AUTO_DETECT(
        localeTag = "",
        shortLabel = "Auto Voice"
    )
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
