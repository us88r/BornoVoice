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
 * Continuous live-streaming Android [SpeechRecognizer] session controller for Bengali and English.
 *
 * Streams partial recognition results live as the user speaks, commits finalized phrases seamlessly,
 * and automatically restarts listening across pauses or sentence boundaries until the user
 * explicitly stops the session.
 */
class AndroidSpeechRecognizerController(
    context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        private const val WAVEFORM_BAR_COUNT = 24
        private const val RESTART_DELAY_NORMAL_MS = 120L
        private const val RESTART_DELAY_RECOVERY_MS = 320L
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow<VoiceSessionState>(VoiceSessionState.Idle)
    val state: StateFlow<VoiceSessionState> = _state.asStateFlow()

    private val waveformBars = ArrayDeque<Float>(WAVEFORM_BAR_COUNT)
    private var speechRecognizer: SpeechRecognizer? = null
    private var activeMode: VoiceMode? = null
    private var activeOverrideLocaleTag: String? = null
    private var lastRecognizerLocaleTag: String? = null
    private var hasStartedRecognizer: Boolean = false
    private var isContinuousSessionActive: Boolean = false
    private var sessionStartTimeMs: Long = 0L
    private var segmentStartTimeMs: Long = 0L
    private var latestPartialText: String = ""
    private var activeSettingsProvider: (suspend () -> VoiceSettings)? = null
    private var activePartialCallback: ((String) -> Unit)? = null
    private var activeSegmentCallback: ((TranscriptionResult) -> Unit)? = null
    private var activeErrorCallback: ((String) -> Unit)? = null
    private var tickerJob: Job? = null
    private var pendingRestartRunnable: Runnable? = null

    init {
        resetWaveformBars()
    }

    fun hasRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun startContinuousListening(
        mode: VoiceMode,
        settingsProvider: suspend () -> VoiceSettings,
        overrideLocaleTag: String? = null,
        onPartialResult: (String) -> Unit = {},
        onSegmentResult: (TranscriptionResult) -> Unit,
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

        cancelPendingRestart()
        activeMode = mode
        activeOverrideLocaleTag = overrideLocaleTag?.trim()?.takeIf { it.isNotEmpty() }
        isContinuousSessionActive = true
        activeSettingsProvider = settingsProvider
        activePartialCallback = onPartialResult
        activeSegmentCallback = onSegmentResult
        activeErrorCallback = onError
        latestPartialText = ""
        sessionStartTimeMs = System.currentTimeMillis()
        segmentStartTimeMs = sessionStartTimeMs
        resetWaveformBars()

        _state.value = VoiceSessionState.Listening(
            mode = mode,
            elapsedMs = 0L,
            waveformBars = waveformBars.toList()
        )
        startTicker(mode)

        runOnMain {
            startRecognizerSegmentLocked(mode, recreateRecognizer = false)
        }
        return true
    }

    /**
     * Explicitly stops continuous voice typing when the user taps the Stop/Mic button.
     * Commits any pending live partial text before returning cleanly to [VoiceSessionState.Idle].
     */
    fun stopListening() {
        val mode = activeMode ?: return
        val overrideLocale = activeOverrideLocaleTag
        val trailingPartial = latestPartialText.trim()
        val settingsProvider = activeSettingsProvider
        val segmentCallback = activeSegmentCallback
        val partialCallback = activePartialCallback
        val elapsedSegMs = (System.currentTimeMillis() - segmentStartTimeMs).coerceAtLeast(1L)

        isContinuousSessionActive = false
        cancelPendingRestart()
        tickerJob?.cancel()
        activeMode = null
        activeOverrideLocaleTag = null
        latestPartialText = ""
        activeSettingsProvider = null
        activePartialCallback = null
        activeSegmentCallback = null
        activeErrorCallback = null
        resetWaveformBars()
        _state.value = VoiceSessionState.Idle

        runOnMain {
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
        }

        if (trailingPartial.isNotEmpty() && segmentCallback != null) {
            scope.launch {
                val settings = settingsProvider?.invoke() ?: VoiceSettings()
                val formatted = TextPostProcessor.format(
                    rawText = trailingPartial,
                    mode = mode,
                    autoPunctuation = settings.autoPunctuation,
                    overrideLocaleTag = overrideLocale
                )
                if (formatted.isNotBlank()) {
                    segmentCallback(
                        TranscriptionResult(
                            rawText = trailingPartial,
                            formattedText = formatted,
                            mode = mode,
                            inferenceDurationMs = elapsedSegMs
                        )
                    )
                } else {
                    partialCallback?.invoke("")
                }
            }
        } else {
            partialCallback?.invoke("")
        }
    }

    fun cancel() {
        isContinuousSessionActive = false
        cancelPendingRestart()
        tickerJob?.cancel()
        val partialCallback = activePartialCallback
        activeMode = null
        activeOverrideLocaleTag = null
        latestPartialText = ""
        activePartialCallback = null
        activeSegmentCallback = null
        activeErrorCallback = null
        activeSettingsProvider = null
        resetWaveformBars()
        _state.value = VoiceSessionState.Idle
        partialCallback?.invoke("")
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
            destroyRecognizerLocked()
        }
    }

    private fun startRecognizerSegmentLocked(mode: VoiceMode, recreateRecognizer: Boolean) {
        if (!isContinuousSessionActive || activeMode != mode) return
        try {
            val effectiveLocale = activeOverrideLocaleTag ?: mode.localeTag
            val localeChanged = hasStartedRecognizer && lastRecognizerLocaleTag != effectiveLocale
            if (recreateRecognizer || localeChanged) {
                destroyRecognizerLocked()
            }
            lastRecognizerLocaleTag = effectiveLocale
            hasStartedRecognizer = true
            segmentStartTimeMs = System.currentTimeMillis()
            latestPartialText = ""
            ensureRecognizer().startListening(buildIntent(mode, activeOverrideLocaleTag))
        } catch (e: Exception) {
            if (isContinuousSessionActive) {
                scheduleSegmentRestart(mode, delayMs = RESTART_DELAY_RECOVERY_MS, recreateRecognizer = true)
            } else {
                failSession("Unable to start speech recognition: ${e.message ?: "unknown error"}")
            }
        }
    }

    private fun scheduleSegmentRestart(mode: VoiceMode, delayMs: Long, recreateRecognizer: Boolean) {
        if (!isContinuousSessionActive || activeMode != mode) return
        cancelPendingRestart()
        val runnable = Runnable {
            pendingRestartRunnable = null
            startRecognizerSegmentLocked(mode, recreateRecognizer = recreateRecognizer)
        }
        pendingRestartRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelPendingRestart() {
        pendingRestartRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingRestartRunnable = null
    }

    private fun ensureRecognizer(): SpeechRecognizer {
        speechRecognizer?.let { return it }
        return SpeechRecognizer.createSpeechRecognizer(appContext).apply {
            setRecognitionListener(recognitionListener)
            speechRecognizer = this
        }
    }

    private fun destroyRecognizerLocked() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    private fun buildIntent(mode: VoiceMode, overrideLocaleTag: String?): Intent {
        val effectiveLocale = overrideLocaleTag?.trim()?.takeIf { it.isNotEmpty() } ?: mode.localeTag
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            if (effectiveLocale.isEmpty()) {
                // Enable multi-language auto-detection and automatic switching across spoken languages
                putExtra("android.speech.extra.ENABLE_LANGUAGE_DETECTION", true)
                putExtra("android.speech.extra.ENABLE_LANGUAGE_SWITCH", "balanced")
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            } else {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, effectiveLocale)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, effectiveLocale)
            }
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            // Generous silence windows so natural pauses don't prematurely cut off speech
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 15000L)
        }
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            val mode = activeMode ?: return
            if (!isContinuousSessionActive) return
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.06f, 1.0f)
            val prev = waveformBars.lastOrNull() ?: 0.08f
            val smoothed = (prev * 0.25f + normalized * 0.75f).coerceIn(0.06f, 1.0f)
            if (waveformBars.size >= WAVEFORM_BAR_COUNT) {
                waveformBars.removeFirst()
            }
            waveformBars.addLast(smoothed)
            val elapsed = (System.currentTimeMillis() - sessionStartTimeMs).coerceAtLeast(0L)
            _state.value = VoiceSessionState.Listening(
                mode = mode,
                elapsedMs = elapsed,
                waveformBars = waveformBars.toList()
            )
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            // Stay in continuous Listening state — onResults or recoverable onError will restart the next segment.
        }

        override fun onError(error: Int) {
            val mode = activeMode ?: return
            if (!isContinuousSessionActive) return

            val fatal = error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ||
                error == SpeechRecognizer.ERROR_NETWORK ||
                error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                error == SpeechRecognizer.ERROR_SERVER

            if (fatal) {
                failSession(mapSpeechError(error))
                return
            }

            // Commit any partial speech heard before silence/timeout, then seamlessly keep listening
            val partialToCommit = latestPartialText.trim()
            latestPartialText = ""
            if (partialToCommit.isNotEmpty()) {
                deliverSegmentAndContinue(mode, partialToCommit)
            } else {
                activePartialCallback?.invoke("")
            }

            val shouldRecreate = error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                error == SpeechRecognizer.ERROR_CLIENT ||
                error == SpeechRecognizer.ERROR_AUDIO
            scheduleSegmentRestart(
                mode = mode,
                delayMs = if (shouldRecreate) RESTART_DELAY_RECOVERY_MS else RESTART_DELAY_NORMAL_MS,
                recreateRecognizer = shouldRecreate
            )
        }

        override fun onResults(results: Bundle?) {
            val mode = activeMode ?: return
            if (!isContinuousSessionActive) return

            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull { it.isNotBlank() } ?: latestPartialText
            latestPartialText = ""

            if (best.isNotBlank()) {
                deliverSegmentAndContinue(mode, best)
            } else {
                activePartialCallback?.invoke("")
            }

            // Seamlessly restart for the next spoken phrase so listening never stops on its own
            scheduleSegmentRestart(mode, delayMs = RESTART_DELAY_NORMAL_MS, recreateRecognizer = false)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (!isContinuousSessionActive) return
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull { it.isNotBlank() }
                ?.trim()
            if (!partial.isNullOrBlank()) {
                latestPartialText = partial
                activePartialCallback?.invoke(partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun deliverSegmentAndContinue(mode: VoiceMode, rawText: String) {
        val settingsProvider = activeSettingsProvider
        val overrideLocale = activeOverrideLocaleTag
        val onSegment = activeSegmentCallback ?: return
        val elapsedMs = (System.currentTimeMillis() - segmentStartTimeMs).coerceAtLeast(1L)

        scope.launch {
            val settings = settingsProvider?.invoke() ?: VoiceSettings()
            val formatted = TextPostProcessor.format(
                rawText = rawText,
                mode = mode,
                autoPunctuation = settings.autoPunctuation,
                overrideLocaleTag = overrideLocale
            )
            if (formatted.isNotBlank()) {
                onSegment(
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
        val partialCallback = activePartialCallback
        isContinuousSessionActive = false
        cancelPendingRestart()
        tickerJob?.cancel()
        activeMode = null
        activeOverrideLocaleTag = null
        latestPartialText = ""
        activeSettingsProvider = null
        activePartialCallback = null
        activeSegmentCallback = null
        activeErrorCallback = null
        _state.value = VoiceSessionState.Error(message)
        partialCallback?.invoke("")
        onError?.invoke(message)
    }

    private fun startTicker(mode: VoiceMode) {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive && isContinuousSessionActive && activeMode == mode) {
                val elapsed = (System.currentTimeMillis() - sessionStartTimeMs).coerceAtLeast(0L)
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
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
        SpeechRecognizer.ERROR_CLIENT -> "Speech recognition reset."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition."
        SpeechRecognizer.ERROR_NO_MATCH -> "Listening…"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer busy."
        SpeechRecognizer.ERROR_SERVER -> "Speech recognition service error."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening…"
        else -> "Speech recognition error (code $error)."
    }
}
