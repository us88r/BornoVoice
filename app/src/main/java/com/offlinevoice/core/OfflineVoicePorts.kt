package com.offlinevoice.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Platform-independent abstraction for an offline Whisper speech recognizer.
 * Implemented by SherpaWhisperEngine on Android and can be backed by sherpa-onnx JVM/C++ on Windows PC.
 */
interface OfflineWhisperRecognizer {
    fun getModelStatus(): ModelFilesStatus
    fun isModelReady(): Boolean = getModelStatus().isReady
    suspend fun transcribe(
        samples: FloatArray,
        sampleRate: Int = AudioBufferProcessor.SAMPLE_RATE_HZ,
        mode: VoiceMode
    ): Result<String>

    fun invalidateCache()
    fun release()
}

/**
 * Platform-independent abstraction for 16 kHz Mono microphone capture.
 * Implemented by AndroidAudioRecorder on Android and WASAPI/PortAudio on Windows PC.
 */
interface AudioCaptureSource {
    val isCapturing: StateFlow<Boolean>
    val waveformBars: StateFlow<List<Float>>
    fun startCapture(onError: (String) -> Unit): Boolean
    fun stopCapture(): FloatArray
    fun cancelCapture()
}

/**
 * Shared platform-independent voice session pipeline controller.
 * Coordinates microphone capture, waveform updates, audio pre-processing,
 * offline Whisper inference, and Bangla/English text formatting.
 */
class OfflineVoiceSessionController(
    private val audioCapture: AudioCaptureSource,
    private val recognizer: OfflineWhisperRecognizer,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow<VoiceSessionState>(VoiceSessionState.Idle)
    val state: StateFlow<VoiceSessionState> = _state.asStateFlow()

    private var activeMode: VoiceMode? = null
    private var captureStartTimeMs: Long = 0L
    private var tickerJob: Job? = null

    fun startListening(mode: VoiceMode): Boolean {
        if (!recognizer.isModelReady()) {
            _state.value = VoiceSessionState.Error(
                "Offline Whisper model files are missing. Import them in Model Setup first."
            )
            return false
        }
        if (audioCapture.isCapturing.value) {
            return false
        }

        val started = audioCapture.startCapture { errorMessage ->
            tickerJob?.cancel()
            activeMode = null
            _state.value = VoiceSessionState.Error(errorMessage)
        }
        if (!started) {
            _state.value = VoiceSessionState.Error(
                "Unable to access microphone. Please grant Microphone permission."
            )
            return false
        }

        activeMode = mode
        captureStartTimeMs = System.currentTimeMillis()
        _state.value = VoiceSessionState.Listening(
            mode = mode,
            elapsedMs = 0L,
            waveformBars = audioCapture.waveformBars.value
        )

        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive && audioCapture.isCapturing.value) {
                val elapsed = (System.currentTimeMillis() - captureStartTimeMs).coerceAtLeast(0L)
                _state.value = VoiceSessionState.Listening(
                    mode = mode,
                    elapsedMs = elapsed,
                    waveformBars = audioCapture.waveformBars.value
                )
                delay(50L)
            }
        }
        return true
    }

    fun stopAndTranscribe(
        settings: VoiceSettings,
        onResult: (TranscriptionResult) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        val mode = activeMode ?: return
        tickerJob?.cancel()
        activeMode = null

        val rawSamples = audioCapture.stopCapture()
        val rawDiag = AudioBufferProcessor.computeDiagnostics(
            samples = rawSamples,
            sampleRate = AudioBufferProcessor.SAMPLE_RATE_HZ
        )
        if (rawSamples.size < AudioBufferProcessor.MIN_CAPTURE_SAMPLES) {
            val msg = String.format(
                Locale.US,
                "Recording too short (%.2fs, %d samples). Please speak at least 0.5s.",
                rawDiag.durationSec,
                rawDiag.sampleCount
            )
            _state.value = VoiceSessionState.Error(msg)
            onError(msg)
            return
        }

        _state.value = VoiceSessionState.Processing(mode)
        scope.launch {
            val startMs = System.currentTimeMillis()
            val prepared = AudioBufferProcessor.prepareForWhisper(
                samples = rawSamples,
                sampleRate = AudioBufferProcessor.SAMPLE_RATE_HZ,
                bypassStrictSilenceTrim = true
            )
            val prepDiag = AudioBufferProcessor.computeDiagnostics(
                samples = prepared,
                sampleRate = AudioBufferProcessor.SAMPLE_RATE_HZ
            )
            val result = recognizer.transcribe(
                samples = prepared,
                sampleRate = AudioBufferProcessor.SAMPLE_RATE_HZ,
                mode = mode
            )
            val durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)

            result.fold(
                onSuccess = { rawText ->
                    val formatted = TextPostProcessor.format(
                        rawText = rawText,
                        mode = mode,
                        autoPunctuation = settings.autoPunctuation
                    )
                    _state.value = VoiceSessionState.Idle
                    if (formatted.isBlank()) {
                        val msg = String.format(
                            Locale.US,
                            "Whisper returned empty text · Audio %.2fs (%d samples), raw peak=%.4f, rms=%.4f, norm peak=%.3f, decode=%dms",
                            rawDiag.durationSec,
                            rawDiag.sampleCount,
                            rawDiag.peak,
                            rawDiag.rms,
                            prepDiag.peak,
                            durationMs
                        )
                        _state.value = VoiceSessionState.Error(msg)
                        onError(msg)
                    } else {
                        onResult(
                            TranscriptionResult(
                                rawText = rawText,
                                formattedText = formatted,
                                mode = mode,
                                inferenceDurationMs = durationMs
                            )
                        )
                    }
                },
                onFailure = { throwable ->
                    val msg = throwable.message ?: "Offline Whisper inference failed."
                    _state.value = VoiceSessionState.Error(msg)
                    onError(msg)
                }
            )
        }
    }

    fun cancel() {
        tickerJob?.cancel()
        activeMode = null
        audioCapture.cancelCapture()
        _state.value = VoiceSessionState.Idle
    }

    fun clearError() {
        if (_state.value is VoiceSessionState.Error) {
            _state.value = VoiceSessionState.Idle
        }
    }
}
