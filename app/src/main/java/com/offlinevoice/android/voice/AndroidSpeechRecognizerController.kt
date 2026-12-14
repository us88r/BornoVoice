package com.offlinevoice.android.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.offlinevoice.core.TextPostProcessor
import com.offlinevoice.core.TranscriptionResult
import com.offlinevoice.core.VoiceMode
import com.offlinevoice.core.VoiceSessionState
import com.offlinevoice.core.VoiceSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Native Android [SpeechRecognizer] session controller for Bengali and English voice typing.
 * Requires no external model files or ONNX runtime.
 */
class AndroidSpeechRecognizerController(
    context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        private const val WAVEFORM_BAR_COUNT = 24
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow<VoiceSessionState>(VoiceSessionState.Idle)
    val state: StateFlow<VoiceSessionState> = _state.asStateFlow()

    private val waveformBars = ArrayDeque<Float>(WAVEFORM_BAR_COUNT)
    private var speechRecognizer: SpeechRecognizer? = null
    private var activeMode: VoiceMode? = null
    private var listenStartTimeMs: Long = 0L
    private var latestPartialText: String = ""
    private var activeSettingsProvider: (suspend () -> VoiceSettings)? = null
    private var activeResultCallback: ((TranscriptionResult) -> Unit)? = null
    private var activeErrorCallback: ((String) -> Unit)? = null
    private var tickerJob: Job? = null

    init {
        resetWaveformBars()
    }

    fun hasRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun startListening(
        mode: VoiceMode,
        settingsProvider: suspend () -> VoiceSettings,
        onResult: (TranscriptionResult) -> Unit,
        onError: (String) -> Unit = {}
    ): Boolean {
        if (!hasRecordPermission()) {
            val msg = "Microphone permission is required. Please grant Microphone access."
            _state.value = VoiceSessionState.Error(msg)
            onError(msg)
            return false
        }
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            val msg = "Speech recognition service is unavailable on this device."
            _state.value = VoiceSessionState.Error(msg)
            onError(msg)
            return false
        }

        activeMode = mode
        activeSettingsProvider = settingsProvider
        activeResultCallback = onResult
        activeErrorCallback = onError
        latestPartialText = ""
        listenStartTimeMs = System.currentTimeMillis()
        resetWaveformBars()

        _state.value = VoiceSessionState.Listening(
            mode = mode,
            elapsedMs = 0L,
            waveformBars = waveformBars.toList()
        )
        startTicker(mode)

        runOnMain {
            try {
                ensureRecognizer().startListening(buildIntent(mode))
            } catch (e: Exception) {
                failSession("Unable to start speech recognition: ${e.message ?: "unknown error"}")
            }
        }
        return true
    }

    fun stopListening() {
        val mode = activeMode ?: return
        tickerJob?.cancel()
        _state.value = VoiceSessionState.Processing(mode)
        runOnMain {
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
                deliverFinalText(latestPartialText)
            }
        }
    }

    fun cancel() {
        tickerJob?.cancel()
        activeMode = null
        latestPartialText = ""
        activeResultCallback = null
        activeErrorCallback = null
        activeSettingsProvider = null
        resetWaveformBars()
        _state.value = VoiceSessionState.Idle
        runOnMain {
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
        }
    }

    fun clearError() {
        if (_state.value is VoiceSessionState.Error) {
            _state.value = VoiceSessionState.Idle
        }
    }

    fun release() {
        cancel()
        runOnMain {
            try {
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
            speechRecognizer = null
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer {
        speechRecognizer?.let { return it }
        return SpeechRecognizer.createSpeechRecognizer(appContext).apply {
            setRecognitionListener(recognitionListener)
            speechRecognizer = this
        }
    }

    private fun buildIntent(mode: VoiceMode): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, mode.localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, mode.localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
        }
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            val mode = activeMode ?: return
            if (_state.value !is VoiceSessionState.Listening) return
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.06f, 1.0f)
            val prev = waveformBars.lastOrNull() ?: 0.08f
            val smoothed = (prev * 0.25f + normalized * 0.75f).coerceIn(0.06f, 1.0f)
            if (waveformBars.size >= WAVEFORM_BAR_COUNT) {
                waveformBars.removeFirst()
            }
            waveformBars.addLast(smoothed)
            val elapsed = (System.currentTimeMillis() - listenStartTimeMs).coerceAtLeast(0L)
            _state.value = VoiceSessionState.Listening(
                mode = mode,
                elapsedMs = elapsed,
                waveformBars = waveformBars.toList()
            )
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            val mode = activeMode ?: return
            tickerJob?.cancel()
            _state.value = VoiceSessionState.Processing(mode)
        }

        override fun onError(error: Int) {
            if (activeMode == null) return
            if (latestPartialText.isNotBlank() &&
                (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            ) {
                deliverFinalText(latestPartialText)
                return
            }
            failSession(mapSpeechError(error))
        }

        override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull { it.isNotBlank() } ?: latestPartialText
            deliverFinalText(best)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull { it.isNotBlank() }
            if (!partial.isNullOrBlank()) {
                latestPartialText = partial
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun deliverFinalText(rawText: String) {
        val mode = activeMode ?: return
        val settingsProvider = activeSettingsProvider
        val onResult = activeResultCallback
        val onError = activeErrorCallback
        val elapsedMs = (System.currentTimeMillis() - listenStartTimeMs).coerceAtLeast(1L)

        tickerJob?.cancel()
        activeMode = null
        latestPartialText = ""
        activeSettingsProvider = null
        activeResultCallback = null
        activeErrorCallback = null

        if (rawText.isBlank()) {
            val msg = "No speech recognized. Please try speaking again."
            _state.value = VoiceSessionState.Error(msg)
            onError?.invoke(msg)
            return
        }

        scope.launch {
            val settings = settingsProvider?.invoke() ?: VoiceSettings()
            val formatted = TextPostProcessor.format(
                rawText = rawText,
                mode = mode,
                autoPunctuation = settings.autoPunctuation
            )
            if (formatted.isBlank()) {
                val msg = "No speech recognized. Please try speaking again."
                _state.value = VoiceSessionState.Error(msg)
                onError?.invoke(msg)
            } else {
                _state.value = VoiceSessionState.Idle
                onResult?.invoke(
                    TranscriptionResult(
                        rawText = rawText,
                        formattedText = formatted,
                        mode = mode,
                        inferenceDurationMs = elapsedMs
                    )
                )
            }
        }
    }

    private fun failSession(message: String) {
        val onError = activeErrorCallback
        tickerJob?.cancel()
        activeMode = null
        latestPartialText = ""
        activeSettingsProvider = null
        activeResultCallback = null
        activeErrorCallback = null
        _state.value = VoiceSessionState.Error(message)
        onError?.invoke(message)
    }

    private fun startTicker(mode: VoiceMode) {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive && activeMode == mode && _state.value is VoiceSessionState.Listening) {
                val elapsed = (System.currentTimeMillis() - listenStartTimeMs).coerceAtLeast(0L)
                _state.value = VoiceSessionState.Listening(
                    mode = mode,
                    elapsedMs = elapsed,
                    waveformBars = waveformBars.toList()
                )
                delay(100L)
            }
        }
    }

    private fun resetWaveformBars() {
        waveformBars.clear()
        repeat(WAVEFORM_BAR_COUNT) { waveformBars.addLast(0.08f) }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun mapSpeechError(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Please try again."
        SpeechRecognizer.ERROR_CLIENT -> "Speech recognition canceled."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition."
        SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized. Please try speaking clearly."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Please try again."
        SpeechRecognizer.ERROR_SERVER -> "Speech recognition service error."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard. Tap mic and speak again."
        else -> "Speech recognition failed (code $error)."
    }
}
